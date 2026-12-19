package com.hc05.companion

import com.hc05.companion.core.p2p.*
import com.hc05.companion.network.SocketTransport
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import kotlin.concurrent.thread

/** Real TCP + signed handshake + AES-GCM (hop and end-to-end) + ack over 127.0.0.1. This is NOT a Wi-Fi Direct test. */
class SocketTransportLoopbackTest {
    private val now = System.currentTimeMillis()
    private fun id(d: String, w: String, r: Role) = DeviceIdentity(d, w, r, Crypto.newKeyPair())
    private fun td(x: DeviceIdentity, ok: Boolean = true) = TrustedDevice(x.deviceId, x.workerId, x.role, x.publicBytes, ok)
    private fun trust(vararg x: DeviceIdentity) = MemoryTrustStore().also { s -> x.forEach { s.save(td(it)) } }
    private val asha = id("D-A", "ASHA-1", Role.ASHA); private val anm = id("D-B", "ANM-1", Role.ANM)

    private fun run(rxTrust: TrustStore, queue: TransferQueue, txTrust: TrustStore, rxStore: QueueStore = MemoryQueueStore(), relay: TransferQueue? = null, me: DeviceIdentity = anm, recipients: Set<String> = setOf(me.deviceId)): List<Received> {
        val got = ArrayList<Received>()
        val server = thread { runCatching { SocketTransport.serveOnce(me, rxTrust, rxStore, relay, { now }, { "ACK-" + System.nanoTime() }, { got += it }) } }
        Thread.sleep(300)
        runCatching { SocketTransport.sendDue(InetAddress.getLoopbackAddress(), asha, txTrust, queue, me.deviceId, { now }, recipients) }
        server.join(5000); return got
    }
    private fun msg(to: DeviceIdentity, id: String, seq: Long, text: String = "synthetic referral") =
        Seal.build(E2e.session(asha.keys, td(to)), asha, to.deviceId, MessageType.REFERRAL, text.toByteArray(), id, seq, now)

    @Test fun transferIsDecryptedAcknowledgedAndOnlyThenMarkedDelivered() {
        val q = TransferQueue(MemoryQueueStore()); q.enqueue(msg(anm, "L1", 1), now, urgent = true)
        val got = run(trust(asha), q, trust(anm), q = q)
        val ok = got.single() as Received.Accepted
        assertEquals("synthetic referral", String(ok.payload))
        assertEquals(1, q.byStatus(TransferStatus.ACKNOWLEDGED).size); assertTrue(q.urgentOutstanding().isEmpty())
    }
    private fun run(rxTrust: TrustStore, queue: TransferQueue, txTrust: TrustStore, q: TransferQueue) = run(rxTrust, queue, txTrust, MemoryQueueStore(), null, anm, setOf("D-B"))

    @Test fun unpairedReceiverRefusesAndNothingIsMarkedDelivered() {
        val q = TransferQueue(MemoryQueueStore()); q.enqueue(msg(anm, "L2", 1), now, urgent = true)
        val got = run(MemoryTrustStore(), q, trust(anm), q = q)      // receiver has not paired with asha
        assertTrue(got.isEmpty())
        assertTrue(q.byStatus(TransferStatus.ACKNOWLEDGED).isEmpty()); assertEquals(1, q.urgentOutstanding().size)
        assertTrue(q.byStatus(TransferStatus.PENDING).isNotEmpty())   // goes back for retry, stays visible
    }

    @Test fun resendingTheSameMessageIsDeduplicatedNotReprocessed() {
        val rxStore = MemoryQueueStore(); val q1 = TransferQueue(MemoryQueueStore()); q1.enqueue(msg(anm, "L3", 1), now)
        run(trust(asha), q1, trust(anm), rxStore, null, anm, setOf("D-B"))
        val q2 = TransferQueue(MemoryQueueStore()); q2.enqueue(msg(anm, "L3", 1), now)
        val got = run(trust(asha), q2, trust(anm), rxStore, null, anm, setOf("D-B"))
        assertTrue(got.single() is Received.Duplicate); assertEquals(1, q2.byStatus(TransferStatus.ACKNOWLEDGED).size)
    }

