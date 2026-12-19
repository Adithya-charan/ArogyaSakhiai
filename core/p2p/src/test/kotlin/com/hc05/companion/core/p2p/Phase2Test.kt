package com.hc05.companion.core.p2p

import org.junit.Assert.*
import org.junit.Test
import java.io.*
import java.net.InetAddress
import kotlin.concurrent.thread

class Phase2Test {
    @Test fun identitySurvivesRestartAndIsOnlyStoredAsCiphertext() {
        val vault = SoftwareVault(); val blobs = MemoryBlobStore()
        val created = IdentityStore(vault, blobs).create("D-1", "ASHA-1", Role.ASHA)
        val raw = blobs.read()!!
        assertFalse(String(raw, Charsets.ISO_8859_1).contains("ASHA-1"))            // no plaintext id
        assertFalse(raw.toList().windowed(8).any { w -> w == created.keys.private.encoded.take(8) })
        val after = IdentityStore(vault, blobs).load()                              // "restart": new objects, same vault + blob
        assertEquals("D-1", after.deviceId); assertArrayEquals(created.publicBytes, after.publicBytes)
        val sig = Crypto.sign(after.keys.private, "x".toByteArray()); assertTrue(Crypto.verify(created.keys.public, "x".toByteArray(), sig))
    }

