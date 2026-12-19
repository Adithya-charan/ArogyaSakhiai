package com.hc05.companion.core.h5

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** One row of the daily visit list. `status` is overdue | due_today | due_this_week; priority is 1..3 (VIS-6.1). */
data class VisitItem(val memberId: String, val dueItem: String, val status: String, val dueDate: LocalDate, var priority: Int = 2)

/** A household-register row, keyed by the register's column names (member_id, dob, pregnant, lmp_date, ...). */
typealias RegisterRow = Map<String, String>

/**
 * Daily visit list following VIS (09_VIS) rule by rule. The reference date is passed in, never read from the clock.
 */
class VisitPlanner(private val today: LocalDate) {
    private class Vaccine(val dueAge: Int, val notAfter: Int?, val prev: String?, val gap: Int)

    private fun classify(due: LocalDate, lastOk: LocalDate = due.plusDays(GRACE)): String? {
        if (due.isAfter(today)) return if (ChronoUnit.DAYS.between(today, due) <= HORIZON) "due_this_week" else null
        return if (!today.isAfter(lastOk)) "due_today" else "overdue"
    }

    fun plan(rows: List<RegisterRow>): List<VisitItem> = rows.flatMap { planMember(it) }
        .sortedWith(compareBy({ it.priority }, { it.memberId }, { it.dueItem }))

    fun planMember(r: RegisterRow): List<VisitItem> {
        val mid = r["member_id"].orEmpty()
        val dob = parseDate(r["dob"])
        val age = dob?.let { ChronoUnit.DAYS.between(it, today).toInt() }
        val items = ArrayList<VisitItem>()
        var highRisk = false
        fun add(name: String, status: String?, due: LocalDate) { if (status != null) items.add(VisitItem(mid, name, status, due)) }

        if (r["pregnant"].orEmpty().trim().equals("Y", true)) {
            val hb = r["last_hb_gdl"]?.toDoubleOrNull()
            val bp = parseBp(r["last_anc_bp"])
            if ((hb != null && hb < HB_LOW) || (bp != null && (bp.first >= SYS_HIGH || bp.second >= DIA_HIGH))) {
                highRisk = true
                items.add(VisitItem(mid, "HRP-followup", "due_today", today))
            }
            val lmp = parseDate(r["lmp_date"])
            val anc = parseDates(r["anc_visit_dates"])
            if (lmp != null) {
                val n = anc.size + 1
                ANC_WINDOWS[n]?.let { (opens, closes) ->
                    val d = ChronoUnit.DAYS.between(lmp, today).toInt()
                    val due = lmp.plusDays(opens.toLong())
                    when {
                        d < opens -> add("ANC-$n", if (opens - d <= HORIZON) "due_this_week" else null, due)
                        d <= closes -> add("ANC-$n", "due_today", due)
                        else -> add("ANC-$n", "overdue", due)
                    }
                }
            }
            if (anc.isNotEmpty()) {
                val td = parseTd(r["td_doses"])
                val first = anc.first()
                if (r["td_booster_eligible"].orEmpty().trim().equals("Y", true)) {
                    if ("Td-BST" !in td) add("Td-BST", classify(first), first)
                } else if ("Td-1" !in td) {
                    add("Td-1", classify(first), first)
                } else if ("Td-2" !in td && td["Td-1"] != null) {
                    val due2 = td["Td-1"]!!.plusDays(TD2_GAP)
                    add("Td-2", classify(due2), due2)
                }
            }
        }

        if (dob != null && age != null && age >= 0) {
            if (age <= VACCINE_AGE_TO) items += vaccines(mid, dob, age, parseVaccines(r["child_vaccines"]))
            if (age <= HBNC_AGE_TO) { highRisk = true; items += hbnc(mid, dob, r) }
            if (age in MUAC_CONSIDER_FROM..MUAC_TO) {
                val last = parseDate(r["last_muac_date"])
                val due = last?.plusDays(FOLLOWUP) ?: dob.plusDays(MUAC_FROM.toLong())
                add("MUAC-check", classify(due), due)
            }
            if (age in MUAC_FROM..MUAC_TO) {
                val muac = r["last_muac_cm"]?.toDoubleOrNull()
                if ((muac != null && muac < MUAC_LOW) || r["bilateral_pitting_oedema"].orEmpty().trim().equals("Y", true)) highRisk = true
            }
        }

        val cond = r["ncd_condition"].orEmpty().uppercase()
        if (cond.isNotEmpty()) {
            val bp = parseBp(r["last_bp_reading"])
            if (bp != null && (bp.first >= SYS_HIGH || bp.second >= DIA_HIGH)) highRisk = true
            if ("HTN" in cond) ncd(mid, "BP-followup", parseDate(r["last_bp_check_date"]))?.let { items.add(it) }
            if ("DM" in cond) ncd(mid, "Sugar-followup", parseDate(r["last_sugar_check_date"]))?.let { items.add(it) }
        }
        for (it in items) it.priority = if (it.status == "due_this_week") 3 else if (highRisk) 1 else 2
        return items
    }

