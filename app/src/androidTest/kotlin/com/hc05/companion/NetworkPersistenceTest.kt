package com.hc05.companion

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hc05.companion.core.database.HcDatabase
import com.hc05.companion.core.p2p.*
import com.hc05.companion.network.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import kotlin.concurrent.thread

/** EMULATOR tests: real Room, real Android Keystore, TCP over 127.0.0.1. None of this proves Wi-Fi Direct on a physical phone. */
@RunWith(AndroidJUnit4::class)
class NetworkPersistenceTest {
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun mem() = Room.inMemoryDatabaseBuilder(ctx, HcDatabase::class.java).allowMainThreadQueries().build()
    private fun identity(alias: String, id: String, w: String, r: Role) = IdentityStore(KeystoreVault(alias), MemoryBlobStore()).create(id, w, r)

    private class Side(val db: HcDatabase, val id: DeviceIdentity) {
        val dao = db.networkDao(); val store = RoomQueueStore(dao); val trust = RoomTrustStore(dao); val queue = TransferQueue(store, maxAttempts = 3, baseBackoffMs = 1)
        val repo = ReferralRepository(db, id, queue, trust)
    }
    private fun pairUp(a: Side, b: Side) { a.trust.save(TrustedDevice(b.id.deviceId, b.id.workerId, b.id.role, b.id.publicBytes, true)); b.trust.save(TrustedDevice(a.id.deviceId, a.id.workerId, a.id.role, a.id.publicBytes, true)) }
    private fun setup(): Pair<Side, Side> {
        val a = Side(mem(), identity("hc_test_a", "D-AAAA", "ASHA-T1", Role.ASHA)); val b = Side(mem(), identity("hc_test_b", "D-BBBB", "ANM-T1", Role.ANM)); pairUp(a, b); toClose += a.db; toClose += b.db; return a to b
    }
    private val toClose = ArrayList<HcDatabase>()
    @After fun close() { toClose.forEach { runCatching { it.close() } } }

    private fun receive(b: Side, a: Side, persist: ((Envelope, ByteArray) -> Unit)? = null, waitMs: Int = 8000): List<Received> {
        val got = ArrayList<Received>()
        val t = thread { runCatching { SocketTransport.serveOnce(b.id, b.trust, b.store, null, { System.currentTimeMillis() }, { "ACK-" + System.nanoTime() }, { got += it }, persist = persist ?: { e, p -> b.repo.persistIncoming(e, p) }, waitMs = waitMs) } }
        Thread.sleep(400); runCatching { SocketTransport.sendDue(InetAddress.getLoopbackAddress(), a.id, a.trust, a.queue, b.id.deviceId, { System.currentTimeMillis() }) }
        t.join(10000); return got
    }

    @Test fun referralIsEncryptedTransferredSavedAcknowledgedAndOnlyThenDelivered() {
        val (a, b) = setup()
        val ref = a.repo.create("SYN-1234", "Synthetic referral", "ESC-6.4", true, a.trust.find("D-BBBB")!!)
        assertEquals("PENDING_TRANSFER", a.dao.referral(ref)!!.status); assertEquals(1, a.queue.urgentOutstanding().size)
        assertFalse(String(a.dao.message("MSG-$ref")!!.envelope, Charsets.ISO_8859_1).contains("Synthetic referral"))   // ciphertext at rest
        val got = receive(b, a)
        assertTrue(got.single() is Received.Accepted)
        a.repo.refresh()
        assertEquals("DELIVERED", a.dao.referral(ref)!!.status); assertTrue(a.queue.urgentOutstanding().isEmpty())
        val r = b.dao.referral(ref)!!; assertEquals("RECEIVED", r.status); assertEquals("SYN-1234", r.memberRef); assertEquals("ANM-T1", r.recipientWorkerId)
        assertTrue(b.dao.recentAudit(5).any { it.action == "REFERRAL_RECEIVED" })
    }

