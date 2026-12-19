package com.hc05.companion.core.h5

import com.hc05.companion.core.h5.TextNorm.Quantity

data class DangerHit(val ruleId: String, val section: String, val population: String)

data class DangerResult(
    val escalate: Boolean,
    val hits: List<DangerHit> = emptyList(),
    val populations: Set<Char> = emptySet(),
    val suppressed: String = "",
    val evidence: List<String> = emptyList(),
) {
    val sections: List<String> get() = hits.map { it.section }.distinct()
    val ruleIds: List<String> get() = hits.map { it.ruleId }
}

/** Concept matches, numbers and the likely patient group for one question. */
internal class Analysis(raw: String, private val concepts: Map<String, Regex>, private val pops: Map<String, Regex>,
                        private val negOk: Set<String>) {
    val text: String = TextNorm.fold(raw)
    private val cache = HashMap<String, Boolean>()
    val qty: List<Quantity> = TextNorm.quantities(text)
    val ageDays: Double? = patientAgeDays()
    val populations: Set<Char> = computePopulations()

    fun present(name: String): Boolean = cache.getOrPut(name) {
        // age not stated, and the child is playing or feeding well
        if (name == "reassured_unaged") return@getOrPut ageDays == null && (present("drinks_ok") || present("playing"))
        val pat = concepts[name] ?: return@getOrPut false
        for (m in pat.findAll(text)) {
            if (m.range.isEmpty() || m.value.isEmpty()) continue
            if (name in negOk || !TextNorm.negated(text, m.range.first, m.range.last + 1)) return@getOrPut true
        }
        false
    }

    fun spans(name: String): List<Pair<Int, Int>> =
        concepts.getValue(name).findAll(text).filter { it.value.isNotEmpty() }.map { it.range.first to it.range.last + 1 }.toList()

    fun nearQty(concept: String, units: Set<String>, window: Int = 45): List<Quantity> {
        val out = ArrayList<Quantity>()
        for ((s, e) in spans(concept)) for (q in qty) {
            if (q.unit in units && (Math.abs(q.start - e) <= window || Math.abs(s - q.end) <= window)) out.add(q)
        }
        return out
    }

    private fun slice(from: Int, to: Int): String = text.substring(maxOf(0, from), minOf(text.length, maxOf(0, to)))

    private fun patientAgeDays(): Double? {
        val cands = ArrayList<Quantity>()
        for (q in qty) {
            if (q.unit in TIME_UNITS) {
                val tail = slice(q.end, q.end + 14)
                val head = slice(q.start - 14, q.start)
                if (AGE_TAIL.find(tail)?.range?.first == 0 || AGE_HEAD.containsMatchIn(head)) cands.add(q)
            }
        }
        for (q in qty) {
            if (q.unit in TIME_UNITS && OLD_TAIL.find(slice(q.end, q.end + 8))?.range?.first == 0) cands.add(q)
        }
        for (q in cands) {
            if (pops.getValue("baby_word").containsMatchIn(slice(q.start - 30, q.end + 30))) return TextNorm.toDays(q)
        }
        for (q in cands) if (q.unit == "year") return TextNorm.toDays(q)
        return null
    }

    private fun computePopulations(): Set<Char> {
        val p = LinkedHashSet<Char>()
        val pregnant = pops.getValue("pregnant").containsMatchIn(text)
        val delivered = pops.getValue("delivered").containsMatchIn(text)
        val labour = pops.getValue("labour").containsMatchIn(text)
        val baby = pops.getValue("baby_word").containsMatchIn(text)
        val newbornWord = pops.getValue("newborn_word").containsMatchIn(text)
        if (pregnant || labour) p.add('P')
        if (delivered) p.add('D')
        if (labour && !pregnant) p.add('P')
        fun byAge(d: Double) = if (d <= 60) 'N' else if (d < 365) 'I' else if (d <= 1830) 'C' else 'S'
        val age = ageDays
        if (age != null && baby) {
            p.add(byAge(age))
            if (age > 60 && age <= 70) p.add('N') // "2 months old" is on the border of ESC-4 and ESC-5
        } else if (newbornWord) {
            p.add('N')
        } else if (baby) {
            if (age == null) {
                if (!pregnant || BABY_DIRECT.containsMatchIn(text)) p.addAll(listOf('N', 'I', 'C'))
            }
        } else if (age != null && !(pregnant || delivered)) {
            p.add(byAge(age))
        }
        if (p.isEmpty()) {
            for (q in qty) {
                if (q.unit == "month" && q.value >= 1 && q.value <= 10 && MONTH_TAIL.find(slice(q.end, q.end + 14))?.range?.first == 0) p.add('P')
            }
        }
        if (p.isEmpty()) p.add('X')
        return p
    }

    fun hasPerson() = present("personal_case") || ageDays != null

    /** A patient group (pregnant, just delivered, baby) or a reported event means the question describes a case. */
    fun hasCaseEvidence() = populations.any { it != 'X' } || present("narrative")

    fun isGeneralQuestion(): Boolean {
        if (present("strong_general") && !present("narrative")) return true
        if (present("hypothetical") && !hasPerson()) return true
        // A timing or quantity question about a case that has been described ("..., kab tak dekhen?") is not a general question.
        return present("how_to") && !(hasPerson() || hasCaseEvidence())
    }

    companion object {
        private val TIME_UNITS = setOf("day", "week", "month", "year")
        private val AGE_TAIL = pyRegex("\\s*(?:(?:ka|ki|ke|old|chya)\\b|का|की|के|च्या|ల|యసు)")
        private val AGE_HEAD = pyRegex("(?:age|umar|umra|aayu|उम्र|వయసు)\\W{0,4}$")
        private val OLD_TAIL = pyRegex("\\s*(?:old|purana)\\b")
        private val BABY_DIRECT = pyRegex("bachch\\w*\\s+(?:ko|ke|ki|ka)|baby\\s+(?:has|is|ko)")
        private val MONTH_TAIL = pyRegex("\\s*(?:hai|ho|ki hai|ka hai|ho gaya|ho gayi|ho chuka|pura|me\\b|mein)")
    }
}

