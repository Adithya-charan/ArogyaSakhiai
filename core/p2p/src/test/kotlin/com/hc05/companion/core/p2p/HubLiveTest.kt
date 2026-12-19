package com.hc05.companion.core.p2p

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Runs against a real hub (HTTPS, pinned certificate, PostgreSQL). Skipped unless HUB_URL is set. Synthetic data only. */
class HubLiveTest {
    private val url = System.getenv("HUB_URL"); private val pin = System.getenv("HUB_PIN")

    @Test fun ashaPackageIsImportedByTheHubAndTheSignedAckVerifies() {
        assumeTrue(url != null)
        val client = HubClient(url, pin)
        val hubKey = client.hubPublicKeyHex()
        val tag = Crypto.hex(Crypto.random(3))
        val asha = DeviceIdentity("dev-asha-$tag", "ASHA-01", Role.ASHA, Crypto.newKeyPair())
        val anm = DeviceIdentity("dev-anm-$tag", "ANM-01", Role.ANM, Crypto.newKeyPair())
        client.enrol(asha, System.getenv("ENROL_ASHA")); client.enrol(anm, System.getenv("ENROL_ANM"))
        val ashaToken = client.login(asha); val anmToken = client.login(anm)

        val h = linkedMapOf<String, Any?>("head_name" to "Synthetic Head $tag", "hamlet_or_ward" to "Ward 4", "landmark" to "", "risk_level" to "LOW",
            "has_pregnant_member" to true, "has_infant_member" to false, "total_members" to 3, "last_visited_at" to null, "notes" to "", "is_synthetic" to true)
        val v = linkedMapOf<String, Any?>("household_local_id" to "SYN-L-$tag", "member_name" to "Synthetic Member", "visit_type" to "ANC", "priority" to "HIGH",
            "visit_status" to "COMPLETED", "scheduled_date_label" to "Today", "reason_summary" to "routine", "clinical_notes" to "synthetic", "recorded_bp" to "118/76",
            "recorded_temp_c" to "36.7", "completed_at" to "2026-12-18T09:30:00Z")
        val ops = listOf(ShiftOp(ShiftPackage.opId("HOUSEHOLD", "SYN-L-$tag", h), "HOUSEHOLD", "SYN-L-$tag", null, h),
            ShiftOp(ShiftPackage.opId("VISIT", "SYN-LV-$tag", v), "VISIT", "SYN-LV-$tag", null, v))
        val pkg = ShiftPackage.build(hubKey, asha.keys.private, asha.deviceId, "MANDAL-DEMO", "ASHA-01", "SHIFT-L-$tag", "2026-12-18", ops, "2026-12-18T10:00:00Z")

        val first = client.importShift(anmToken, pkg.bytes)
        @Suppress("UNCHECKED_CAST") val ack = ShiftPackage.verifyAck(first["acknowledgement"] as Map<String, Any?>, hubKey)
        assertNotNull(ack); assertEquals("ACCEPTED", ack!!.status); assertEquals(2, ack.applied); assertEquals(pkg.checksum, ack.checksum)
        assertFalse(first["duplicate_package"] as Boolean)

        val second = client.importShift(anmToken, pkg.bytes)
        assertTrue(second["duplicate_package"] as Boolean)
        val mine = client.submissions(ashaToken).filter { it["package_id"] == pkg.packageId }
        assertEquals(1, mine.size)
        // a tampered file is refused by the hub
        val bad = pkg.bytes.copyOf().also { it[it.size / 2] = (it[it.size / 2].toInt() xor 1).toByte() }
        val err = runCatching { client.importShift(anmToken, bad) }.exceptionOrNull()
        assertTrue(err is HubException)
    }
}