    @Test fun duplicateDeliveryDoesNotCreateASecondRecord() {
        val (a, b) = setup(); val ref = a.repo.create("SYN-1", "dup test", null, false, a.trust.find("D-BBBB")!!)
        receive(b, a)
        val env = a.queueStore().get("MSG-$ref")!!.envelope
        a.store.put(QueuedTransfer(env, TransferStatus.PENDING, 0, 0, null, false))     // pretend the ack was lost: sender retries
        val got = receive(b, a)
        assertTrue(got.single() is Received.Duplicate)
        assertEquals(1, b.dao.referrals().count { it.referralId == ref }); assertEquals(1, b.dao.seenCount("MSG-$ref"))
    }
    private fun Side.queueStore() = store

    @Test fun failedSaveKeepsMessagePendingAndNothingIsMarkedDelivered() {
        val (a, b) = setup(); val ref = a.repo.create("SYN-2", "disk full test", null, true, a.trust.find("D-BBBB")!!)
        receive(b, a, persist = { _, _ -> throw IllegalStateException("disk full") })
        a.repo.refresh()
        assertNotEquals("DELIVERED", a.dao.referral(ref)!!.status); assertEquals(0, b.dao.referralCount(ref)); assertEquals(0, b.dao.seenCount("MSG-$ref"))
        assertEquals("PENDING", a.dao.message("MSG-$ref")!!.status); assertEquals(1, a.queue.urgentOutstanding().size)
        Thread.sleep(50)
        assertTrue(receive(b, a).single() is Received.Accepted)       // retry succeeds
        assertEquals(1, b.dao.referralCount(ref))
    }

    @Test fun revokedDeviceIsRefusedOnTheNextConnection() {
        val (a, b) = setup(); val ref = a.repo.create("SYN-3", "revoke test", null, false, a.trust.find("D-BBBB")!!)
        b.trust.revoke("D-AAAA")
        val got = receive(b, a, waitMs = 3000)
        assertTrue(got.isEmpty()); assertEquals(0, b.dao.referralCount(ref)); assertNotEquals("ACKNOWLEDGED", a.dao.message("MSG-$ref")!!.status)
    }

    @Test fun expiredMessageIsNeverSentAndShowsAsFailed() {
        val (a, _) = setup(); val e2e = E2e.session(a.id.keys, a.trust.find("D-BBBB")!!)
        val old = System.currentTimeMillis() - 10_000
        a.queue.enqueue(Seal.build(e2e, a.id, "D-BBBB", MessageType.REFERRAL, "x".toByteArray(), "EXP-1", 1, old, 1000), old)
        assertTrue(a.queue.due(System.currentTimeMillis()).isEmpty()); assertEquals(1, a.queue.failed().size); assertEquals("expired", a.dao.message("EXP-1")!!.lastError)
    }

    @Test fun failedTransfersStayVisibleAndCanBeRetriedByHand() {
        val (a, _) = setup(); val ref = a.repo.create("SYN-4", "retry", null, false, a.trust.find("D-BBBB")!!)
        repeat(3) { a.queue.begin("MSG-$ref"); a.queue.transportFailed("MSG-$ref", "no route", it + 1000L) }
        a.repo.refresh(); assertEquals("FAILED", a.dao.referral(ref)!!.status); assertEquals(1, a.queue.failed().size)
        a.queue.manualRetry("MSG-$ref", 5000); assertEquals("PENDING", a.dao.message("MSG-$ref")!!.status)
    }

    @Test fun interruptedTransferIsRecoveredAfterProcessDeath() {
        val (a, _) = setup(); val ref = a.repo.create("SYN-5", "crash", null, true, a.trust.find("D-BBBB")!!)
        a.queue.begin("MSG-$ref")                                       // process killed here: row says IN_PROGRESS
        assertEquals("IN_PROGRESS", a.dao.message("MSG-$ref")!!.status)
        assertEquals(1, a.store.recoverInterrupted(System.currentTimeMillis())); assertEquals("PENDING", a.dao.message("MSG-$ref")!!.status)
    }

