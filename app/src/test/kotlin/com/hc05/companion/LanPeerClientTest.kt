package com.hc05.companion

import com.hc05.companion.core.p2p.*
import com.hc05.companion.network.SocketTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.security.KeyFactory
import java.security.KeyPair
import java.security.spec.PKCS8EncodedKeySpec

/**
 * Computer half of the check in LanPeerServerTest: plays the ANM's device against a phone on the same Wi-Fi.
 * Skipped in a normal run. tools/lan_peer_check.sh sets the environment variables and starts both halves.
 */
class LanPeerClientTest {
    private class Dropped : Error("connection dropped on purpose")
    private fun env(name: String): String? = System.getenv(name)
    private fun now() = System.currentTimeMillis()

    @Test fun actAsTheAnmForAPhoneOnThisNetwork() {
        val host = env("HC_LAN_HOST")
        assumeTrue("run through tools/lan_peer_check.sh", host != null)
        val port = env("HC_LAN_PORT")!!.toInt()
        val phoneKey = env("HC_LAN_PHONE_PUB")!!.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val keys = KeyPair(Crypto.publicKey(File(env("HC_LAN_PUB")!!).readBytes()),
            KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(File(env("HC_LAN_KEY")!!).readBytes())))
        val me = DeviceIdentity("D-PC0001", "ANM-LAN", Role.ANM, keys)
        val phone = TrustedDevice("D-PHONE1", "ASHA-LAN", Role.ASHA, phoneKey, true)
        val trust = MemoryTrustStore().apply { save(phone) }
        val store = MemoryQueueStore()
        val received = ArrayList<ReferralPayload>()

        fun sync(queue: TransferQueue = TransferQueue(MemoryQueueStore()), who: DeviceIdentity = me,
                 persist: (Envelope, ByteArray) -> Unit = { _, p -> received += ReferralPayload.parse(p) }): Int =
            SocketTransport.syncConnect(InetAddress.getByName(host), who, trust, store, queue, ::now, { "ACK-" + System.nanoTime() }, {}, persist, port = port)
        fun reply(referralId: String, status: ReferralStatus, sequence: Long): Envelope = now().let { at ->
            Seal.build(E2e.session(keys, phone), me, phone.deviceId, MessageType.FOLLOW_UP_UPDATE,
                ReferralStatusPayload(referralId, status, at, me.workerId).toBytes(), "MSG-ST-$referralId-${status.name}", sequence, at)
        }
        fun queueOf(e: Envelope) = TransferQueue(MemoryQueueStore()).apply { enqueue(e, now()) }

        // 1. collect the urgent referral
        sync()
        val first = received.single()
        assertEquals("SYN-LAN1", first.memberRef); assertTrue(first.urgent)
        // 2. tell the ASHA it was seen
        val seen = reply(first.referralId, ReferralStatus.ACKNOWLEDGED, 1)
        assertEquals(1, sync(queueOf(seen)))
        // 3. the very same message again, as if our copy of the confirmation had been lost
        assertEquals(1, sync(queueOf(seen)))
        // 4. tell the ASHA it was reviewed
        assertEquals(1, sync(queueOf(reply(first.referralId, ReferralStatus.REVIEWED, 2))))
        // 5. receive the next referral, then drop the connection before confirming it
        assertThrows(Dropped::class.java) { sync(persist = { _, _ -> throw Dropped() }) }
        // 6. connect again
        received.clear()
        sync()
        assertEquals("SYN-LAN2", received.single().memberRef)
        // 7. a device the phone has never paired with
        received.clear()
        runCatching { sync(who = DeviceIdentity("D-STRANGE", "ANM-X", Role.ANM, Crypto.newKeyPair())) }
        assertTrue(received.isEmpty())
        // 8. our own device, after the phone has revoked it
        runCatching { sync() }
        assertTrue(received.isEmpty())
    }
}