    @Test fun relayPhoneHoldsMessageAndSenderOnlyMarksHandedOver() {
        val relay = id("D-R", "ASHA-2", Role.ASHA); val q = TransferQueue(MemoryQueueStore()); q.enqueue(msg(anm, "L4", 1), now)
        val relayQueue = TransferQueue(MemoryQueueStore())
        val got = run(trust(asha), q, trust(relay), MemoryQueueStore(), relayQueue, relay, setOf("D-B"))
        // the sender trusts the relay for the hop, but needs the final recipient's key for the ack check
        assertTrue(got.single() is Received.Held)
        assertTrue(q.byStatus(TransferStatus.ACKNOWLEDGED).isEmpty())
        assertEquals(1, relayQueue.due(now, "D-B").size)
    }

    /** A phone that is a little slow to read: the other side's hello and its first message are both waiting by the time it looks. */
    private class SlowToRead(private val s: java.net.Socket) : java.net.Socket() {
        private var first = true
        private val input = object : java.io.FilterInputStream(s.getInputStream()) {
            private fun pause() { if (first) { first = false; Thread.sleep(700) } }
            override fun read(): Int { pause(); return super.read() }
            override fun read(b: ByteArray, off: Int, len: Int): Int { pause(); return super.read(b, off, len) }
        }
        override fun getInputStream(): java.io.InputStream = input
        override fun getOutputStream(): java.io.OutputStream = s.getOutputStream()
        override fun setSoTimeout(timeout: Int) { s.soTimeout = timeout }
        override fun close() = s.close()
    }

    @Test fun aMessageThatArrivesTogetherWithTheHandshakeIsNotLost() {
        val q = TransferQueue(MemoryQueueStore()); q.enqueue(msg(anm, "L6", 1), now, urgent = true)
        val got = ArrayList<Received>()
        java.net.ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { srv ->
            val server = thread { runCatching { srv.accept().use { SocketTransport.serverPushOver(it, asha, trust(anm), q) { now } } } }
            SlowToRead(java.net.Socket(InetAddress.getLoopbackAddress(), srv.localPort)).use { s ->
                runCatching { SocketTransport.serve(s, anm, trust(asha), MemoryQueueStore(), null, { now }, { "ACK-1" }, { got += it }, {}) }
            }
            server.join(20_000)
        }
        assertEquals(listOf("L6"), got.filterIsInstance<Received.Accepted>().map { it.envelope.messageId })
        assertEquals(1, q.byStatus(TransferStatus.ACKNOWLEDGED).size)
    }

    /** One connection, both directions: the ASHA's referral goes over and the ANM's reply comes back. */
    private fun sync(serverQueue: TransferQueue, clientQueue: TransferQueue, serverGot: MutableList<String>, clientGot: MutableList<String>,
                     serverStore: QueueStore = MemoryQueueStore(), clientStore: QueueStore = MemoryQueueStore()) {
        java.net.ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { srv ->
            val server = thread { runCatching { srv.accept().use { SocketTransport.syncServe(it, asha, trust(anm), serverStore, serverQueue, { now }, { "ACK-s-" + System.nanoTime() }, {}, { _, p -> serverGot += String(p) }) } } }
            runCatching { SocketTransport.syncConnect(InetAddress.getLoopbackAddress(), anm, trust(asha), clientStore, clientQueue, { now }, { "ACK-c-" + System.nanoTime() }, {}, { _, p -> clientGot += String(p) }, port = srv.localPort) }
            server.join(20_000)
        }
    }
    private fun reply(id: String, seq: Long, text: String) =
        Seal.build(E2e.session(anm.keys, td(asha)), anm, asha.deviceId, MessageType.FOLLOW_UP_UPDATE, text.toByteArray(), id, seq, now)

    @Test fun oneSyncCarriesReferralsOneWayAndRepliesTheOtherWay() {
        val out = TransferQueue(MemoryQueueStore()).apply { enqueue(msg(anm, "S1", 1, "referral"), now, urgent = true) }
        val back = TransferQueue(MemoryQueueStore()).apply { enqueue(reply("S2", 1, "acknowledged by ANM"), now) }
        val atAsha = ArrayList<String>(); val atAnm = ArrayList<String>()
        sync(out, back, atAsha, atAnm)
        assertEquals(listOf("referral"), atAnm); assertEquals(listOf("acknowledged by ANM"), atAsha)
        assertEquals(1, out.byStatus(TransferStatus.ACKNOWLEDGED).size); assertEquals(1, back.byStatus(TransferStatus.ACKNOWLEDGED).size)
    }

