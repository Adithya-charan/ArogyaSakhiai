package com.hc05.companion.core.p2p

import org.junit.Assert.*
import org.junit.Test

class P2pTest {
    private fun id(d: String, w: String, r: Role) = DeviceIdentity(d, w, r, Crypto.newKeyPair())
    private fun trust(vararg ids: DeviceIdentity, approved: Boolean = true) = MemoryTrustStore().also { s -> ids.forEach { s.save(TrustedDevice(it.deviceId, it.workerId, it.role, it.publicBytes, approved)) } }
    private fun connect(a: DeviceIdentity, b: DeviceIdentity): Pair<Session, Session> {
        val ha = Handshake(a, trust(b)); val hb = Handshake(b, trust(a))
        val ea = ha.hello(); val eb = hb.hello()
        return ha.finish(eb, ea) to hb.finish(ea, eb)
    }
    private val asha = id("D-A", "ASHA-1", Role.ASHA); private val anm = id("D-B", "ANM-1", Role.ANM)
    private val now = 1_800_000_000_000L

    @Test fun bothSidesDeriveTheSameKey() { val (a, b) = connect(asha, anm); assertArrayEquals(a.key, b.key); assertEquals(32, a.key.size) }

    @Test fun unpairedOrUnapprovedOrWrongKeyIsRejected() {
        val h = Handshake(asha, MemoryTrustStore()); val other = Handshake(anm, trust(asha)).hello()
        assertThrows(HandshakeException::class.java) { h.finish(other, h.hello()) }
        val h2 = Handshake(asha, trust(anm, approved = false))
        assertThrows(HandshakeException::class.java) { h2.finish(other, h2.hello()) }
        val impostor = id("D-B", "ANM-1", Role.ANM)               // claims anm's id with a different key
        val h3 = Handshake(asha, trust(anm)); val bad = Handshake(impostor, trust(asha)).hello()
        assertThrows(HandshakeException::class.java) { h3.finish(bad, h3.hello()) }
    }

    @Test fun forgedSignatureIsRejected() {
        val h = Handshake(asha, trust(anm)); val real = Handshake(anm, trust(asha)).hello()
        val forged = Hello(real.deviceId, real.workerId, real.role, real.identityKey, real.ephemeralKey, real.nonce, real.signature.copyOf().also { it[it.size - 3] = (it[it.size - 3] + 1).toByte() })
        assertThrows(HandshakeException::class.java) { h.finish(forged, h.hello()) }
        val swapped = Hello(real.deviceId, real.workerId, real.role, real.identityKey, Crypto.newKeyPair().public.encoded, real.nonce, real.signature)
        assertThrows(HandshakeException::class.java) { h.finish(swapped, h.hello()) }
    }

    @Test fun pairingCodeMatchesOnBothPhones() { assertEquals(Crypto.pairingCode(asha.publicBytes, anm.publicBytes), Crypto.pairingCode(anm.publicBytes, asha.publicBytes)); assertEquals(6, Crypto.pairingCode(asha.publicBytes, anm.publicBytes).length) }

    private fun send(s: Session, from: DeviceIdentity, to: String, text: String, id: String, seq: Long) = Seal.build(s, from, to, MessageType.REFERRAL, text.toByteArray(), id, seq, now)

    @Test fun deliversDecryptsAndAcknowledges() {
        val (sa, sb) = connect(asha, anm); val rx = Receiver(anm, MemoryQueueStore())
        val e = send(sa, asha, "D-B", "synthetic referral", "M1", 1)
        assertFalse(String(e.encryptedPayload).contains("synthetic"))
        val r = rx.receive(sb, e.encode(), now) { "ACK1" } as Received.Accepted
        assertEquals("synthetic referral", String(r.payload))
        assertEquals(MessageType.ACKNOWLEDGEMENT, r.ack.messageType)
        assertEquals("M1", String(Seal.open(sa, r.ack)))
    }