    @Test fun invalidatedKeyIsDetectedAndRecoveryStartsFresh() {
        val blobs = MemoryBlobStore(); val old = IdentityStore(SoftwareVault(), blobs).create("D-1", "ASHA-1", Role.ASHA)
        val newVault = IdentityStore(SoftwareVault(), blobs)                        // different wrapping key = invalidated keystore key
        assertThrows(KeyInvalidated::class.java) { newVault.load() }
        blobs.write(blobs.read()!!.also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() })
        assertThrows(KeyInvalidated::class.java) { IdentityStore(SoftwareVault(), blobs).load() }
        newVault.reset(); assertFalse(newVault.exists())
        val fresh = newVault.create("D-1", "ASHA-1", Role.ASHA)
        assertFalse(old.publicBytes.contentEquals(fresh.publicBytes))
    }

    private fun pairBoth(a: DeviceIdentity, b: DeviceIdentity, approveA: Boolean = true, approveB: Boolean = true): Pair<Result<PeerIdentity>, Result<PeerIdentity>> {
        val a2b = PipedOutputStream(); val b2a = PipedOutputStream()
        val inA = DataInputStream(PipedInputStream(b2a, 4096)); val inB = DataInputStream(PipedInputStream(a2b, 4096))
        var rb: Result<PeerIdentity> = Result.failure(Exception("not run"))
        val tb = thread { rb = runCatching { PairingSession(b, inB, DataOutputStream(b2a)).let { it.exchange(); it.complete(approveB) } } }
        val ra = runCatching { PairingSession(a, inA, DataOutputStream(a2b)).let { it.exchange(); it.complete(approveA) } }
        tb.join(5000); return ra to rb
    }
    private fun id(d: String, w: String, r: Role) = DeviceIdentity(d, w, r, Crypto.newKeyPair())

    @Test fun pairingNeedsBothApprovalsAndShowsTheSameCode() {
        val a = id("D-A", "ASHA-1", Role.ASHA); val b = id("D-B", "ANM-1", Role.ANM)
        val (ra, rb) = pairBoth(a, b)
        assertEquals("D-B", ra.getOrThrow().deviceId); assertEquals("D-A", rb.getOrThrow().deviceId)
        assertEquals(Role.ANM, ra.getOrThrow().role)
        assertTrue(ra.getOrThrow().publicKey.contentEquals(b.publicBytes))
        val (da, db) = pairBoth(a, b, approveA = true, approveB = false)
        assertTrue(da.isFailure); assertTrue(db.isFailure)
    }

    @Test fun pairedPeerCanHandshakeAndUnpairedCannot() {
        val a = id("D-A", "ASHA-1", Role.ASHA); val b = id("D-B", "ANM-1", Role.ANM)
        val (ra, rb) = pairBoth(a, b); val ta = MemoryTrustStore().apply { savePaired(ra.getOrThrow()) }; val tb = MemoryTrustStore().apply { savePaired(rb.getOrThrow()) }
        val ha = Handshake(a, ta); val hb = Handshake(b, tb); val ea = ha.hello(); val eb = hb.hello()
        assertArrayEquals(ha.finish(eb, ea).key, hb.finish(ea, eb).key)
        val revoked = MemoryTrustStore()                                          // "revoked": peer no longer in the store
        assertThrows(HandshakeException::class.java) { Handshake(a, revoked).finish(eb, ea) }
    }

    @Test fun referralPayloadValidation() {
        val ok = ReferralPayload("REF-001", "M-1234", "Synthetic: high BP", "ESC-6.4", true, 1L, "ASHA-1")
        assertEquals(ok, ReferralPayload.parse(ok.toBytes()))
        fun bad(m: Map<String, String>) = assertThrows(RejectedMessage::class.java) { ReferralPayload.parse(Payload.encode(m)) }
        val base = mapOf("referralId" to "REF-001", "memberRef" to "M-1", "reason" to "r", "section" to "", "urgent" to "true", "createdAt" to "1", "creator" to "ASHA-1")
        bad(base - "reason"); bad(base + ("urgent" to "yes")); bad(base + ("section" to "../etc")); bad(base + ("referralId" to "a b")); bad(base + ("reason" to "x".repeat(401)))
        assertThrows(RejectedMessage::class.java) { ReferralPayload.parse(byteArrayOf(1, 2, 3)) }
    }

    @Test fun diagnosticChannelOverLoopbackAndRefusesOtherContent() {
        var server: DiagResult? = null
        val t = thread { server = DiagnosticChannel.serveOnce(18989, 5000) }; Thread.sleep(300)
        val c = DiagnosticChannel.send(InetAddress.getLoopbackAddress(), 18989); t.join(5000)
        assertTrue(c.detail, c.ok); assertTrue(server!!.ok)
        var s2: DiagResult? = null
        val t2 = thread { s2 = DiagnosticChannel.serveOnce(18990, 5000) }; Thread.sleep(300)
        val c2 = DiagnosticChannel.send(InetAddress.getLoopbackAddress(), 18990, "{\"type\":\"REFERRAL\",\"message_id\":\"x\",\"message\":\"patient data\"}"); t2.join(5000)
        assertFalse(c2.ok); assertFalse(s2!!.ok)
        assertTrue(ConnectionTest.isValid(ConnectionTest.JSON))
    }

    /** Regression: a crash while saving must not burn the message id, otherwise the retry is dropped as a "duplicate" and the referral is lost. */
    @Test fun failedSaveIsNotMarkedSeenAndRetrySucceeds() {
        val a = id("D-A", "ASHA-1", Role.ASHA); val b = id("D-B", "ANM-1", Role.ANM)
        val tb = MemoryTrustStore().apply { save(TrustedDevice(a.deviceId, a.workerId, a.role, a.publicBytes, true)) }
        val e2eA = E2e.session(a.keys, TrustedDevice(b.deviceId, b.workerId, b.role, b.publicBytes, true)); val e2eB = E2e.session(b.keys, tb.find("D-A")!!)
        val now = System.currentTimeMillis(); val msg = Seal.build(e2eA, a, "D-B", MessageType.REFERRAL, "p".toByteArray(), "F1", 1, now)
        var fail = true; val saved = ArrayList<String>(); val store = MemoryQueueStore()
        val rx = Receiver(b, store, persist = { e, _ -> if (fail) throw IllegalStateException("disk full"); saved += e.messageId })
        assertTrue(rx.receive(e2eB, msg.encode(), now) { "A" } is Received.Rejected); assertFalse(store.seenMessage("F1")); assertTrue(saved.isEmpty())
        fail = false
        assertTrue(rx.receive(e2eB, msg.encode(), now) { "A" } is Received.Accepted); assertEquals(listOf("F1"), saved)
        assertTrue(rx.receive(e2eB, msg.encode(), now) { "A" } is Received.Duplicate); assertEquals(1, saved.size)
    }
}
