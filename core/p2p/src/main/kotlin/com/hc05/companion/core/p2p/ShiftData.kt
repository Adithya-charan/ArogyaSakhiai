package com.hc05.companion.core.p2p

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * End-of-shift records sent straight from an ASHA phone to her paired ANM phone (message type SHIFT_DATA).
 * The payload is gzip(canonical JSON) and travels inside the normal pairwise-encrypted, signed envelope, so only the paired ANM phone can read it.
 * Parsing is strict: size, record count, record types and identifiers are all checked before anything is stored.
 */
object ShiftData {
    const val MAX_RECORDS = 20_000
    const val MAX_RAW_BYTES = 16 * 1024 * 1024
    val TYPES = setOf("HOUSEHOLD", "HOUSEHOLD_MEMBER", "VISIT", "APPOINTMENT", "REFERRAL")
    private val ID = Regex("^[A-Za-z0-9_.:-]{3,64}$")

    class Record(val type: String, val id: String, val data: Map<String, Any?>)
    class Parsed(val shiftId: String, val shiftDate: String, val records: List<Record>)

    fun encode(shiftId: String, shiftDate: String, ops: List<ShiftOp>): ByteArray {
        require(ops.size in 1..MAX_RECORDS) { "bad record count" }
        val doc = linkedMapOf<String, Any?>("shift_id" to shiftId, "shift_date" to shiftDate,
            "records" to ops.map { linkedMapOf<String, Any?>("type" to it.entityType, "id" to it.entityId, "data" to it.payload) })
        val raw = ShiftPackage.canonical(doc).toByteArray(Charsets.UTF_8)
        val bo = ByteArrayOutputStream(); GZIPOutputStream(bo).use { it.write(raw) }
        return bo.toByteArray()
    }

    fun parse(bytes: ByteArray): Parsed = try {
        val raw = GZIPInputStream(ByteArrayInputStream(bytes)).use { zin ->
            val out = ByteArrayOutputStream(); val buf = ByteArray(16 * 1024); var total = 0
            while (true) { val n = zin.read(buf); if (n < 0) break; total += n; if (total > MAX_RAW_BYTES) throw RejectedMessage("shift data too large"); out.write(buf, 0, n) }
            out.toByteArray()
        }
        @Suppress("UNCHECKED_CAST") val doc = Json.parse(String(raw, Charsets.UTF_8)) as? Map<String, Any?> ?: throw RejectedMessage("bad shift data")
        val shiftId = doc["shift_id"] as? String ?: throw RejectedMessage("missing shift id")
        val date = doc["shift_date"] as? String ?: throw RejectedMessage("missing shift date")
        if (!ID.matches(shiftId) || !Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(date)) throw RejectedMessage("bad shift id or date")
        val list = doc["records"] as? List<*> ?: throw RejectedMessage("missing records")
        if (list.isEmpty() || list.size > MAX_RECORDS) throw RejectedMessage("bad record count")
        val seen = HashSet<String>()
        val records = list.map { r ->
            @Suppress("UNCHECKED_CAST") val m = r as? Map<String, Any?> ?: throw RejectedMessage("bad record")
            val type = m["type"] as? String ?: throw RejectedMessage("bad record type"); val id = m["id"] as? String ?: throw RejectedMessage("bad record id")
            @Suppress("UNCHECKED_CAST") val data = m["data"] as? Map<String, Any?> ?: throw RejectedMessage("bad record data")
            if (type !in TYPES || !ID.matches(id)) throw RejectedMessage("bad record type or id")
            if (!seen.add("$type/$id")) throw RejectedMessage("duplicate record")
            Record(type, id, data)
        }
        Parsed(shiftId, date, records)
    } catch (e: RejectedMessage) { throw e } catch (e: Exception) { throw RejectedMessage("malformed shift data") }

    /** A short human title for a record, taken from the fields that identify it. */
    fun titleOf(r: Record): String {
        fun f(k: String) = (r.data[k] as? String).orEmpty()
        return when (r.type) {
            "HOUSEHOLD" -> f("head_name").ifBlank { r.id } + (f("hamlet_or_ward").takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
            "HOUSEHOLD_MEMBER" -> f("full_name").ifBlank { r.id } + (f("relationship_to_head").takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")
            "VISIT" -> listOf(f("member_name"), f("visit_type").replace('_', ' ').lowercase(), f("visit_status").lowercase()).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { r.id }
            "APPOINTMENT" -> listOf(f("beneficiary_name"), f("title")).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { r.id }
            else -> f("member_ref").ifBlank { r.id } + (f("reason").takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
        }.take(160)
    }
}