    @Test fun tamperedHeaderPayloadTruncationAndWrongKeyAreRejected() {
        val (sa, sb) = connect(asha, anm); val rx = Receiver(anm, MemoryQueueStore())
        val e = send(sa, asha, "D-B", "x", "M2", 1)
        val flipped = e.copy(encryptedPayload = e.encryptedPayload.copyOf().also { it[20] = (it[20] + 1).toByte() })
        assertTrue(rx.receive(sb, flipped.encode(), now) { "A" } is Received.Rejected)
        assertTrue(rx.receive(sb, e.copy(messageType = MessageType.HOUSEHOLD_UPDATE).encode(), now) { "A" } is Received.Rejected)
        assertTrue(rx.receive(sb, e.encode().copyOf(30), now) { "A" } is Received.Rejected)
        val (_, other) = connect(id("D-C", "ASHA-2", Role.ASHA), anm)
        assertTrue(rx.receive(other, e.encode(), now) { "A" } is Received.Rejected)
        assertTrue(rx.receive(sb, e.encode(), now) { "A" } is Received.Accepted)   // the untouched original still works
    }

    @Test fun duplicatesReplaysExpiryAndBadVersionAreRejected() {
        val (sa, sb) = connect(asha, anm); val st = MemoryQueueStore(); val rx = Receiver(anm, st)
        val e1 = send(sa, asha, "D-B", "a", "M3", 5)
        assertTrue(rx.receive(sb, e1.encode(), now) { "A" } is Received.Accepted)
        assertTrue(rx.receive(sb, e1.encode(), now) { "A" } is Received.Duplicate)
        val replay = send(sa, asha, "D-B", "old", "M4", 5)                     // new id, old sequence
        assertTrue(rx.receive(sb, replay.encode(), now) { "A" } is Received.Rejected)
        val expired = Seal.build(sa, asha, "D-B", MessageType.REFERRAL, "e".toByteArray(), "M5", 9, now - 10_000, 1000)
        assertTrue(rx.receive(sb, expired.encode(), now) { "A" } is Received.Rejected)
        val v2 = send(sa, asha, "D-B", "v", "M6", 10).copy(schemaVersion = 2)
        assertTrue(rx.receive(sb, v2.encode(), now) { "A" } is Received.Rejected)
    }

    @Test fun queueRetriesBacksOffFailsAndStaysVisible() {
        val (sa, _) = connect(asha, anm); val q = TransferQueue(MemoryQueueStore(), maxAttempts = 2, baseBackoffMs = 1000)
        q.enqueue(send(sa, asha, "D-B", "r", "Q1", 1), now, urgent = true); q.enqueue(send(sa, asha, "D-B", "r", "Q1", 1), now)
        assertEquals(1, q.due(now).size)
        q.begin("Q1"); q.transportFailed("Q1", "socket closed", now)
        assertTrue(q.due(now).isEmpty()); assertEquals(1, q.due(now + 1000).size)
        q.begin("Q1"); q.transportFailed("Q1", "socket closed", now + 1000)
        assertEquals(1, q.failed().size); assertEquals(1, q.urgentOutstanding().size)
        q.manualRetry("Q1", now + 2000); assertEquals(1, q.due(now + 2000).size)
        q.begin("Q1"); assertTrue(q.byStatus(TransferStatus.DELIVERED).isEmpty())   // written to socket is not delivered
        q.acknowledged("Q1"); assertTrue(q.urgentOutstanding().isEmpty())
    }

    @Test fun relayHoldsOpaqueMessageAndFinalRecipientAcknowledges() {
        val relay = id("D-R", "ASHA-2", Role.ASHA)
        val tAnm = TrustedDevice(anm.deviceId, anm.workerId, anm.role, anm.publicBytes, true)
        val tAsha = TrustedDevice(asha.deviceId, asha.workerId, asha.role, asha.publicBytes, true)
        val e2eSender = E2e.session(asha.keys, tAnm); val e2eRecipient = E2e.session(anm.keys, tAsha)
        val msg = Seal.build(e2eSender, asha, "D-B", MessageType.REFERRAL, "relayed synthetic referral".toByteArray(), "R1", 1, now)
        // hop 1: asha -> relay (relay is not the recipient, so it can only hold it)
        val (_, relaySide) = connect(asha, relay)
        val relayQueue = TransferQueue(MemoryQueueStore()); val relayRx = Receiver(relay, MemoryQueueStore(), relayQueue)
        assertTrue(relayRx.receive(relaySide, msg.encode(), now) { "X" } is Received.Held)
        assertTrue(relayRx.receive(relaySide, msg.encode(), now) { "X" } is Received.Duplicate)
        assertEquals(1, relayQueue.due(now, "D-B").size)
        assertTrue(relayQueue.due(now, "D-Z").isEmpty())
        // the relay cannot read it
        assertNull(Crypto.open(relaySide.key, msg.encryptedPayload, msg.header()))
        // hop 2 later: relay -> anm; anm opens with the end-to-end session and acknowledges to the original sender
        val held = relayQueue.due(now, "D-B").single().envelope
        val rx = Receiver(anm, MemoryQueueStore())
        val got = rx.receive(e2eRecipient, held.encode(), now + 60_000) { "ACK-R1" } as Received.Accepted
        assertEquals("relayed synthetic referral", String(got.payload))
        assertEquals("R1", String(Seal.open(e2eSender, got.ack)))
    }

