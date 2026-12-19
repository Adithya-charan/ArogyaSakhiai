package com.hc05.companion.core.h5

/**
 * Structured schedule lookup, twin of h5/h5engine/schedule.py. The catalogue (records parsed from the protocol text) and every
 * pattern come from `h5/schedule_catalogue.json`, written by h5/export_engine_data.py, so both engines read the same data.
 * It answers only when the question names an intervention and asks for a schedule and a record matches; otherwise it returns
 * null and the normal BM25 + n-gram retrieval runs. It runs after the danger and scope checks.
 */
class ScheduleRecord(m: Map<String, Any?>) {
    val scheduleId = m["schedule_id"] as String
    val kind = m["kind"] as String
    val intervention = m["intervention"] as String
    val eventType = m["event_type"] as String
    val visitNumber = (m["visit_number"] as Double?)?.toInt()
    val doseNumber = (m["dose_number"] as Double?)?.toInt()
    val population = m["population"] as String?
    val statement = m["statement"] as String
    val itemCode = m["item_code"] as String?
    val label = m["label"] as String
    val sourceSection = m["source_section"] as String
}

/** Fixed sentence for personal questions; the verifier does not check it against the protocol. */
const val SCHEDULE_PERSONAL_NOTE_MARK = "This is the general schedule."

class ScheduleFound(val text: String, val primary: String, val supplementary: List<String>, val records: List<String>)

class ScheduleLookup(json: String) {
    private class Intent(val intervention: String?, val number: Int?, val kind: String, val next: Boolean, val personal: Boolean,
                         val population: String?, val term: String?)

    private val root = MiniJson(json).parse().asMap()
    private val cfg = root["config"].asMap()
    val records: List<ScheduleRecord> = root["records"].asList().map { ScheduleRecord(it.asMap()) }
    private fun rx(key: String) = Regex(cfg[key] as String)
    private val interventions = cfg["interventions"].asList().map { (it as List<*>)[0] as String to Regex((it)[1] as String) }
    private val fuzzy = cfg["fuzzy"].asList().map { (it as List<*>)[0] as String to (it)[1] as String }
    private val intPatterns = cfg["interventions"].asList().associate { (it as List<*>)[0] as String to (it)[1] as String }
    private val pregnancy = rx("pregnancy"); private val checkup = rx("checkup"); private val child = rx("child")
    private val listRule = rx("listrule"); private val gap = rx("gap"); private val next = rx("next"); private val meaning = rx("meaning")
    private val personal = rx("personal"); private val ask = rx("ask"); private val situation = rx("situation")
    private val terms = cfg["terms"].asList().map { (it as List<*>)[0] as String to Regex((it)[1] as String) }
    private val maxWords = (cfg["max_words"] as Double).toInt()
    private val personalNote = cfg["personal_note"] as String
    private val boosterRx = Regex("booster|\\bbst\\b|बूस्टर|బూస్టర్")
    private val boosterCode = Regex("booster|-b\\d?\\b")
    private val OUT_OF_RANGE = "The protocols do not list a visit or dose with that number, so I cannot give a schedule for it. Please check the protocol section or ask your ANM or medical officer."
    private val tail = Regex("(?:weeks?|months?|days?|saal|years?|hafte|hafta|mahine|mahina|din|%|mg|ml)")

    private fun low(x: String) = java.text.Normalizer.normalize(x, java.text.Normalizer.Form.NFC).lowercase()