    private fun ncd(mid: String, name: String, last: LocalDate?): VisitItem? {
        if (last == null) return VisitItem(mid, name, "overdue", today.minusDays(GRACE + 1))
        val due = last.plusDays(FOLLOWUP)
        return classify(due)?.let { VisitItem(mid, name, it, due) }
    }

    private fun vaccines(mid: String, dob: LocalDate, age: Int, given: Map<String, LocalDate?>): List<VisitItem> {
        val out = ArrayList<VisitItem>()
        for ((name, v) in VACCINES) {
            if (name in given) continue
            val limit = v.notAfter ?: VACCINE_AGE_TO
            if (age > limit) continue
            var due = dob.plusDays(v.dueAge.toLong())
            if (v.prev != null) {
                if (v.prev !in given) continue
                given[v.prev]?.let { p -> val g = p.plusDays(v.gap.toLong()); if (g.isAfter(due)) due = g }
            }
            if (ChronoUnit.DAYS.between(dob, due) > limit) continue
            val lastOk = if (v.notAfter != null) minOf(due.plusDays(GRACE), dob.plusDays(limit.toLong()).minusDays(1)) else due.plusDays(GRACE)
            classify(due, lastOk)?.let { out.add(VisitItem(mid, name, it, due)) }
        }
        return out
    }

    private fun hbnc(mid: String, dob: LocalDate, r: RegisterRow): List<VisitItem> {
        val home = r["place_of_delivery"].orEmpty().trim().equals("home", true)
        val days = if (home) listOf(1, 3, 7, 14, 21, 28, 42) else listOf(3, 7, 14, 21, 28, 42)
        val done = Regex("\\d+").findAll(r["hbnc_visits_done"].orEmpty()).map { it.value.toInt() }.toSet()
        val sched = days.map { it to dob.plusDays((it - 1).toLong()) }
        val past = sched.filter { !it.second.isAfter(today) }
        if (past.isNotEmpty()) {
            val (d, dt) = past.last()
            if (d !in done) return listOf(VisitItem(mid, "HBNC-D$d", if (dt == today) "due_today" else "overdue", dt))
        }
        for ((d, dt) in sched) {
            if (dt.isAfter(today)) {
                if (ChronoUnit.DAYS.between(today, dt) <= HORIZON && d !in done) return listOf(VisitItem(mid, "HBNC-D$d", "due_this_week", dt))
                break
            }
        }
        return emptyList()
    }

