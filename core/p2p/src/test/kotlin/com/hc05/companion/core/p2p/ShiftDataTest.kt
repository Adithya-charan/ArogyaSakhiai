package com.hc05.companion.core.p2p

import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ShiftDataTest {
    private fun op(type: String, id: String, vararg kv: Pair<String, Any?>) = ShiftOp("op-$id", type, id, null, linkedMapOf(*kv))
    private fun gz(text: String) = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(text.toByteArray()) } }.toByteArray()
    private fun rejects(bytes: ByteArray) { try { ShiftData.parse(bytes); fail("should have been rejected") } catch (e: RejectedMessage) { /* expected */ } }

    @Test fun roundTripKeepsEveryRecordAndField() {
        val ops = listOf(op("HOUSEHOLD", "SYN-H1", "head_name" to "Test Head", "hamlet_or_ward" to "Ward 4", "has_infant_member" to true, "total_members" to 4),
            op("HOUSEHOLD_MEMBER", "SYN-M1", "full_name" to "Test Member", "relationship_to_head" to "wife", "age_years" to 27),
            op("VISIT", "SYN-V1", "member_name" to "Test Member", "visit_type" to "ANC", "visit_status" to "COMPLETED", "completed_at" to null),
            op("REFERRAL", "REF-1", "member_ref" to "SYN-1", "reason" to "bleeding", "urgent" to true))
        val p = ShiftData.parse(ShiftData.encode("SHIFT-20261219-AB12CD", "2026-12-19", ops))
        assertEquals("SHIFT-20261219-AB12CD", p.shiftId); assertEquals(4, p.records.size)
        assertEquals("Test Head · Ward 4", ShiftData.titleOf(p.records[0])); assertEquals("Test Member (wife)", ShiftData.titleOf(p.records[1]))
        assertEquals(true, p.records[0].data["has_infant_member"]); assertEquals(27L, p.records[1].data["age_years"]); assertEquals(null, p.records[2].data["completed_at"])
        assertEquals("SYN-1 · bleeding", ShiftData.titleOf(p.records[3]))
    }

    @Test fun largeShiftIsCompressedAndSurvives() {
        val ops = (1..1500).map { op("HOUSEHOLD_MEMBER", "SYN-M$it", "full_name" to "Synthetic Person $it", "notes" to "x".repeat(200)) }
        val bytes = ShiftData.encode("SHIFT-1", "2026-12-19", ops)
        assertTrue("expected compression, got ${bytes.size}", bytes.size < 300_000)
        assertEquals(1500, ShiftData.parse(bytes).records.size)
    }

    @Test fun rejectsGarbageTruncationAndWrongShapes() {
        rejects(ByteArray(0)); rejects("not gzip".toByteArray()); rejects(ShiftData.encode("SHIFT-1", "2026-12-19", listOf(op("VISIT", "V-1"))).copyOf(20))
        rejects(gz("[1,2,3]")); rejects(gz("{\"shift_id\":\"SHIFT-1\",\"shift_date\":\"2026-12-19\",\"records\":[]}"))
        rejects(gz("{\"shift_id\":\"bad id!\",\"shift_date\":\"2026-12-19\",\"records\":[{\"type\":\"VISIT\",\"id\":\"V-1\",\"data\":{}}]}"))
        rejects(gz("{\"shift_id\":\"SHIFT-1\",\"shift_date\":\"yesterday\",\"records\":[{\"type\":\"VISIT\",\"id\":\"V-1\",\"data\":{}}]}"))
    }

    @Test fun rejectsUnknownTypesBadIdsAndDuplicates() {
        fun doc(rec: String) = gz("{\"shift_id\":\"SHIFT-1\",\"shift_date\":\"2026-12-19\",\"records\":[$rec]}")
        rejects(doc("{\"type\":\"PASSWORD\",\"id\":\"V-1\",\"data\":{}}"))
        rejects(doc("{\"type\":\"VISIT\",\"id\":\"../x\",\"data\":{}}"))
        rejects(doc("{\"type\":\"VISIT\",\"id\":\"V-1\",\"data\":{}},{\"type\":\"VISIT\",\"id\":\"V-1\",\"data\":{}}"))
        rejects(doc("{\"type\":\"VISIT\",\"id\":\"V-1\",\"data\":\"text\"}"))
    }

    @Test fun rejectsADecompressionBomb() {
        val big = gz("{\"shift_id\":\"SHIFT-1\",\"shift_date\":\"2026-12-19\",\"records\":[],\"pad\":\"" + "a".repeat(ShiftData.MAX_RAW_BYTES + 10) + "\"}")
        rejects(big)
    }
}