class DangerEngine(private val data: EngineData) {
    private val concepts = data.concepts.mapValues { pyRegex(it.value) }
    private val pops = data.population.mapValues { pyRegex(it.value) }

    private val hbRe = pyRegex("(?:\\bhb\\b|haemoglobin|hemoglobin|हीमोग्लोबिन|हिमोग्लोबिन)\\D{0,15}(\\d+(?:\\.\\d+)?)")
    private val pad1 = pyRegex("pad\\w*\\D{0,30}?(\\d+)(?:\\s*-\\s*(\\d+))?\\s*(?:min|mint|minute|minat)")
    private val pad0 = pyRegex("(\\d+)\\s*(?:min|mint|minute|minat)\\w*\\D{0,15}pad\\w*\\s+(?:bhee?g|bhig|big|soak|badal|full|bhar)")
    private val pad2 = pyRegex("(?:pad|kapda|kapde)\\w*\\D{0,10}?(\\d+)\\s*(?:pad|kapd)?\\D{0,25}(?:din|day|ghante|hour)")
    private val pad3 = pyRegex("(\\d+)\\s*(?:se zyada|se jyada|\\+)?\\s*pads?\\b")
    private val pad3ctx = pyRegex("din|day|bhar|soak|bhig|changed|badal|badla")
    private val lab = pyRegex("(?:labou?r|prasav|dard).{0,70}?\\b(\\d+)\\s*(?:ghant|hour|hr)|(\\d+)\\s*(?:ghant|hour|hr)\\w*\\D{0,25}(?:dard|pain|labou?r|prasav)|pain\\D{0,30}?(\\d+)\\s*(?:ghant|hour|hr)")
    private val ago = pyRegex("\\s*(?:pehle|ago|purana|baad)")