    companion object {
        const val HORIZON = 6L; const val GRACE = 28L; const val FOLLOWUP = 30L; const val TD2_GAP = 28L
        const val VACCINE_AGE_TO = 2554; const val HBNC_AGE_TO = 42
        const val MUAC_FROM = 184; const val MUAC_TO = 1824; const val MUAC_CONSIDER_FROM = 178
        const val HB_LOW = 7.0; const val SYS_HIGH = 140; const val DIA_HIGH = 90; const val MUAC_LOW = 11.5
        private val ANC_WINDOWS = mapOf(1 to (0 to 84), 2 to (98 to 182), 3 to (196 to 238), 4 to (252 to 280))
        /** Days from the opening to the closing of the window of an `ANC-n` item. */
        internal fun ancWindowLength(code: String): Int? = ANC_WINDOWS[code.removePrefix("ANC-").toIntOrNull()]?.let { it.second - it.first }
        private val VACCINES: Map<String, Vaccine> = linkedMapOf(
            "BCG" to Vaccine(0, 365, null, 0), "HepB-0" to Vaccine(0, 0, null, 0), "OPV-0" to Vaccine(0, 15, null, 0),
            "OPV-1" to Vaccine(42, 1825, null, 0), "OPV-2" to Vaccine(70, 1825, "OPV-1", 28), "OPV-3" to Vaccine(98, 1825, "OPV-2", 28),
            "Penta-1" to Vaccine(42, 365, null, 0), "Penta-2" to Vaccine(70, 365, "Penta-1", 28), "Penta-3" to Vaccine(98, 365, "Penta-2", 28),
            "RVV-1" to Vaccine(42, 365, null, 0), "RVV-2" to Vaccine(70, 365, "RVV-1", 28), "RVV-3" to Vaccine(98, 365, "RVV-2", 28),
            "fIPV-1" to Vaccine(42, 365, null, 0), "fIPV-2" to Vaccine(98, 365, "fIPV-1", 56), "fIPV-3" to Vaccine(276, 729, "fIPV-2", 56),
            "PCV-1" to Vaccine(42, 365, null, 0), "PCV-2" to Vaccine(98, 729, "PCV-1", 60), "PCV-B" to Vaccine(276, 729, "PCV-2", 60),
            "MR-1" to Vaccine(276, 1825, null, 0), "MR-2" to Vaccine(490, 1825, "MR-1", 28),
            "OPV-B" to Vaccine(490, 1825, "OPV-3", 180), "DPT-B1" to Vaccine(490, 2554, "Penta-3", 180), "DPT-B2" to Vaccine(1827, null, "DPT-B1", 0),
        )
        private val CANON = VACCINES.keys.associateBy { it.lowercase().filter { c -> c.isLetterOrDigit() } } + ("hepb0" to "HepB-0")

        fun parseDate(s: String?): LocalDate? {
            val t = s?.trim().orEmpty()
            if (t.isEmpty()) return null
            for (p in listOf("yyyy-MM-dd", "dd-MM-yyyy", "dd/MM/yyyy", "yyyy/MM/dd")) {
                try { return LocalDate.parse(t, java.time.format.DateTimeFormatter.ofPattern(p)) } catch (_: Exception) {}
            }
            return null
        }

        fun parseBp(s: String?): Pair<Int, Int>? {
            val m = Regex("\\s*(\\d{2,3})\\s*/\\s*(\\d{2,3})\\s*").matchEntire(s.orEmpty()) ?: return null
            val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt()
            return if (a == 0 || b == 0) null else a to b
        }

        /** 'penta1:2025-01-01;OPVB:...' -> {'Penta-1': date}. Duplicates count once, with the earliest date. */
        fun parseVaccines(s: String?): Map<String, LocalDate?> {
            val out = LinkedHashMap<String, LocalDate?>()
            for (part in s.orEmpty().split(";")) {
                if (part.isBlank()) continue
                val code = part.substringBefore(":"); val d = if (":" in part) part.substringAfter(":") else ""
                val name = CANON[code.lowercase().filter { it.isLetterOrDigit() }] ?: continue
                val dt = parseDate(d)
                if (name !in out || (dt != null && (out[name] == null || dt.isBefore(out[name])))) out[name] = dt
            }
            return out
        }

        fun parseTd(s: String?): Map<String, LocalDate?> {
            val out = LinkedHashMap<String, LocalDate?>()
            for (part in s.orEmpty().split(";")) {
                val code = part.substringBefore(":"); val d = if (":" in part) part.substringAfter(":") else ""
                val key = code.lowercase().filter { it.isLetterOrDigit() }
                val name = mapOf("td1" to "Td-1", "td2" to "Td-2", "tdbst" to "Td-BST", "tdbooster" to "Td-BST")[key] ?: continue
                out[name] = parseDate(d)
            }
            return out
        }

        fun parseDates(s: String?): List<LocalDate> = s.orEmpty().split(";").mapNotNull { parseDate(it) }.sorted()

        /** Minimal CSV reader for the register (quoted fields, commas and newlines inside quotes). */
        fun readCsv(text: String): List<RegisterRow> {
            val rows = ArrayList<List<String>>()
            var row = ArrayList<String>(); val sb = StringBuilder(); var q = false; var i = 0
            val s = text.removePrefix("\uFEFF")
            while (i < s.length) {
                val c = s[i]
                if (q) { if (c == '"') { if (i + 1 < s.length && s[i + 1] == '"') { sb.append('"'); i++ } else q = false } else sb.append(c) }
                else when (c) {
                    '"' -> q = true
                    ',' -> { row.add(sb.toString()); sb.setLength(0) }
                    '\n' -> { row.add(sb.toString().trimEnd('\r')); sb.setLength(0); rows.add(row); row = ArrayList() }
                    else -> sb.append(c)
                }
                i++
            }
            if (sb.isNotEmpty() || row.isNotEmpty()) { row.add(sb.toString().trimEnd('\r')); rows.add(row) }
            val header = rows.firstOrNull() ?: return emptyList()
            return rows.drop(1).filter { it.any { v -> v.isNotEmpty() } }.map { header.zip(it + List(maxOf(0, header.size - it.size)) { "" }).toMap() }
        }
    }
}