    @Test fun relayHeldInRoomIsForwardedLaterWithoutBeingReadable() {
        val a = Side(mem(), identity("hc_test_a", "D-AAAA", "ASHA-T1", Role.ASHA)); val r = Side(mem(), identity("hc_test_r", "D-RRRR", "ASHA-T2", Role.ASHA)); val b = Side(mem(), identity("hc_test_b", "D-BBBB", "ANM-T1", Role.ANM))
        toClose += listOf(a.db, r.db, b.db)
        pairUp(a, r); pairUp(r, b); a.trust.save(TrustedDevice(b.id.deviceId, b.id.workerId, b.id.role, b.id.publicBytes, true)); b.trust.save(TrustedDevice(a.id.deviceId, a.id.workerId, a.id.role, a.id.publicBytes, true))
        val ref = a.repo.create("SYN-6", "relay test", "ESC-6.4", true, a.trust.find("D-BBBB")!!)
        // hop 1: a -> relay (relay persists the held message in ITS Room queue)
        val relayQueue = TransferQueue(RoomQueueStore(r.dao)); val held = ArrayList<Received>()
        val t = thread { runCatching { SocketTransport.serveOnce(r.id, r.trust, r.store, relayQueue, { System.currentTimeMillis() }, { "X" }, { held += it }, waitMs = 8000) } }
        Thread.sleep(400); runCatching { SocketTransport.sendDue(InetAddress.getLoopbackAddress(), a.id, a.trust, a.queue, "D-RRRR", { System.currentTimeMillis() }, setOf("D-BBBB")) }; t.join(10000)
        assertTrue(held.single() is Received.Held); assertEquals(0, r.dao.referralCount(ref))                 // relay has no referral record: it cannot read it
        assertEquals("DELIVERED", a.dao.message("MSG-$ref")!!.status)                                       // handed over, NOT acknowledged
        assertEquals(1, relayQueue.due(System.currentTimeMillis(), "D-BBBB").size)
        // hop 2: relay -> b later; b acknowledges to the relay hop, final ack to a is NOT implemented (documented)
        val got = ArrayList<Received>()
        val t2 = thread { runCatching { SocketTransport.serveOnce(b.id, b.trust, b.store, null, { System.currentTimeMillis() }, { "ACK2" }, { got += it }, persist = { e, p -> b.repo.persistIncoming(e, p) }, waitMs = 8000) } }
        Thread.sleep(400); runCatching { SocketTransport.sendDue(InetAddress.getLoopbackAddress(), r.id, r.trust, relayQueue, "D-BBBB", { System.currentTimeMillis() }) }; t2.join(10000)
        assertTrue(got.single() is Received.Accepted); assertEquals(1, b.dao.referralCount(ref))
    }

    // ---- Keystore / restart ----
    @Test fun keystoreIdentityInvalidationAndRecovery() {
        val blobs = FileBlobStore(ctx, "ks_test_identity.bin"); blobs.clear(); val vault = KeystoreVault("hc_test_inval")
        val st = IdentityStore(vault, blobs); val id = st.create("D-KS01", "ASHA-K", Role.ASHA)
        assertEquals("D-KS01", IdentityStore(KeystoreVault("hc_test_inval"), blobs).load().deviceId)
        vault.deleteKey()                                               // the Keystore key disappears (e.g. security reset)
        assertThrows(KeyInvalidated::class.java) { IdentityStore(KeystoreVault("hc_test_inval"), blobs).load() }
        st.reset(); val fresh = st.create("D-KS01", "ASHA-K", Role.ASHA); assertFalse(fresh.publicBytes.contentEquals(id.publicBytes))
        blobs.clear(); vault.deleteKey()
    }

    private val persistBlobs get() = FileBlobStore(ctx, "restart_identity.bin")
    private val pubFile get() = java.io.File(ctx.filesDir, "restart_pub.hex")