    @Test fun conflictsAreKeptAndOnlyAnmResolves() {
        val log = UpdateLog()
        fun ev(id: String, w: String, rev: Int, base: Int, d: String) = UpdateEvent(id, "HH-1", w, now, rev, base, "BP", d, "device")
        assertEquals(UpdateLog.Outcome.APPLIED, log.apply(ev("U1", "ASHA-1", 1, 0, "120/80"), Role.ASHA, "ASHA-1"))
        assertEquals(UpdateLog.Outcome.DUPLICATE, log.apply(ev("U1", "ASHA-1", 1, 0, "120/80"), Role.ASHA, "ASHA-1"))
        assertEquals(UpdateLog.Outcome.APPLIED, log.apply(ev("U2", "ASHA-1", 2, 1, "130/85"), Role.ASHA, "ASHA-1"))
        assertEquals(UpdateLog.Outcome.CONFLICT, log.apply(ev("U3", "ANM-1", 2, 1, "140/90"), Role.ANM, "ASHA-1"))
        assertTrue(log.needsReview("HH-1")); assertEquals(3, log.versions("HH-1").size)
        assertThrows(SecurityException::class.java) { log.resolve("HH-1", "U2", "ASHA-1", Role.ASHA) }
        log.resolve("HH-1", "U3", "ANM-1", Role.ANM); assertFalse(log.needsReview("HH-1")); assertEquals(3, log.versions("HH-1").size)
        assertThrows(SecurityException::class.java) { log.apply(ev("U4", "ASHA-2", 3, 2, "x"), Role.ASHA, "ASHA-1") }
    }

    @Test fun referralStatusRulesKeepDeliveryApartFromReview() {
        assertEquals(ReferralStatus.DELIVERED, ReferralFlow.next(ReferralStatus.TRANSFERRING, ReferralStatus.DELIVERED, Role.ASHA))
        assertThrows(IllegalTransition::class.java) { ReferralFlow.next(ReferralStatus.DELIVERED, ReferralStatus.REVIEWED, Role.ANM) }
        assertThrows(IllegalTransition::class.java) { ReferralFlow.next(ReferralStatus.DELIVERED, ReferralStatus.ACKNOWLEDGED, Role.ASHA) }
        assertEquals(ReferralStatus.REVIEWED, ReferralFlow.next(ReferralStatus.ACKNOWLEDGED, ReferralStatus.REVIEWED, Role.ANM))
    }

    @Test fun protocolPackagesNeedTrustedSignatureHashesAndNewerVersion() {
        val pub = Crypto.newKeyPair(); val hex = Crypto.hex(pub.public.encoded)
        fun pkg(ver: Int, body: String = "text", approval: String = "APPROVED", signer: java.security.KeyPair = pub, tamper: Boolean = false): ProtocolPackage {
            val m = Manifest("H5", ver, "synthetic", "idx-$ver", approval, mapOf("a.md" to Crypto.hex(Crypto.sha256(body.toByteArray()))))
            return ProtocolPackage(m, Crypto.sign(signer.private, m.bytes()), signer.public.encoded, mapOf("a.md" to (if (tamper) "other" else body).toByteArray()))
        }
        val inst = ProtocolInstaller(setOf(hex))
        assertNull(inst.install(pkg(1))); assertEquals(1, inst.installed["H5"])
        assertNotNull(inst.validate(pkg(1)))                           // not newer
        assertNotNull(inst.validate(pkg(2, tamper = true)))            // hash mismatch
        assertNotNull(inst.validate(pkg(2, approval = "DRAFT")))
        assertNotNull(inst.validate(pkg(2, signer = Crypto.newKeyPair())))   // untrusted publisher
        val unsigned = pkg(2).let { ProtocolPackage(it.manifest, ByteArray(0), it.publisherKey, it.files) }
        assertEquals("unsigned package", inst.validate(unsigned))
        assertNull(inst.install(pkg(2))); assertEquals(2, inst.installed["H5"])
    }
}
