package com.hc05.companion.network

import com.hc05.companion.core.p2p.*
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Length-prefixed frames over a plain TCP socket inside the Wi-Fi Direct group. The group owner listens, the client connects.
 * Order on the wire: Hello <-> Hello (signed, mutual), then sealed Envelopes; the receiver answers each with a sealed ACK envelope.
 */
object SocketTransport {
    const val PORT = 8988
    private const val TIMEOUT_MS = 15_000

    private fun DataOutputStream.frame(b: ByteArray) { writeInt(b.size); write(b); flush() }
    private fun DataInputStream.frame(max: Int = Envelope.MAX_PAYLOAD + 4096): ByteArray { val n = readInt(); require(n in 1..max) { "bad frame" }; return ByteArray(n).also { readFully(it) } }

    private fun writeHello(o: DataOutputStream, h: Hello) {
        o.writeUTF(h.deviceId); o.writeUTF(h.workerId); o.writeUTF(h.role.name)
        listOf(h.identityKey, h.ephemeralKey, h.nonce, h.signature).forEach { o.frame(it) }
    }
    private fun readHello(i: DataInputStream) = Hello(i.readUTF(), i.readUTF(), Role.valueOf(i.readUTF()), i.frame(256), i.frame(256), i.frame(64), i.frame(256))

    /**
     * The one reader and writer for a socket, from the handshake to the close. A buffered reader takes more bytes off the
     * socket than the frame it was asked for, so replacing it part-way loses whatever message had already arrived.
     */
    private class Wire(s: Socket) {
        val i = DataInputStream(s.getInputStream().buffered())
        val o = DataOutputStream(s.getOutputStream().buffered())
    }

    private fun handshake(w: Wire, me: DeviceIdentity, trust: TrustStore): Session {
        val hs = Handshake(me, trust); val mine = hs.hello(); writeHello(w.o, mine); w.o.flush()
        return hs.finish(readHello(w.i), mine)
    }

    private val FRAME_AAD = "HC-FRAME-1".toByteArray()
    private fun DataOutputStream.hop(key: ByteArray, b: ByteArray) = frame(Crypto.seal(key, b, FRAME_AAD))
    private fun DataInputStream.hop(key: ByteArray, max: Int = Envelope.MAX_PAYLOAD + 4096): ByteArray =
        Crypto.open(key, frame(max), FRAME_AAD) ?: throw RejectedMessage("hop frame failed authentication")

    private val REPLY_DUP = "DUP".toByteArray(); private val REPLY_HELD = "HELD".toByteArray(); private val REPLY_REJECTED = "REJ".toByteArray()
    /** "I have sent everything I had for you; it is your turn." Only used by [syncServe] / [syncConnect]. */
    private val TURN = "TURN".toByteArray()

    /**
     * Layers: every queued envelope is sealed END-TO-END with the static sender/recipient key (so it survives relays and
     * retries), and every TCP frame is sealed again with the per-connection session key (fresh ephemeral ECDH each time).
     * Group owner side: accept one client, authenticate it, receive until it closes. [onReceived] runs only after validation.
     */
    fun serveOnce(me: DeviceIdentity, trust: TrustStore, store: QueueStore, relay: TransferQueue?, now: () -> Long, ackId: () -> String,
                  onReceived: (Received) -> Unit, onSession: (Session) -> Unit = {}, persist: ((Envelope, ByteArray) -> Unit)? = null, waitMs: Int = 60_000) {
        ServerSocket(PORT).use { srv ->
            srv.soTimeout = waitMs
            srv.accept().use { s -> serve(s, me, trust, store, relay, now, ackId, onReceived, onSession, persist) }
        }
    }

    internal fun serve(s: Socket, me: DeviceIdentity, trust: TrustStore, store: QueueStore, relay: TransferQueue?, now: () -> Long, ackId: () -> String,
                       onReceived: (Received) -> Unit, onSession: (Session) -> Unit, persist: ((Envelope, ByteArray) -> Unit)? = null) {
        s.soTimeout = TIMEOUT_MS
        val w = Wire(s)
        val hop = handshake(w, me, trust); onSession(hop)
        receiveLoop(w, hop, me, trust, Receiver(me, store, relay, persist), now, ackId, onReceived)
    }

    /** Receives and answers messages until the other phone closes (false) or says it is our turn to send (true). */
    private fun receiveLoop(w: Wire, hop: Session, me: DeviceIdentity, trust: TrustStore, rx: Receiver, now: () -> Long, ackId: () -> String,
                            onReceived: (Received) -> Unit): Boolean {
        try { while (true) {
            val raw = try { w.i.hop(hop.key) } catch (e: RejectedMessage) { onReceived(Received.Rejected(e.reason)); return false }
            if (raw.contentEquals(TURN)) return true
            if (raw.contentEquals(REPLY_REJECTED)) return false   // an older app answering our TURN: it cannot sync both ways
            val env = runCatching { Envelope.decode(raw) }.getOrNull()
            val e2e = env?.takeIf { it.recipientDeviceId == me.deviceId }?.let { trust.find(it.senderDeviceId) }?.let { E2e.session(me.keys, it) }
            val r = rx.receive(e2e ?: hop, raw, now(), ackId); onReceived(r)
            when (r) {
                is Received.Accepted -> w.o.hop(hop.key, r.ack.encode())
                is Received.Duplicate -> w.o.hop(hop.key, REPLY_DUP)
                is Received.Held -> w.o.hop(hop.key, REPLY_HELD)
                is Received.Rejected -> w.o.hop(hop.key, REPLY_REJECTED)
            }
        } } catch (_: java.io.EOFException) {}
        return false
    }

