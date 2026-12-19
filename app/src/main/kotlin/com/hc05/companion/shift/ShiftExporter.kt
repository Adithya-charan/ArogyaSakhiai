package com.hc05.companion.shift

import android.content.Context
import com.hc05.companion.core.database.HcDatabase
import com.hc05.companion.core.database.entity.*
import com.hc05.companion.core.p2p.Crypto
import com.hc05.companion.core.p2p.DeviceIdentity
import com.hc05.companion.core.p2p.ShiftOp
import com.hc05.companion.core.p2p.ShiftPackage
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Pairing with the ANM's hub, entered once: where it is, which mandal/worker, and the keys that prove it is the right hub. */
data class HubPairing(val url: String, val certSha256: String, val hubKeyHex: String, val orgCode: String, val workerCode: String)

class HubPairingStore(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("hub_pairing", Context.MODE_PRIVATE)
    fun load(): HubPairing? = p.getString("url", null)?.let { HubPairing(it, p.getString("cert", "")!!, p.getString("key", "")!!, p.getString("org", "")!!, p.getString("worker", "")!!) }
    fun save(h: HubPairing) { p.edit().putString("url", h.url).putString("cert", h.certSha256).putString("key", h.hubKeyHex).putString("org", h.orgCode).putString("worker", h.workerCode).apply() }
    fun clear() { p.edit().clear().apply() }
}

/** What an end-of-shift export would contain right now, before anything is written. */
class ShiftSummary(val households: Int, val members: Int, val visits: Int, val appointments: Int, val referrals: Int, val skipped: Int, val total: Int)

class PreparedShift(val ops: List<ShiftOp>, val states: List<ShiftRecordStateEntity>, val summary: ShiftSummary)

object ShiftStatus {
    const val PACKAGE_CREATED = "PACKAGE_CREATED"; const val EXPORTED = "EXPORTED"; const val WAITING_FOR_ANM = "WAITING_FOR_ANM_IMPORT"
    const val ACKNOWLEDGED = "ACKNOWLEDGED"; const val PARTIAL = "PARTIALLY_IMPORTED"; const val REJECTED = "REJECTED"
    fun label(s: String) = when (s) {
        PACKAGE_CREATED -> "Package created"; EXPORTED -> "Exported"; WAITING_FOR_ANM -> "Waiting for ANM import"
        ACKNOWLEDGED -> "Imported, acknowledgement received"; PARTIAL -> "Partially imported"; REJECTED -> "Rejected by hub"; else -> s
    }
}

/**
 * Builds shift packages from the real Room tables. Only records whose content changed since they were last exported are included
 * (so a re-export never re-sends settled data). Local records are never deleted or altered here.
 */
class ShiftExporter(private val context: Context, private val db: HcDatabase = HcDatabase.getInstance(context)) {
    private val dao = db.shiftDao()
    private val idOk = Regex("^[A-Za-z0-9_.:-]{3,64}$")
    private val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    private fun isoOf(ms: Long) = iso.format(Date(ms))
    private fun clip(s: String?, n: Int) = (s ?: "").take(n)

