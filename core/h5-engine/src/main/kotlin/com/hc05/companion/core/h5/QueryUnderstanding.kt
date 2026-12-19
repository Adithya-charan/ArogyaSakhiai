package com.hc05.companion.core.h5

/**
 * Lightweight query understanding, twin of h5/h5engine/qu.py: ordinals (first..fifth in English, Hindi, Telugu,
 * code-mixed) and the section topic a question names. Plain tables and regular expressions, no model.
 */
object QueryUnderstanding {
    val ORDINALS: Map<String, Int> = mapOf(
        "first" to 1, "1st" to 1, "modati" to 1, "modatidi" to 1, "tholi" to 1, "pehla" to 1, "pahla" to 1, "pehli" to 1, "pahli" to 1, "pratham" to 1, "पहला" to 1, "पहली" to 1, "पहले" to 1, "మొదటి" to 1, "మొదటిది" to 1,
        "second" to 2, "2nd" to 2, "rendo" to 2, "rendava" to 2, "rendu" to 2, "dusra" to 2, "doosra" to 2, "dusri" to 2, "doosri" to 2, "dusre" to 2, "दूसरा" to 2, "दूसरी" to 2, "दूसरे" to 2, "దూసరా" to 2, "రెండవ" to 2, "రెండో" to 2, "రెండవది" to 2,
        "third" to 3, "3rd" to 3, "moodo" to 3, "moodava" to 3, "mudo" to 3, "mudava" to 3, "teesra" to 3, "tisra" to 3, "teesri" to 3, "tisri" to 3, "teesre" to 3, "तीसरा" to 3, "तीसरी" to 3, "तीसरे" to 3, "మూడవ" to 3, "మూడో" to 3, "మూడవది" to 3,
        "fourth" to 4, "4th" to 4, "nalugo" to 4, "nalugava" to 4, "naalugo" to 4, "nalaugava" to 4, "chautha" to 4, "chauthi" to 4, "chauthe" to 4, "chothi" to 4, "चौथा" to 4, "चौथी" to 4, "चौथे" to 4, "నాల్గవ" to 4, "నాలుగవ" to 4, "నాలుగో" to 4,
        "fifth" to 5, "5th" to 5, "aidava" to 5, "aido" to 5, "ayidava" to 5, "paanchva" to 5, "panchva" to 5, "paanchvi" to 5, "पांचवा" to 5, "पाँचवा" to 5, "ఐదవ" to 5, "ఐదో" to 5,
    )
    val NOT_NUMBER_AFTER = setOf("trimester", "trimesters", "aid", "line", "month", "months", "year", "years", "week", "weeks", "birthday", "tihai", "त्रैमासिक", "తైమాసిక")
    private val JOINERS = setOf("or", "and", "to", "ya", "aur", "లేదా")
    private val WORD = Regex("[a-z0-9]+(?:-[a-z0-9]+)*|[ऀ-ॿఀ-౿]+")
    private val CODE = Regex("\\b([a-z]{2,6})-(\\d)\\b")

    private val TOPIC_PATTERNS: Map<String, Regex> = linkedMapOf(
        "anc" to "\\banc\\b|antenatal|pregnan\\w*|garbh\\w*|\\blmp\\b|\\bedd\\b|pmsma|गर्भ\\w*|గర్భ\\w*|\\bpregnant\\b",
        "imm" to "vaccin\\w*|\\btik[ae]\\b|teeka|immunis\\w*|\\bopv|penta\\w*|\\brvv|\\bpcv|fipv|\\bbcg\\b|\\bmr[- ]?\\d|\\bje[- ]?\\d|\\bdpt|hepb|rotavirus|measles|टीका|टीके|టీకా|పెంటా",
        "hbnc" to "hbnc|newborn|navjat|नवजात|hbyc|నవజాత",
        "ncd" to "\\bbp\\b|hypertension|diabet\\w*|\\bsugar\\b|\\bncd\\b|madhumeh",
        "nut" to "muac|\\bsam\\b|\\bmam\\b|malnutrition|kuposhan|wasting",
        "chd" to "\\bors\\b|diarrh\\w*|\\bzinc\\b|\\bdast\\b|dehydrat\\w*",
    ).mapValues { Regex(it.value) }
    private val PREFIX_TOPIC = mapOf("ANC" to "anc", "IMM" to "imm", "HBNC" to "hbnc", "NCD" to "ncd", "NUT" to "nut", "CHD" to "chd")

    private fun tokens(text: String): List<String> = WORD.findAll(TextNorm.fold(text)).map { it.value }.toList()

    /** (token index, number) for ordinal words that really mean "number n" (not "third trimester"). */
    fun ordinalPositions(text: String): List<Pair<Int, Int>> {
        val toks = tokens(text)
        val out = ArrayList<Pair<Int, Int>>()
        for ((i, t) in toks.withIndex()) {
            val n = ORDINALS[t] ?: continue
            val next = toks.getOrElse(i + 1) { "" }
            if (next in NOT_NUMBER_AFTER) continue
            // "second or third trimester": the first ordinal of a pair that ends in "trimester" is a stage, too
            if (next in JOINERS && i + 3 < toks.size && toks[i + 2] in ORDINALS && toks[i + 3] in NOT_NUMBER_AFTER) continue
            out.add(i to n)
        }
        return out
    }

    fun isNumberWord(text: String, w: String): Boolean {
        val toks = tokens(text)
        return toks.withIndex().any { (i, t) -> t == w && (i + 1 >= toks.size || toks[i + 1] !in NOT_NUMBER_AFTER) }
    }

    fun ordinalToken(n: Int) = "ord$n"

    /** Document side: only explicit codes such as Penta-2, ANC-3, OPV-3 (ordinal words in prose are too ambiguous). */
    fun docOrdinals(text: String): List<String> = CODE.findAll(TextNorm.fold(text)).map { ordinalToken(it.groupValues[2].toInt()) }.toList()

    fun topicsOf(text: String): Set<String> {
        val t = TextNorm.fold(text)
        return TOPIC_PATTERNS.filter { it.value.containsMatchIn(t) }.keys
    }

    fun sectionTopics(sectionId: String, title: String): Set<String> {
        val out = topicsOf(title).toMutableSet()
        PREFIX_TOPIC[sectionId.substringBefore('-')]?.let { out.add(it) }
        return out
    }
}