    /** Step 1 of the restart test. Run, then `am force-stop`, then run [restartStep2_everythingSurvives] in a NEW process. */
    @Test fun restartStep1_seed() {
        persistBlobs.clear(); KeystoreVault("hc_restart").deleteKey()
        val id = IdentityStore(KeystoreVault("hc_restart"), persistBlobs).create("D-RST1", "ASHA-R", Role.ASHA)
        pubFile.writeText(Crypto.hex(id.publicBytes))
        ctx.deleteDatabase("restart_q.db")
        val db = Room.databaseBuilder(ctx, HcDatabase::class.java, "restart_q.db").allowMainThreadQueries().build()
        val peer = identity("hc_restart_peer", "D-PEER", "ANM-R", Role.ANM); val dao = db.networkDao()
        val trust = RoomTrustStore(dao); trust.save(TrustedDevice(peer.deviceId, peer.workerId, peer.role, peer.publicBytes, true))
        val queue = TransferQueue(RoomQueueStore(dao)); val repo = ReferralRepository(db, id, queue, trust)
        val ref = repo.create("SYN-R1", "restart test", "ESC-6.4", true, trust.find("D-PEER")!!); java.io.File(ctx.filesDir, "restart_ref.txt").writeText(ref)
        queue.begin("MSG-$ref")      // leave it IN_PROGRESS to simulate being killed mid-transfer
        db.close()
    }
    @Test fun restartStep2_everythingSurvives() {
        val id = IdentityStore(KeystoreVault("hc_restart"), persistBlobs).load()
        assertEquals(pubFile.readText(), Crypto.hex(id.publicBytes)); assertEquals("D-RST1", id.deviceId)
        val db = Room.databaseBuilder(ctx, HcDatabase::class.java, "restart_q.db").allowMainThreadQueries().build(); val dao = db.networkDao()
        val ref = java.io.File(ctx.filesDir, "restart_ref.txt").readText()
        assertEquals("IN_PROGRESS", dao.message("MSG-$ref")!!.status)
        val store = RoomQueueStore(dao); assertEquals(1, store.recoverInterrupted(System.currentTimeMillis()))
        val q = TransferQueue(store); assertEquals(1, q.urgentOutstanding().size); assertEquals(1, q.due(System.currentTimeMillis()).size)
        assertNotNull(RoomTrustStore(dao).find("D-PEER")); assertEquals("PENDING_TRANSFER", dao.referral(ref)!!.status)
        db.close(); ctx.deleteDatabase("restart_q.db"); persistBlobs.clear(); KeystoreVault("hc_restart").deleteKey()
    }

    // ---- roles (Phase 4) ----
    @Test fun anmCannotCreateAndAshaCannotReceiveOrReview() {
        val (a, b) = setup()
        assertThrows(SecurityException::class.java) { b.repo.create("SYN-9", "anm may not create", null, false, b.trust.find("D-AAAA")!!) }
        val ref = a.repo.create("SYN-7", "role test", null, false, a.trust.find("D-BBBB")!!)
        val env = Envelope.decode(a.dao.message("MSG-$ref")!!.envelope)
        val payload = ReferralPayload("REF-X", "SYN-7", "x", null, false, 1L, "ASHA-T1").toBytes()
        assertThrows(SecurityException::class.java) { a.repo.persistIncoming(env, payload) }           // an ASHA phone does not receive referrals
        assertThrows(SecurityException::class.java) { a.repo.acknowledge(ref) }                          // nor acknowledge
    }

    @Test fun anmAcknowledgesThenReviewsInOrderAndTheStepsAreAudited() {
        val (a, b) = setup(); val ref = a.repo.create("SYN-8", "ack then review", null, true, a.trust.find("D-BBBB")!!)
        receive(b, a)
        assertThrows(IllegalTransition::class.java) { b.repo.review(ref) }                                // review before acknowledge is refused
        b.repo.acknowledge(ref); assertEquals("ACKNOWLEDGED", b.dao.referral(ref)!!.status)
        b.repo.review(ref); assertEquals("REVIEWED", b.dao.referral(ref)!!.status)
        assertTrue(b.dao.recentAudit(10).map { it.action }.containsAll(listOf("REFERRAL_ACKNOWLEDGED", "REFERRAL_REVIEWED")))
        assertFalse(a.dao.referral(ref)!!.status in listOf("ACKNOWLEDGED", "REVIEWED"))   // nothing changes on the sender's phone until the two phones sync
    }

    // ---- ASHA <-> ANM collaboration: replies, follow-ups, household updates ----

