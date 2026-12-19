package com.hc05.companion.core.p2p

data class QueuedTransfer(val envelope: Envelope, val status: TransferStatus, val attempts: Int, val nextAttemptAt: Long,
                          val lastError: String?, val urgent: Boolean, val heldForRelay: Boolean = false)

/** Persistence seam: the Android build backs it with Room (transfer_messages / relay_queue); tests use [MemoryQueueStore]. */
interface QueueStore {
    fun get(id: String): QueuedTransfer?
    fun put(t: QueuedTransfer)
    fun all(): List<QueuedTransfer>
    fun seenMessage(id: String): Boolean
    fun markSeen(id: String)
    fun lastSequence(senderDeviceId: String): Long
    fun setLastSequence(senderDeviceId: String, seq: Long)
}

class MemoryQueueStore : QueueStore {
    private val m = LinkedHashMap<String, QueuedTransfer>(); private val seen = HashSet<String>(); private val seq = HashMap<String, Long>()
    override fun get(id: String) = m[id]; override fun put(t: QueuedTransfer) { m[t.envelope.messageId] = t }
    override fun all() = m.values.toList(); override fun seenMessage(id: String) = id in seen
    override fun markSeen(id: String) { seen += id }
    override fun lastSequence(senderDeviceId: String) = seq[senderDeviceId] ?: -1
    override fun setLastSequence(senderDeviceId: String, seq: Long) { this.seq[senderDeviceId] = seq }
}

/**
 * Outgoing side. A message is DELIVERED only after the receiver's ACKNOWLEDGEMENT arrives; an unfinished or failed
 * attempt goes back to PENDING (retry with backoff) and after [maxAttempts] to FAILED, which stays visible until retried by hand.
 */
class TransferQueue(private val store: QueueStore, private val maxAttempts: Int = 5, private val baseBackoffMs: Long = 30_000) {
    fun enqueue(e: Envelope, now: Long, urgent: Boolean = false) {
        if (store.get(e.messageId) != null) return                       // duplicate prevention at enqueue
        store.put(QueuedTransfer(e, TransferStatus.PENDING, 0, now, null, urgent))
    }
    /** Urgent first, then oldest. Expired messages are failed, not sent. */
    fun due(now: Long, toDevice: String? = null): List<QueuedTransfer> = store.all().filter {
        it.status == TransferStatus.PENDING && it.nextAttemptAt <= now && (toDevice == null || it.envelope.recipientDeviceId == toDevice)
    }.filter { if (it.envelope.expiryTime <= now) { fail(it, "expired"); false } else true }
        .sortedWith(compareByDescending<QueuedTransfer> { it.urgent }.thenBy { it.envelope.createdAt })

    fun begin(id: String) { store.get(id)?.let { store.put(it.copy(status = TransferStatus.IN_PROGRESS, attempts = it.attempts + 1)) } }
    fun transportFailed(id: String, error: String, now: Long) {
        val t = store.get(id) ?: return
        if (t.attempts >= maxAttempts) store.put(t.copy(status = TransferStatus.FAILED, lastError = error))
        else store.put(t.copy(status = TransferStatus.PENDING, lastError = error, nextAttemptAt = now + baseBackoffMs * (1L shl (t.attempts - 1).coerceIn(0, 6))))
    }
    /** Socket write finished but no ack yet: still not delivered (shown as IN_PROGRESS). */
    /** Handed to a relay phone: it left this device but the final recipient has not confirmed. Not "ACKNOWLEDGED". */
    fun handedToRelay(id: String) { store.get(id)?.let { store.put(it.copy(status = TransferStatus.DELIVERED, lastError = null)) } }
    fun acknowledged(id: String) { store.get(id)?.let { store.put(it.copy(status = TransferStatus.ACKNOWLEDGED, lastError = null)) } }
    fun manualRetry(id: String, now: Long) { store.get(id)?.takeIf { it.status == TransferStatus.FAILED }?.let { store.put(it.copy(status = TransferStatus.PENDING, attempts = 0, nextAttemptAt = now, lastError = null)) } }
    private fun fail(t: QueuedTransfer, why: String) = store.put(t.copy(status = TransferStatus.FAILED, lastError = why))
    fun failed() = store.all().filter { it.status == TransferStatus.FAILED }
    fun byStatus(s: TransferStatus) = store.all().filter { it.status == s }
    /** Urgent items not yet acknowledged: the UI must keep showing these as undelivered. */
    fun urgentOutstanding() = store.all().filter { it.urgent && it.status != TransferStatus.ACKNOWLEDGED }
}

/** Key under which a receiver remembers that [sender] has already used [sequence]; kept with the seen message ids. */
fun sequenceSlot(sender: String, sequence: Long) = "seq:$sender:$sequence"

sealed class Received {
    class Accepted(val envelope: Envelope, val payload: ByteArray, val ack: Envelope) : Received()
    class Held(val envelope: Envelope) : Received()          // not for me: stored for relay, never decrypted
    class Duplicate(val messageId: String) : Received()
    class Rejected(val reason: String) : Received()
}

/** Incoming side: structure → expiry → duplicate → replay → authentication/decryption → ack. Nothing is stored before all pass. */
class Receiver(private val me: DeviceIdentity, private val store: QueueStore, private val relay: TransferQueue? = null,
               /** Saves the decrypted payload (in the app: one Room transaction). If it throws, nothing is marked seen and no ack is produced, so the sender retries. */
               private val persist: ((Envelope, ByteArray) -> Unit)? = null) {
    fun receive(session: Session, bytes: ByteArray, now: Long, ackId: () -> String): Received {
        val e = try { Envelope.decode(bytes).also { Envelope.validateFields(it, now) } } catch (x: RejectedMessage) { return Received.Rejected(x.reason) }
        if (e.senderDeviceId != session.peer.deviceId && e.recipientDeviceId == me.deviceId) return Received.Rejected("sender does not match authenticated peer")
        if (e.recipientDeviceId != me.deviceId) {
            if (relay == null) return Received.Rejected("not addressed to this device")
            if (store.seenMessage(e.messageId)) return Received.Duplicate(e.messageId)
            store.markSeen(e.messageId)
            relay.enqueue(e.copy(transferStatus = TransferStatus.PENDING), now)
            return Received.Held(e)
        }
        if (store.seenMessage(e.messageId)) return Received.Duplicate(e.messageId)
        // Urgent messages overtake routine ones, so a lower number than the last is normal. A number used twice is not.
        val slot = sequenceSlot(e.senderDeviceId, e.sequence)
        if (store.seenMessage(slot) || e.sequence == store.lastSequence(e.senderDeviceId)) return Received.Rejected("replayed sequence number")
        val payload = try { Seal.open(session, e) } catch (x: RejectedMessage) { return Received.Rejected(x.reason) }
        try { persist?.invoke(e, payload) } catch (x: Exception) { return Received.Rejected("could not save message: ${x.javaClass.simpleName}") }
        store.markSeen(e.messageId); store.markSeen(slot)
        if (e.sequence > store.lastSequence(e.senderDeviceId)) store.setLastSequence(e.senderDeviceId, e.sequence)
        val ack = Seal.build(session, me, e.senderDeviceId, MessageType.ACKNOWLEDGEMENT, e.messageId.toByteArray(), ackId(), e.sequence, now, 86_400_000)
        return Received.Accepted(e, payload, ack)
    }
}
