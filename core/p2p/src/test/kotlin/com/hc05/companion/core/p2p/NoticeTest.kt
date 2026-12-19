package com.hc05.companion.core.p2p

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class NoticeTest {
    private val now = 1_800_000_000_000L
    private val asha = DeviceIdentity("D-A", "ASHA-1", Role.ASHA, Crypto.newKeyPair())
    private val anm = DeviceIdentity("D-B", "ANM-1", Role.ANM, Crypto.newKeyPair())
    private fun trusted(d: DeviceIdentity) = TrustedDevice(d.deviceId, d.workerId, d.role, d.publicBytes, true)
    private fun rejects(f: () -> Unit) { try { f(); fail("expected RejectedMessage") } catch (_: RejectedMessage) {} }

    @Test fun aNoticeSurvivesTheRoundTrip() {
        val p = NoticePayload("NTC-1", "Camp tomorrow", "Bring the register.\nStart at 9.", true, now, "ANM-1")
        assertEquals(p, NoticePayload.parse(p.toBytes()))
    }

    @Test fun aNoticeTravelsSealedFromTheAnmAndOnlyTheAshaCanOpenIt() {
        val p = NoticePayload("NTC-2", "Reminder", "Check BP at the next visit.", false, now, "ANM-1")
        val env = Seal.build(E2e.session(anm.keys, trusted(asha)), anm, "D-A", MessageType.NOTICE, p.toBytes(), "MSG-NTC-2", 1, now)
        assertEquals(p, NoticePayload.parse(Seal.open(E2e.session(asha.keys, trusted(anm)), Envelope.decode(env.encode()))))
        val stranger = DeviceIdentity("D-C", "ASHA-9", Role.ASHA, Crypto.newKeyPair())
        rejects { Seal.open(E2e.session(stranger.keys, trusted(anm)), env) }
    }

    @Test fun badNoticesAreRejected() {
        fun p(title: String = "T", body: String = "B", imp: String = "false") = Payload.encode(mapOf("noticeId" to "NTC-3", "title" to title, "body" to body, "important" to imp, "at" to now.toString(), "by" to "ANM-1"))
        NoticePayload.parse(p())
        rejects { NoticePayload.parse(p(title = "")) }
        rejects { NoticePayload.parse(p(body = " ")) }
        rejects { NoticePayload.parse(p(title = "x".repeat(NoticePayload.MAX_TITLE + 1))) }
        rejects { NoticePayload.parse(p(body = "x".repeat(NoticePayload.MAX_BODY + 1))) }
        rejects { NoticePayload.parse(p(body = "a\u0007b")) }
        rejects { NoticePayload.parse(p(imp = "maybe")) }
        rejects { NoticePayload.parse(Payload.encode(mapOf("title" to "T", "body" to "B"))) }
    }

    @Test fun onlyAnAnmMaySendNotices() {
        val policy = RolePolicy()
        assertTrue(policy.can(Role.ANM, Permission.SEND_NOTICE))
        assertFalse(policy.can(Role.ASHA, Permission.SEND_NOTICE))
    }
}