    /** One two-way sync over loopback: [server] plays the hotspot phone. */
    private fun sync(server: Side, client: Side) {
        java.net.ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { srv ->
            val t = thread { runCatching { srv.accept().use { SocketTransport.syncServe(it, server.id, server.trust, server.store, server.queue, { System.currentTimeMillis() }, { "ACK-" + System.nanoTime() }, {}, { e, p -> server.repo.persistIncoming(e, p) }) } } }
            SocketTransport.syncConnect(InetAddress.getLoopbackAddress(), client.id, client.trust, client.store, client.queue, { System.currentTimeMillis() }, { "ACK-" + System.nanoTime() }, {}, { e, p -> client.repo.persistIncoming(e, p) }, port = srv.localPort)
            t.join(20_000)
        }
    }

    @Test fun theAnmsReplyReachesTheAshaAtTheNextSync() {
        val (a, b) = setup(); val ref = a.repo.create("SYN-10", "reply test", "ESC-6.4", true, a.trust.find("D-BBBB")!!)
        sync(a, b); a.repo.refresh()
        assertEquals("DELIVERED", a.dao.referral(ref)!!.status)
        b.repo.acknowledge(ref); sync(a, b); a.repo.refresh()
        assertEquals("ACKNOWLEDGED", a.dao.referral(ref)!!.status)
        b.repo.review(ref); sync(a, b); a.repo.refresh()
        assertEquals("REVIEWED", a.dao.referral(ref)!!.status)
        assertEquals(1, b.dao.referralCount(ref)); assertEquals(1, a.dao.referralCount(ref))
    }

    @Test fun aReplyFromAnAnmTheReferralWasNotSentToIsRefused() {
        val (a, _) = setup(); val c = Side(mem(), identity("hc_test_r", "D-CCCC", "ANM-T2", Role.ANM)); toClose += c.db; pairUp(a, c)
        val ref = a.repo.create("SYN-11", "not yours", null, false, a.trust.find("D-BBBB")!!)
        val now = System.currentTimeMillis(); val payload = ReferralStatusPayload(ref, ReferralStatus.REVIEWED, now, "ANM-T2").toBytes()
        val env = Seal.build(E2e.session(c.id.keys, c.trust.find("D-AAAA")!!), c.id, "D-AAAA", MessageType.FOLLOW_UP_UPDATE, payload, "MSG-FORGED", 7, now)
        assertThrows(SecurityException::class.java) { a.repo.persistIncoming(env, payload) }
        assertEquals("PENDING_TRANSFER", a.dao.referral(ref)!!.status); assertEquals(0, a.dao.seenCount("MSG-FORGED"))
    }

    @Test fun aLateSeenReplyDoesNotUndoAReview() {
        val (a, b) = setup(); val ref = a.repo.create("SYN-12", "ordering", null, false, a.trust.find("D-BBBB")!!)
        val now = System.currentTimeMillis()
        fun reply(s: ReferralStatus, seq: Long) { val p = ReferralStatusPayload(ref, s, now, "ANM-T1").toBytes(); a.repo.persistIncoming(Seal.build(E2e.session(b.id.keys, b.trust.find("D-AAAA")!!), b.id, "D-AAAA", MessageType.FOLLOW_UP_UPDATE, p, "MSG-ORD-$seq", seq, now), p) }
        reply(ReferralStatus.REVIEWED, 2); reply(ReferralStatus.ACKNOWLEDGED, 1)
        assertEquals("REVIEWED", a.dao.referral(ref)!!.status)
    }

    @Test fun aReferralThatNamesAnotherWorkerAsItsAuthorIsRefused() {
        val (a, b) = setup(); val now = System.currentTimeMillis()
        val payload = ReferralPayload("REF-FAKE1", "SYN-13", "x", null, false, now, "ASHA-SOMEONE-ELSE").toBytes()
        val env = Seal.build(E2e.session(a.id.keys, a.trust.find("D-BBBB")!!), a.id, "D-BBBB", MessageType.REFERRAL, payload, "MSG-FAKE1", 9, now)
        assertThrows(SecurityException::class.java) { b.repo.persistIncoming(env, payload) }
        assertEquals(0, b.dao.referralCount("REF-FAKE1"))
    }