    /** [includeSettled] = true builds the whole current picture (for a direct phone-to-phone send); false only what changed since the last hub export. */
    fun prepare(workerCode: String, includeSettled: Boolean = false): PreparedShift {
        val done = dao.recordStates().associateBy { it.entityType to it.entityId }
        val ops = ArrayList<ShiftOp>(); val states = ArrayList<ShiftRecordStateEntity>(); var skipped = 0
        val counts = HashMap<String, Int>()
        fun add(type: String, id: String, payload: Map<String, Any?>) {
            if (!idOk.matches(id)) { skipped++; return }
            val opId = ShiftPackage.opId(type, id, payload)
            val hash = opId.removePrefix("op-")
            if (!includeSettled && done[type to id]?.contentHash == hash) return
            ops += ShiftOp(opId, type, id, null, payload); states += ShiftRecordStateEntity(type, id, hash, "", 0L); counts.merge(type, 1, Int::plus)
        }
        val households = dao.households(); val known = households.map { it.id }.toSet()
        for (h in households) add("HOUSEHOLD", h.id, linkedMapOf("head_name" to clip(h.headName, 200).ifBlank { "Unnamed" }, "hamlet_or_ward" to clip(h.hamletOrWard, 200), "landmark" to clip(h.landmark, 200),
            "risk_level" to h.riskLevel.name, "has_pregnant_member" to h.hasPregnantMember, "has_infant_member" to h.hasInfantMember, "total_members" to h.totalMembers.coerceIn(0, 60),
            "last_visited_at" to (if (h.lastVisitedEpochMillis > 0) isoOf(h.lastVisitedEpochMillis) else null), "notes" to clip(h.notes, 2000), "is_synthetic" to h.isSynthetic))
        for (m in dao.members()) if (m.householdId in known) add("HOUSEHOLD_MEMBER", m.id, linkedMapOf("household_local_id" to m.householdId, "full_name" to clip(m.fullName, 200).ifBlank { "Unnamed" },
            "age_years" to m.ageYears.coerceIn(0, 130), "age_months" to m.ageMonths.coerceIn(0, 11), "gender" to m.gender.name, "relationship_to_head" to clip(m.relationshipToHead, 80),
            "clinical_tag" to m.clinicalTag.name, "next_due_label" to clip(m.nextDueLabel, 200), "notes" to clip(m.notes, 2000), "blood_group" to clip(m.bloodGroup, 10),
            "chronic_conditions" to clip(m.chronicConditions, 1000), "allergies" to clip(m.allergies, 1000), "maternal_gestational_info" to clip(m.maternalGestationalInfo, 1000),
            "immunisation_history" to clip(m.immunisationHistory, 1000), "last_vitals_summary" to clip(m.lastVitalsSummary, 1000))) else skipped++
        for (v in dao.visits()) if (v.householdId in known) add("VISIT", v.id, linkedMapOf("household_local_id" to v.householdId, "member_name" to clip(v.memberName, 200), "visit_type" to v.visitType.name,
            "priority" to v.priority.name, "visit_status" to v.status.name, "scheduled_date_label" to clip(v.scheduledDateLabel, 60), "reason_summary" to clip(v.reasonSummary, 400),
            "clinical_notes" to clip(v.clinicalNotes, 4000), "recorded_bp" to clip(v.recordedBp, 20), "recorded_temp_c" to clip(v.recordedTempC, 10),
            "completed_at" to v.completedAtEpochMillis?.let { isoOf(it) })) else skipped++
        for (a in dao.appointments()) if (a.householdId in known) add("APPOINTMENT", a.id, linkedMapOf("household_local_id" to a.householdId, "beneficiary_name" to clip(a.beneficiaryName, 200),
            "category" to a.category.name, "title" to clip(a.title, 200), "due_date_label" to clip(a.dueDateLabel, 60), "location_label" to clip(a.locationLabel, 200),
            "is_completed" to a.isCompleted, "notes" to clip(a.notes, 2000))) else skipped++
        for (r in dao.referrals()) if (r.creatorWorkerId == workerCode && idOk.matches(r.memberRef)) add("REFERRAL", r.referralId, linkedMapOf("member_ref" to r.memberRef, "reason" to clip(r.reason, 400).ifBlank { "referral" },
            "protocol_section" to r.protocolSection?.takeIf { Regex("^[A-Z]{2,5}-\\d+(\\.\\d+)*$").matches(it) }, "urgent" to r.urgent, "recipient_worker_code" to r.recipientWorkerId, "created_at" to isoOf(r.createdAt)))
        val s = ShiftSummary(counts["HOUSEHOLD"] ?: 0, counts["HOUSEHOLD_MEMBER"] ?: 0, counts["VISIT"] ?: 0, counts["APPOINTMENT"] ?: 0, counts["REFERRAL"] ?: 0, skipped, ops.size)
        return PreparedShift(ops, states, s)
    }

    /** Seals the package to the hub key, writes it to private storage (no patient text in the name) and records it as PACKAGE_CREATED. */
    fun create(pairing: HubPairing, identity: DeviceIdentity, prepared: PreparedShift, now: Long = System.currentTimeMillis()): ShiftExportEntity {
        require(prepared.ops.isNotEmpty()) { "Nothing new to export" }
        val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US); val shiftDate = dayFmt.format(Date(now))
        val shiftId = "SHIFT-" + shiftDate.replace("-", "") + "-" + Crypto.hex(Crypto.random(3)).uppercase()
        val pkg = ShiftPackage.build(pairing.hubKeyHex, identity.keys.private, identity.deviceId, pairing.orgCode, pairing.workerCode, shiftId, shiftDate, prepared.ops, isoOf(now))
        val dir = File(context.filesDir, "shifts").also { it.mkdirs() }
        val file = File(dir, "${pkg.packageId}.amshift"); file.writeBytes(pkg.bytes)
        val row = ShiftExportEntity(pkg.packageId, shiftId, shiftDate, now, pkg.opCount, pkg.checksum, ShiftStatus.PACKAGE_CREATED, file.absolutePath, null, 0, 0, 0, 0, null)
        db.runInTransaction { dao.putExport(row); dao.putRecordStates(prepared.states.map { it.copy(packageId = pkg.packageId, exportedAt = now) }) }
        return row
    }

    fun history(): List<ShiftExportEntity> = dao.exports()
    fun markExported(id: String, status: String = ShiftStatus.EXPORTED) = dao.setStatus(id, status)

    /** Stores the ANM's review result from a receipt whose signature was verified; the fields must match this package. */
    fun recordReceipt(row: ShiftExportEntity, signed: Map<String, Any?>): Boolean {
        if (signed["package_id"] != row.packageId || signed["checksum"] != row.checksum) return false
        dao.setReview(row.packageId, signed["review_status"] as? String ?: return false, (signed["note"] as? String).orEmpty().take(500)); return true
    }

    /** Records the hub's acknowledgement, but only after its signature checked out against the paired hub key. */
    fun recordAck(row: ShiftExportEntity, ack: com.hc05.companion.core.p2p.ShiftAck, now: Long = System.currentTimeMillis()): Boolean {
        if (ack.packageId != row.packageId || ack.checksum != row.checksum) return false
        val st = when (ack.status) { "ACCEPTED" -> ShiftStatus.ACKNOWLEDGED; "PARTIAL" -> ShiftStatus.PARTIAL; else -> ShiftStatus.REJECTED }
        dao.setAck(row.packageId, st, ack.status, ack.applied, ack.duplicate, ack.conflict, ack.rejected, now)
        return true
    }
}