    /**
     * Client side: connect to the group owner, authenticate, send due messages for [recipientIds] (the peer itself, or final
     * recipients handed to a relay peer). Marked acknowledged only on a valid end-to-end ACK from the final recipient;
     * handing to a relay marks DELIVERED-to-relay only.
     */
    fun sendDue(owner: InetAddress, me: DeviceIdentity, trust: TrustStore, queue: TransferQueue, peerDeviceId: String, now: () -> Long,
                recipientIds: Set<String> = setOf(peerDeviceId)): Int {
        Socket().use { s ->
            s.connect(InetSocketAddress(owner, PORT), TIMEOUT_MS); s.soTimeout = TIMEOUT_MS
            val w = Wire(s)
            val hop = handshake(w, me, trust)
            if (hop.peer.deviceId != peerDeviceId) throw HandshakeException("connected device is not the expected peer")
            return sendOver(w, hop, me, trust, queue, now, recipientIds)
        }
    }

    /** Sends every due queued envelope addressed to [recipientIds] over an already authenticated connection. */
    private fun sendOver(w: Wire, hop: Session, me: DeviceIdentity, trust: TrustStore, queue: TransferQueue, now: () -> Long, recipientIds: Set<String>): Int {
        var acked = 0
        for (t in queue.due(now()).filter { it.envelope.recipientDeviceId in recipientIds }) {
            val id = t.envelope.messageId
            queue.begin(id)
            try {
                w.o.hop(hop.key, t.envelope.encode())
                val reply = w.i.hop(hop.key, Envelope.MAX_PAYLOAD)
                when {
                    reply.contentEquals(REPLY_HELD) -> queue.handedToRelay(id)
                    // "Already have it" is an acknowledgement only from the final recipient. From a relay it means the relay kept a copy.
                    reply.contentEquals(REPLY_DUP) -> if (hop.peer.deviceId == t.envelope.recipientDeviceId) { queue.acknowledged(id); acked++ } else queue.handedToRelay(id)
                    reply.contentEquals(REPLY_REJECTED) -> queue.transportFailed(id, "rejected by receiver", now())
                    else -> {
                        val finalPeer = trust.find(t.envelope.recipientDeviceId)
                        val ok = finalPeer != null && String(Seal.open(E2e.session(me.keys, finalPeer), Envelope.decode(reply))) == id
                        if (ok) { queue.acknowledged(id); acked++ } else queue.transportFailed(id, "no valid acknowledgement", now())
                    }
                }
            } catch (e: Exception) { queue.transportFailed(id, e.message ?: "transfer error", now()); throw e }
        }
        return acked
    }

    // ---- Normal local Wi-Fi / hotspot mode (no Wi-Fi Direct): the hotspot phone listens, the other phone connects. ----

    /** Server side for one accepted connection: authenticate the peer, then push everything queued for that peer. Returns (peer id, acknowledged count). */
    fun serverPushOver(s: Socket, me: DeviceIdentity, trust: TrustStore, queue: TransferQueue, now: () -> Long): Pair<String, Int> {
        s.soTimeout = TIMEOUT_MS
        val w = Wire(s)
        val hop = handshake(w, me, trust)
        return hop.peer.deviceId to sendOver(w, hop, me, trust, queue, now, setOf(hop.peer.deviceId))
    }

    /** Client side: connect to the hotspot phone's address, authenticate, then receive and save what it pushes until it closes. */
    fun clientReceive(host: InetAddress, me: DeviceIdentity, trust: TrustStore, store: QueueStore, now: () -> Long, ackId: () -> String,
                      onReceived: (Received) -> Unit, onSession: (Session) -> Unit = {}, persist: ((Envelope, ByteArray) -> Unit)? = null) {
        Socket().use { s ->
            s.connect(InetSocketAddress(host, PORT), TIMEOUT_MS)
            serve(s, me, trust, store, null, now, ackId, onReceived, onSession, persist)
        }
    }

    // ---- Two-way sync: one connection carries referrals one way and the replies to them the other way. ----

    /** Hotspot phone, one accepted connection: send what is queued for this peer, then receive what it has for us. Returns (peer id, how many of ours it acknowledged). */
    fun syncServe(s: Socket, me: DeviceIdentity, trust: TrustStore, store: QueueStore, queue: TransferQueue, now: () -> Long, ackId: () -> String,
                  onReceived: (Received) -> Unit, persist: (Envelope, ByteArray) -> Unit): Pair<String, Int> {
        s.soTimeout = TIMEOUT_MS
        val w = Wire(s)
        val hop = handshake(w, me, trust)
        val sent = sendOver(w, hop, me, trust, queue, now, setOf(hop.peer.deviceId))
        w.o.hop(hop.key, TURN)
        receiveLoop(w, hop, me, trust, Receiver(me, store, null, persist), now, ackId, onReceived)
        return hop.peer.deviceId to sent
    }

    /** Other phone: connect, receive what the hotspot phone has for us, then send what we have for it. Returns how many of ours it acknowledged. */
    fun syncConnect(host: InetAddress, me: DeviceIdentity, trust: TrustStore, store: QueueStore, queue: TransferQueue, now: () -> Long, ackId: () -> String,
                    onReceived: (Received) -> Unit, persist: (Envelope, ByteArray) -> Unit, onSession: (Session) -> Unit = {}, port: Int = PORT): Int {
        Socket().use { s ->
            s.connect(InetSocketAddress(host, port), TIMEOUT_MS); s.soTimeout = TIMEOUT_MS
            val w = Wire(s)
            val hop = handshake(w, me, trust); onSession(hop)
            val ourTurn = receiveLoop(w, hop, me, trust, Receiver(me, store, null, persist), now, ackId, onReceived)
            return if (ourTurn) sendOver(w, hop, me, trust, queue, now, setOf(hop.peer.deviceId)) else 0
        }
    }
}
