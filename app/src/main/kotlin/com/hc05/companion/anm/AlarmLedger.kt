package com.hc05.companion.anm

enum class AlertCategory { EMERGENCY, ROUTINE, CONFIDENTIAL }
enum class AlertState { AWAITING, ACKNOWLEDGED }
enum class Recorded { NEW_ALARM, NEW_QUIET, DUPLICATE }

/** One received referral as the ANM sees it. [alarmed] is false for routine, confidential and off-duty items. */
data class AlertEvent(
    val emergencyId: String, val referralId: String, val memberRef: String, val section: String, val reason: String, val sender: String,
    val category: AlertCategory, val receivedAt: Long, val state: AlertState, val acknowledgedAt: Long?, val escalatedAt: Long?, val alarmed: Boolean
)

fun interface KeyValue { fun read(): String }
interface MutableKeyValue : KeyValue { fun write(value: String) }

/**
 * The persistent record of what arrived and what the ANM has explicitly acknowledged. Only [acknowledge] changes AWAITING to
 * ACKNOWLEDGED: receiving, opening, duplicates and re-scans never do. One referral id is one event, so repeated packets
 * cannot create a second alarm.
 */
class AlarmLedger(private val store: MutableKeyValue) {
    fun events(): List<AlertEvent> = store.read().lineSequence().filter { it.isNotBlank() }.mapNotNull(::decode).toList()

    fun record(referralId: String, memberRef: String, section: String?, reason: String, sender: String, urgent: Boolean, receivedAt: Long, onDuty: Boolean): Recorded {
        val all = events()
        if (all.any { it.referralId == referralId }) return Recorded.DUPLICATE
        val category = when { section?.startsWith(CONFIDENTIAL_PREFIX) == true -> AlertCategory.CONFIDENTIAL; urgent -> AlertCategory.EMERGENCY; else -> AlertCategory.ROUTINE }
        // HIV-related follow-up (confidential) is never an emergency by itself: it never sounds the alarm.
        val alarmed = category == AlertCategory.EMERGENCY && onDuty
        val event = AlertEvent(emergencyIdFor(referralId), referralId, memberRef, section.orEmpty(), reason, sender, category, receivedAt, AlertState.AWAITING, null, null, alarmed)
        store.write((all + event).joinToString("\n") { encode(it) })
        return if (alarmed) Recorded.NEW_ALARM else Recorded.NEW_QUIET
    }

    /** True only when this call moved the event from AWAITING to ACKNOWLEDGED. */
    fun acknowledge(emergencyId: String, now: Long): Boolean = update(emergencyId) { if (it.state == AlertState.AWAITING) it.copy(state = AlertState.ACKNOWLEDGED, acknowledgedAt = now) else it }
        .let { (changed, _) -> changed }

    /** The ANM's explicit action happened elsewhere (for example on the older referral screen): keep this record in step. */
    fun syncAcknowledged(referralId: String, at: Long) {
        events().firstOrNull { it.referralId == referralId && it.state == AlertState.AWAITING }?.let { acknowledge(it.emergencyId, at) }
    }

    fun alarming(): List<AlertEvent> = events().filter { it.alarmed && it.state == AlertState.AWAITING && it.category == AlertCategory.EMERGENCY }

    fun dueForEscalation(now: Long, afterMillis: Long): List<AlertEvent> =
        events().filter { it.category == AlertCategory.EMERGENCY && it.state == AlertState.AWAITING && it.escalatedAt == null && now - it.receivedAt >= afterMillis }

    fun markEscalated(emergencyId: String, now: Long) { update(emergencyId) { if (it.escalatedAt == null) it.copy(escalatedAt = now) else it } }

    private fun update(id: String, f: (AlertEvent) -> AlertEvent): Pair<Boolean, Unit> {
        var changed = false
        val next = events().map { e -> if (e.emergencyId == id) f(e).also { if (it != e) changed = true } else e }
        if (changed) store.write(next.joinToString("\n") { encode(it) })
        return changed to Unit
    }

    companion object {
        const val CONFIDENTIAL_PREFIX = "CNF-"
        fun emergencyIdFor(referralId: String) = "EMG-" + referralId.removePrefix("REF-").take(10).uppercase()
        private fun esc(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")
        private fun unesc(s: String): String { val b = StringBuilder(); var i = 0
            while (i < s.length) { val c = s[i]; if (c == '\\' && i + 1 < s.length) { b.append(when (s[i + 1]) { 't' -> '\t'; 'n' -> '\n'; else -> s[i + 1] }); i += 2 } else { b.append(c); i++ } }
            return b.toString() }
        fun encode(e: AlertEvent) = listOf(e.emergencyId, e.referralId, e.memberRef, e.section, e.reason, e.sender, e.category.name, e.receivedAt, e.state.name, e.acknowledgedAt ?: "", e.escalatedAt ?: "", e.alarmed)
            .joinToString("\t") { esc(it.toString()) }
        fun decode(line: String): AlertEvent? {
            val f = line.split('\t').map(::unesc); if (f.size != 12) return null
            return runCatching { AlertEvent(f[0], f[1], f[2], f[3], f[4], f[5], AlertCategory.valueOf(f[6]), f[7].toLong(), AlertState.valueOf(f[8]), f[9].toLongOrNull(), f[10].toLongOrNull(), f[11].toBoolean()) }.getOrNull()
        }
    }
}