    private fun numeric(name: String, a: Analysis): Boolean = when (name) {
        "bp_very_high" -> TextNorm.bloodPressures(a.text).any { (s, d) -> s >= 180 || d >= 110 }
        "bp_preg_high" -> TextNorm.bloodPressures(a.text).any { (s, d) -> s >= 140 || d >= 90 }
        "temp_over_38" -> TextNorm.temperaturesC(a.text).any { it > 38.0 }
        "fever_no_low_reading" -> TextNorm.temperaturesC(a.text).let { t -> t.isEmpty() || t.any { it > 38.0 } }
        "temp_newborn_hot" -> TextNorm.temperaturesC(a.text).any { it > 37.2 }
        "temp_newborn_cold" -> TextNorm.temperaturesC(a.text).any { it < 35.5 }
        "resp_ge_60" -> TextNorm.breathRates(a.text).any { it >= 60 }
        "resp_ge_50" -> TextNorm.breathRates(a.text).any { it >= 50 }
        "resp_ge_40" -> TextNorm.breathRates(a.text).any { it >= 40 }
        "weight_below_1_8" -> TextNorm.weightsKg(a.text).any { it >= 0.3 && it < 1.8 } &&
            (a.present("birth_context") || a.present("baby_word") || 'N' in a.populations)
        "hb_below_7" -> hbRe.findAll(a.text).any { it.groupValues[1].toDouble() < 7.0 }
        "pad_heavy" -> padHeavy(a)
        "labour_over_12h" -> lab.findAll(a.text).any { (it.groupValues[1].ifEmpty { it.groupValues[2].ifEmpty { it.groupValues[3] } }).toDouble() > 12 }
        "fever_over_7_days" -> a.nearQty("fever", setOf("day", "week"), 40).any { q ->
            TextNorm.toDays(q) > 7.5 && ago.find(a.text.substring(q.end, minOf(a.text.length, q.end + 10)))?.range?.first != 0
        }
        "diarrhoea_14d" -> a.nearQty("diarrhoea", setOf("day", "week", "month"), 45).any { TextNorm.toDays(it) >= 13.9 }
        "two_dehydration_signs" -> listOf(a.present("lethargic") || a.present("unconscious"), a.present("sunken_eyes"),
            a.present("cant_drink") || a.present("drinks_less"), a.present("skin_pinch_slow")).count { it } >= 2
        "infant_under_6m" -> a.ageDays != null && a.ageDays < 183
        "newborn_jaundice_after_14d" -> a.present("jaundice") && a.ageDays != null && a.ageDays in 15.0..60.0
        else -> error("unknown numeric predicate $name")
    }

    private fun padHeavy(a: Analysis): Boolean {
        for (m in pad0.findAll(a.text)) if (m.groupValues[1].toDouble() < 5) return true
        for (m in pad1.findAll(a.text)) {
            val hi = (m.groupValues[2].ifEmpty { m.groupValues[1] }).toDouble()
            if (hi < 5) return true
        }
        for (m in pad2.findAll(a.text)) if (m.groupValues[1].toDouble() > 5) return true
        for (m in pad3.findAll(a.text)) if (m.groupValues[1].toDouble() > 5 && pad3ctx.containsMatchIn(a.text)) return true
        return false
    }

    internal fun analyse(text: String) = Analysis(text, concepts, pops, data.negOk)

    /** Deterministic. No later stage (retrieval, language model) is able to change this result. */
    fun check(text: String): DangerResult {
        val a = analyse(text)
        val hits = ArrayList<DangerHit>()
        val evidence = ArrayList<String>()
        for (r in data.rules) {
            val rp = r.pop
            if ('A' !in rp && rp.intersect(a.populations).isEmpty()) continue
            if (r.all.any { !a.present(it) }) continue
            if (r.any.isNotEmpty() && r.any.none { a.present(it) }) continue
            if (r.none.any { a.present(it) }) continue
            if (r.num != null && !numeric(r.num, a)) continue
            if (r.all.isEmpty() && r.any.isEmpty() && r.num == null) continue
            hits.add(DangerHit(r.id, r.section, rp.intersect(a.populations).sorted().joinToString("").ifEmpty { "A" }))
            for (c in r.all + r.any) if (a.present(c) && c !in evidence) evidence.add(c)
        }
        if (hits.isNotEmpty() && a.isGeneralQuestion()) {
            return DangerResult(false, emptyList(), a.populations, "general question that does not describe a person")
        }
        return DangerResult(hits.isNotEmpty(), hits, a.populations, "", evidence)
    }
}
