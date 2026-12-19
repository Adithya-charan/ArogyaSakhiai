package com.hc05.companion.core.p2p

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeliveryOrderTest {
    private val now = 1_800_000_000_000L
    private val asha = DeviceIdentity("D-A", "ASHA-1", Role.ASHA, Crypto.newKeyPair())
    private val anm = DeviceIdentity("D-B", "ANM-1", Role.ANM, Crypto.newKeyPair())
    private fun trusted(d: DeviceIdentity) = TrustedDevice(d.deviceId, d.workerId, d.role, d.publicBytes, true)
    private val sending = E2e.session(asha.keys, trusted(anm))
    private val receiving = E2e.session(anm.keys, trusted(asha))
    private fun message(id: String, seq: Long, at: Long) =
        Seal.build(sending, asha, "D-B", MessageType.REFERRAL, id.toByteArray(), id, seq, at)

    /** The queue sends urgent messages first, so a receiver sees newer sequence numbers before older ones. */
    @Test fun aRoutineReferralQueuedBeforeAnUrgentOneIsStillDelivered() {
        val queue = TransferQueue(MemoryQueueStore())
        queue.enqueue(message("ROUTINE", seq = 1, at = now), now)
        queue.enqueue(message("URGENT", seq = 2, at = now + 1), now + 1, urgent = true)
        val due = queue.due(now + 10)
        assertEquals(listOf("URGENT", "ROUTINE"), due.map { it.envelope.messageId })

        val receiver = Receiver(anm, MemoryQueueStore())
        for (t in due) {
            val result = receiver.receive(receiving, t.envelope.encode(), now + 10) { "ACK-${t.envelope.messageId}" }
            assertTrue("${t.envelope.messageId} was not accepted: ${(result as? Received.Rejected)?.reason}", result is Received.Accepted)
        }
    }
}
