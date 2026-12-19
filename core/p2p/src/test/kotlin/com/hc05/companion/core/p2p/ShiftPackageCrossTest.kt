package com.hc05.companion.core.p2p

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class ShiftPackageCrossTest {
    @Test fun canonicalJsonMatchesPythonRules() {
        val m = linkedMapOf<String, Any?>("b" to 1, "a" to listOf("x\"y", "é\n", null, true), "c" to mapOf("z" to 2L, "y" to "\u0001"))
        assertEquals("{\"a\":[\"x\\\"y\",\"é\\n\",null,true],\"b\":1,\"c\":{\"y\":\"\\u0001\",\"z\":2}}", ShiftPackage.canonical(m))
    }

    @Test fun opIdIsStableForTheSameContentAndChangesWithIt() {
        val a = ShiftPackage.opId("HOUSEHOLD", "SYN-H1", mapOf("x" to 1))
        assertEquals(a, ShiftPackage.opId("HOUSEHOLD", "SYN-H1", mapOf("x" to 1)))
        assertTrue(a != ShiftPackage.opId("HOUSEHOLD", "SYN-H1", mapOf("x" to 2)))
        assertTrue(Regex("^[A-Za-z0-9_-]{8,64}$").matches(a))
    }

    /** Needs CROSSFIX_DIR (written by backend/tests/make_kotlin_inputs.py). Writes a package for the Python importer to read. */
    @Test fun buildsAPackageForThePythonImporterAndReadsItsAcknowledgement() {
        val dir = System.getenv("CROSSFIX_DIR")
        assumeTrue(dir != null && File(dir, "inputs.json").exists())
        val inputs = File(dir, "inputs.json").readText()
        fun field(k: String) = Regex("\"$k\":\\s*\"([^\"]*)\"").find(inputs)!!.groupValues[1]
        val keys = Crypto.newKeyPair()
        val household = linkedMapOf<String, Any?>("head_name" to "Synthetic Head Ünï", "hamlet_or_ward" to "Ward 4", "landmark" to "near \"school\"", "risk_level" to "LOW",
            "has_pregnant_member" to true, "has_infant_member" to false, "total_members" to 4, "last_visited_at" to null, "notes" to "synthetic\nline", "is_synthetic" to true)
        val ops = listOf(ShiftOp(ShiftPackage.opId("HOUSEHOLD", "SYN-K1", household), "HOUSEHOLD", "SYN-K1", null, household))
        val pkg = ShiftPackage.build(field("hub_public_hex"), keys.private, field("device_id"), field("org"), field("worker"), "SHIFT-KOTLIN-1", "2026-12-18", ops, "2026-12-18T10:00:00Z")
        File(dir, "package.amshift").writeBytes(pkg.bytes)
        File(dir, "device_public.hex").writeText(Crypto.hex(keys.public.encoded))
        File(dir, "expected.txt").writeText(pkg.packageId + "\n" + pkg.checksum)

        // acknowledgement signed by the Python hub: accepted when valid, refused when any field is changed
        val ackText = field("ack_json")
        assertNotNull(ackText)
        val ack = parseFlat(File(dir, "ack.json").readText())
        assertNotNull(ShiftPackage.verifyAck(ack, field("hub_public_hex")))
        assertNull(ShiftPackage.verifyAck(ack + ("applied" to 99), field("hub_public_hex")))
    }

    private fun parseFlat(json: String): Map<String, Any?> = Regex("\"(\\w+)\":\\s*(\"([^\"]*)\"|-?\\d+)").findAll(json).associate {
        it.groupValues[1] to (if (it.groupValues[3].isNotEmpty() || it.groupValues[2].startsWith("\"")) it.groupValues[3] else it.groupValues[2].toInt())
    }
}