    @Test fun aMessageTypeTheAppCannotSaveIsNotAcknowledged() {
        val (a, b) = setup(); val now = System.currentTimeMillis()
        a.queue.enqueue(Seal.build(E2e.session(a.id.keys, a.trust.find("D-BBBB")!!), a.id, "D-BBBB", MessageType.LEARNING_PACKAGE, "x".toByteArray(), "MSG-LEARN", 11, now), now)
        sync(a, b)
        assertNotEquals("ACKNOWLEDGED", a.dao.message("MSG-LEARN")!!.status); assertEquals(0, b.dao.seenCount("MSG-LEARN"))
    }

    @Test fun aRoutineReferralCreatedBeforeAnUrgentOneIsStillDelivered() {
        val (a, b) = setup(); val to = a.trust.find("D-BBBB")!!
        val routine = a.repo.create("SYN-14", "routine first", null, false, to); val urgent = a.repo.create("SYN-15", "urgent second", null, true, to)
        sync(a, b); a.repo.refresh()
        assertEquals("DELIVERED", a.dao.referral(urgent)!!.status); assertEquals("DELIVERED", a.dao.referral(routine)!!.status)
    }

    @Test fun aFollowUpReachesTheOtherWorker() {
        val (a, b) = setup(); val ref = a.repo.create("SYN-16", "follow-up", null, false, a.trust.find("D-BBBB")!!)
        sync(a, b)
        b.repo.recordFollowUp(ref, FollowUpAction.NEEDS_HOME_VISIT); sync(a, b)
        assertEquals(listOf("NEEDS_HOME_VISIT"), a.dao.followUpsFor(ref).map { it.action })
        a.repo.recordFollowUp(ref, FollowUpAction.VISITED_AT_HOME); sync(a, b)
        assertEquals(listOf("NEEDS_HOME_VISIT", "VISITED_AT_HOME"), b.dao.followUpsFor(ref).map { it.action })
    }

    @Test fun twoDifferentEditsAreBothKeptUntilTheAnmChooses() {
        val (a, b) = setup(); val a2 = Side(mem(), identity("hc_test_r", "D-DDDD", "ASHA-T2", Role.ASHA)); toClose += a2.db; pairUp(a2, b)
        val first = a.repo.sendHouseholdUpdate("SYN-H1", "moved to ward 4", a.trust.find("D-BBBB")!!)
        val second = a2.repo.sendHouseholdUpdate("SYN-H1", "moved to ward 7", a2.trust.find("D-BBBB")!!)
        sync(a, b); assertTrue(b.dao.openConflicts().isEmpty())
        sync(a2, b)
        val conflict = b.dao.openConflicts().single()
        assertEquals(setOf(first, second), conflict.versionUpdateIds.split(',').toSet())
        assertEquals(mapOf(first to "ACCEPTED", second to "CONFLICT"), b.dao.updateEvents("SYN-H1").associate { it.updateId to it.validationStatus })
        b.repo.resolveConflict(conflict.conflictId, second)
        assertTrue(b.dao.openConflicts().isEmpty())
        assertEquals(mapOf(first to "SUPERSEDED", second to "ACCEPTED"), b.dao.updateEvents("SYN-H1").associate { it.updateId to it.validationStatus })
        assertTrue(b.dao.recentAudit(10).any { it.action == "CONFLICT_RESOLVED" })
    }

    @Test fun anAshaCannotResolveAConflict() {
        val (a, _) = setup()
        assertThrows(SecurityException::class.java) { a.repo.resolveConflict("CF-anything", "HU-anything") }
    }

    @Test fun historyHoldsIdsAndActionsButNotWhatWasWritten() {
        val (a, b) = setup(); val ref = a.repo.create("SYN-17", "private reason text", null, false, a.trust.find("D-BBBB")!!)
        a.repo.sendHouseholdUpdate("SYN-H2", "private note text", a.trust.find("D-BBBB")!!)
        sync(a, b); b.repo.acknowledge(ref)
        val audit = (a.dao.recentAudit(50) + b.dao.recentAudit(50)).joinToString { "${it.action} ${it.subjectId} ${it.detail}" }
        assertFalse(audit.contains("private reason text")); assertFalse(audit.contains("private note text"))
    }
}
