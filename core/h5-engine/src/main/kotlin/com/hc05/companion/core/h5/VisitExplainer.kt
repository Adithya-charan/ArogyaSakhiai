package com.hc05.companion.core.h5

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** One visit-list item in words: what it is, when it was due, and the VIS section that puts it on the list. */
data class ExplainedItem(val item: VisitItem, val title: String, val whenText: String, val rule: String)

/** Everything listed for one person, so that one doorstep visit can cover all of it. */
data class MemberVisit(val memberId: String, val priority: Int, val items: List<ExplainedItem>, val highRiskReasons: List<String>)

/**
 * Puts a list that [VisitPlanner] has already made into words and groups it by person.
 * Read-only: it never adds, removes or re-ranks an item, and the official list file does not pass through it.
 */
object VisitExplainer {
    fun byMember(rows: List<RegisterRow>, items: List<VisitItem>, today: LocalDate): List<MemberVisit> {
        val register = rows.associateBy { it["member_id"].orEmpty() }
        return items.groupBy { it.memberId }.map { (id, mine) ->
            val row = register[id].orEmpty()
            MemberVisit(
                memberId = id,
                priority = mine.minOf { it.priority },
                items = mine.sortedWith(compareBy({ it.priority }, { it.dueItem })).map { ExplainedItem(it, title(it.dueItem), whenText(it, row, today), rule(it.dueItem)) },
                highRiskReasons = highRiskReasons(row, today)
            )
        }.sortedWith(compareBy({ it.priority }, { it.memberId }))
    }

    fun title(code: String): String {
        val last = code.substringAfterLast('-')
        val dose = if (last == "B") "booster" else "dose $last"
        return when {
            code.startsWith("ANC-") -> "Antenatal check-up $last"
            code.startsWith("HBNC-D") -> "Newborn home visit, day ${code.removePrefix("HBNC-D")}"
            code == "HRP-followup" -> "High-risk pregnancy: confirm the referral was completed and check for danger signs"
            code == "Td-BST" -> "Tetanus-diphtheria (Td) booster"
            code.startsWith("Td-") -> "Tetanus-diphtheria (Td) injection, dose $last"
            code == "MUAC-check" -> "Arm measurement for malnutrition (MUAC)"
            code == "BP-followup" -> "Monthly blood pressure check"
            code == "Sugar-followup" -> "Monthly blood sugar check"
            code == "BCG" -> "BCG vaccine"
            code == "HepB-0" -> "Hepatitis B vaccine, birth dose"
            code == "OPV-0" -> "Polio drops (OPV), birth dose"
            code.startsWith("OPV-") -> "Polio drops (OPV), $dose"
            code.startsWith("Penta-") -> "Pentavalent vaccine, $dose"
            code.startsWith("RVV-") -> "Rotavirus vaccine, $dose"
            code.startsWith("fIPV-") -> "Polio injection (fIPV), $dose"
            code.startsWith("PCV-") -> "Pneumococcal vaccine (PCV), $dose"
            code.startsWith("MR-") -> "Measles-rubella vaccine, $dose"
            code.startsWith("DPT-B") -> "DPT booster ${code.removePrefix("DPT-B")}"
            else -> code
        }
    }

    fun rule(code: String): String = when {
        code.startsWith("ANC-") -> "VIS-2.1"
        code.startsWith("Td-") -> "VIS-2.2"
        code == "HRP-followup" -> "VIS-2.3"
        code.startsWith("HBNC-") -> "VIS-4.1"
        code == "MUAC-check" -> "VIS-5.2"
        code == "BP-followup" || code == "Sugar-followup" -> "VIS-5.3"
        else -> "VIS-3.1"
    }

    fun whenText(item: VisitItem, row: RegisterRow, today: LocalDate): String {
        val code = item.dueItem
        if (code == "HRP-followup") return "On the list every day"
        if (code == "BP-followup" && VisitPlanner.parseDate(row["last_bp_check_date"]) == null) return "No blood pressure check is recorded"
        if (code == "Sugar-followup" && VisitPlanner.parseDate(row["last_sugar_check_date"]) == null) return "No blood sugar check is recorded"
        val due = item.dueDate
        if (code.startsWith("ANC-")) {
            // An ANC item carries the day its window opens; "late" is counted from the day the window closes.
            val closes = VisitPlanner.ancWindowLength(code)?.let { due.plusDays(it.toLong()) }
            if (closes != null) return when (item.status) {
                "overdue" -> "Window closed ${date(closes, today)} (${ago(closes, today)})"
                "due_today" -> "Due now. Window closes ${date(closes, today)}"
                else -> "Window opens ${date(due, today)} (${ahead(due, today)})"
            }
        }
        return when {
            item.status == "due_this_week" -> "Due ${date(due, today)} (${ahead(due, today)})"
            due == today -> "Due today"
            item.status == "due_today" -> "Due since ${date(due, today)} (${ago(due, today)}), still in time"
            else -> "Was due ${date(due, today)} (${ago(due, today)})"
        }
    }

    /** Why VIS-5.1 counts this person as high-risk, in words. Empty when it does not. */
    fun highRiskReasons(row: RegisterRow, today: LocalDate): List<String> {
        val out = ArrayList<String>()
        if (row["pregnant"].orEmpty().trim().equals("Y", true)) {
            val hb = row["last_hb_gdl"]?.toDoubleOrNull()
            if (hb != null && hb < VisitPlanner.HB_LOW) out += "Pregnant, and last haemoglobin was $hb g/dL (below 7)"
            VisitPlanner.parseBp(row["last_anc_bp"])?.takeIf { it.high() }?.let { out += "Pregnant, and last blood pressure was ${it.first}/${it.second} (140/90 or more)" }
        }
        val age = VisitPlanner.parseDate(row["dob"])?.let { ChronoUnit.DAYS.between(it, today).toInt() }
        if (age != null) {
            if (age in 0..VisitPlanner.HBNC_AGE_TO) out += if (age == 1) "Newborn, 1 day old" else "Newborn, $age days old"
            if (age in VisitPlanner.MUAC_FROM..VisitPlanner.MUAC_TO) {
                val muac = row["last_muac_cm"]?.toDoubleOrNull()
                if (muac != null && muac < VisitPlanner.MUAC_LOW) out += "Last arm measurement was $muac cm (below 11.5)"
                if (row["bilateral_pitting_oedema"].orEmpty().trim().equals("Y", true)) out += "Swelling of both feet is recorded (bilateral pitting oedema)"
            }
        }
        if (row["ncd_condition"].orEmpty().isNotEmpty()) {
            VisitPlanner.parseBp(row["last_bp_reading"])?.takeIf { it.high() }?.let { out += "Last blood pressure was ${it.first}/${it.second} (140/90 or more)" }
        }
        return out
    }

    private fun Pair<Int, Int>.high() = first >= VisitPlanner.SYS_HIGH || second >= VisitPlanner.DIA_HIGH

    private fun date(d: LocalDate, today: LocalDate): String =
        DateTimeFormatter.ofPattern(if (d.year == today.year) "d MMM" else "d MMM yyyy", Locale.ENGLISH).format(d)

    private fun ago(d: LocalDate, today: LocalDate): String = when (val n = ChronoUnit.DAYS.between(d, today)) {
        0L -> "today"
        1L -> "yesterday"
        else -> "$n days ago"
    }

    private fun ahead(d: LocalDate, today: LocalDate): String = when (val n = ChronoUnit.DAYS.between(today, d)) {
        1L -> "tomorrow"
        else -> "in $n days"
    }
}