    private fun edit(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1); cur[0] = i
            for (j in 1..b.length) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] != b[j - 1]) 1 else 0)
            prev = cur
        }
        return prev[b.length]
    }

    private fun canon(text: String): String? {
        val t = low(text)
        var best: Pair<Int, String>? = null
        for ((k, r) in interventions) {
            val m = r.find(t) ?: continue
            if (best == null || m.range.first < best.first) best = m.range.first to k
        }
        if (best != null) return best.second
        for (tok in Regex("[a-z]{6,}").findAll(t).map { it.value }) {
            for ((word, k) in fuzzy) if (Math.abs(tok.length - word.length) <= 2 && edit(tok, word) <= 2) return k
        }
        return null
    }

    private fun number(t: String, iv: String?, tf: String): Int? {
        val pos = QueryUnderstanding.ordinalPositions(tf)
        if (pos.isNotEmpty()) return pos[0].second
        if (iv != null) {
            val m = Regex("(?:" + intPatterns[iv] + ")[\\s-]*([1-5])\\b(?!\\s*" + tail.pattern + ")").find(t)
            if (m != null) return m.groupValues[1].toInt()
        }
        return null
    }

    private fun parse(question: String): Intent {
        val t = low(question)
        val tf = TextNorm.fold(question)
        var iv = canon(question)
        val pregnant = pregnancy.containsMatchIn(t)
        if (iv == null && pregnant && checkup.containsMatchIn(t) &&
            (QueryUnderstanding.ordinalPositions(tf).isNotEmpty() || next.containsMatchIn(t) || Regex("how many|kitne|minimum").containsMatchIn(t))) iv = "anc"
        var kind = "schedule"
        if (gap.containsMatchIn(t)) kind = "gap" else if (listRule.containsMatchIn(t)) kind = "visit_list"
        val term = terms.firstOrNull { it.second.containsMatchIn(t) }?.first
        if (term != null && meaning.containsMatchIn(t)) kind = "meaning"
        val pop = if (pregnant) "pregnant" else if (child.containsMatchIn(t)) "child" else null
        return Intent(iv, number(t, iv, tf), kind, next.containsMatchIn(t), personal.containsMatchIn(t), pop, term)
    }

    fun lookup(question: String): ScheduleFound? {
        val it = parse(question)
        val t = low(question)
        if (t.split(" ").size > maxWords || situation.containsMatchIn(t)) return null
        if (it.kind == "meaning" && it.term != null) {
            val r = records.firstOrNull { x -> x.kind == "definition" && x.intervention == it.term } ?: return null
            return ScheduleFound(r.statement + " (" + r.sourceSection + ")", r.sourceSection, emptyList(), listOf(r.scheduleId))
        }
        val iv = it.intervention
        if (iv == null || !ask.containsMatchIn(t)) return null
        var pool = records.filter { r -> r.intervention == iv && r.kind != "definition" }
        var number: Int? = it.number
        when (it.kind) {
            "gap" -> { pool = pool.filter { r -> r.eventType == "gap" }; number = null }
            "visit_list" -> pool = pool.filter { r -> r.kind == "visit_list_rule" }
            else -> pool = pool.filter { r -> r.kind == "clinical_schedule" && r.eventType != "gap" }
        }
        if (iv == "td" && it.kind == "schedule") {
            val want = when (it.population) { "pregnant" -> "pregnant_woman"; "child" -> "adolescent"; else -> null }
            if (want != null) pool = pool.filter { r -> r.population == want }
        }
        if (number == null && boosterRx.containsMatchIn(t)) {
            val boost = pool.filter { r -> boosterCode.containsMatchIn((r.itemCode ?: r.label).lowercase()) }
            if (boost.isNotEmpty()) pool = boost
        }
        if (number != null) {
            val known = pool.mapNotNull { r -> if (iv == "anc") r.visitNumber else r.doseNumber }.filter { n -> n > 0 }
            if (known.isNotEmpty() && number > known.max()) return ScheduleFound(OUT_OF_RANGE, "", emptyList(), listOf("out_of_range"))
            pool = pool.filter { r -> (if (iv == "anc") r.visitNumber else r.doseNumber) == number }
        }
        if (pool.isEmpty()) return null
        if (number == null && iv != "anc" && it.kind == "schedule" && pool.map { r -> r.doseNumber }.toSet().size > 1) return null
        val sections = LinkedHashSet<String>()
        for (r in pool) sections.add(r.sourceSection)
        if (pool.size > 8 || sections.size > 2) return null
        val parts = LinkedHashSet<String>()
        for (r in pool) parts.add(r.statement)
        var text = parts.joinToString(" ") + " (" + sections.first() + ")"
        if (sections.size == 2) text += " (also " + sections.elementAt(1) + ")"
        if (it.personal || it.next) text += personalNote
        return ScheduleFound(text, sections.first(), sections.drop(1), pool.map { r -> r.scheduleId })
    }

    companion object {
        fun loadBundled(): ScheduleLookup {
            val s = ScheduleLookup::class.java.getResourceAsStream("/h5/schedule_catalogue.json") ?: error("h5/schedule_catalogue.json is missing")
            return ScheduleLookup(s.use { String(it.readBytes(), Charsets.UTF_8) })
        }
    }
}