    @Test fun aSyncWithNothingToSendStillCollectsTheReplies() {
        val back = TransferQueue(MemoryQueueStore()).apply { enqueue(reply("S3", 1, "reviewed"), now) }
        val atAsha = ArrayList<String>()
        sync(TransferQueue(MemoryQueueStore()), back, atAsha, ArrayList())
        assertEquals(listOf("reviewed"), atAsha)
    }

    @Test fun syncingTwiceDeliversNothingTwice() {
        val out = TransferQueue(MemoryQueueStore()).apply { enqueue(msg(anm, "S4", 1, "referral"), now) }
        val atAnm = ArrayList<String>(); val serverStore = MemoryQueueStore(); val clientStore = MemoryQueueStore()
        sync(out, TransferQueue(MemoryQueueStore()), ArrayList(), atAnm, serverStore, clientStore)
        sync(out, TransferQueue(MemoryQueueStore()), ArrayList(), atAnm, serverStore, clientStore)
        assertEquals(listOf("referral"), atAnm)
    }

    @Test fun aNewClientStillReceivesFromAHotspotPhoneRunningTheOlderApp() {
        val q = TransferQueue(MemoryQueueStore()).apply { enqueue(msg(anm, "S5", 1, "from an old phone"), now) }
        val atAnm = ArrayList<String>()
        java.net.ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { srv ->
            val server = thread { runCatching { srv.accept().use { SocketTransport.serverPushOver(it, asha, trust(anm), q) { now } } } }
            SocketTransport.syncConnect(InetAddress.getLoopbackAddress(), anm, trust(asha), MemoryQueueStore(), TransferQueue(MemoryQueueStore()), { now }, { "ACK-o" }, {}, { _, p -> atAnm += String(p) }, port = srv.localPort)
            server.join(20_000)
        }
        assertEquals(listOf("from an old phone"), atAnm)
    }

    @Test fun anOlderClientStillReceivesFromANewHotspotPhone() {
        val q = TransferQueue(MemoryQueueStore()).apply { enqueue(msg(anm, "S6", 1, "to an old phone"), now) }
        val got = ArrayList<Received>()
        java.net.ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { srv ->
            val server = thread { runCatching { srv.accept().use { SocketTransport.syncServe(it, asha, trust(anm), MemoryQueueStore(), q, { now }, { "ACK-n" }, {}, { _, _ -> }) } } }
            java.net.Socket(InetAddress.getLoopbackAddress(), srv.localPort).use { s -> runCatching { SocketTransport.serve(s, anm, trust(asha), MemoryQueueStore(), null, { now }, { "ACK-o2" }, { got += it }, {}) } }
            server.join(20_000)
        }
        assertEquals(listOf("S6"), got.filterIsInstance<Received.Accepted>().map { it.envelope.messageId })
        assertEquals(1, q.byStatus(TransferStatus.ACKNOWLEDGED).size)
    }

    @Test fun relaySayingItAlreadyHasTheMessageIsNotAnAcknowledgement() {
        val relay = id("D-R", "ASHA-2", Role.ASHA); val relayStore = MemoryQueueStore(); val relayQueue = TransferQueue(relayStore)
        val first = TransferQueue(MemoryQueueStore()); first.enqueue(msg(anm, "L5", 1), now)
        run(trust(asha), first, trust(relay), relayStore, relayQueue, relay, setOf("D-B"))
        // the relay's reply was lost, so the sender tries the same relay again
        val retry = TransferQueue(MemoryQueueStore()); retry.enqueue(msg(anm, "L5", 1), now)
        val got = run(trust(asha), retry, trust(relay), relayStore, relayQueue, relay, setOf("D-B"))
        assertTrue(got.single() is Received.Duplicate)
        assertTrue("the ANM never saw this message", retry.byStatus(TransferStatus.ACKNOWLEDGED).isEmpty())
        assertEquals(1, retry.byStatus(TransferStatus.DELIVERED).size)
    }
}
