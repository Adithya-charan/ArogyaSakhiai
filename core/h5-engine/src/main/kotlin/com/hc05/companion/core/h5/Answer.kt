package com.hc05.companion.core.h5

data class Answer(val text: String, val cited: List<String>)
data class Validation(val ok: Boolean, val problems: List<String>)

/** Numeric range matching (twin of answer.py): "2 months up to 12 months - 50 breaths" fits a question about "8 mahine". */
internal object NumericRanges {
    private const val UNIT = "(months?|mahin\\w*|saal|years?|yrs?|weeks?|hafte\\w*|hafta|days?|din)"
    private val numQ = Regex("(\\d+(?:\\.\\d+)?)\\s*(?:-\\s*)?$UNIT?\\b", RegexOption.IGNORE_CASE)
    private val range = Regex("(\\d+(?:\\.\\d+)?)\\s*$UNIT?\\s*(?:\u2013|-|to|up to)\\s*(\\d+(?:\\.\\d+)?)\\s*$UNIT?", RegexOption.IGNORE_CASE)
    private val below = Regex("(?:under|below|less than|<)\\s*(\\d+(?:\\.\\d+)?)\\s*$UNIT?", RegexOption.IGNORE_CASE)
    private val above = Regex("(\\d+(?:\\.\\d+)?)\\s*$UNIT?\\s*(?:or more|and above|or above|and more)", RegexOption.IGNORE_CASE)
    const val BONUS = 3.0

    class Rng(val lo: Double, val hi: Double, val kind: String, val exclusive: Boolean)

    private fun kind(u: String?): String {
        val x = (u ?: "").lowercase()
        return when {
            x.startsWith("month") || x.startsWith("mahin") -> "m"
            x.startsWith("year") || x.startsWith("yr") || x.startsWith("saal") -> "y"
            x.startsWith("week") || x.startsWith("hafte") || x.startsWith("hafta") -> "w"
            x.startsWith("day") || x.startsWith("din") -> "d"
            else -> ""
        }
    }
    private fun base(v: Double, k: String): Pair<Double, String> = if (k == "y") Pair(v * 12, "m") else Pair(v, k)
    private fun g(m: MatchResult, i: Int): String? = m.groups[i]?.value

    fun queryNumbers(query: String): List<Pair<Double, String>> =
        numQ.findAll(query.lowercase()).map { base(g(it, 1)!!.toDouble(), kind(g(it, 2))) }.toList()

    fun ranges(unit: String): List<Rng> {
        val out = ArrayList<Rng>()
        for (m in range.findAll(unit)) {
            val k = kind(g(m, 2)).ifEmpty { kind(g(m, 4)) }
            val (lo, ku) = base(g(m, 1)!!.toDouble(), kind(g(m, 2)).ifEmpty { k })
            val (hi, kh) = base(g(m, 3)!!.toDouble(), kind(g(m, 4)).ifEmpty { k })
            out.add(Rng(lo, hi, ku.ifEmpty { kh }, m.value.lowercase().contains("up to")))
        }
        for (m in below.findAll(unit)) { val (v, k) = base(g(m, 1)!!.toDouble(), kind(g(m, 2))); out.add(Rng(Double.NEGATIVE_INFINITY, v, k, true)) }
        for (m in above.findAll(unit)) { val (v, k) = base(g(m, 1)!!.toDouble(), kind(g(m, 2))); out.add(Rng(v, Double.POSITIVE_INFINITY, k, false)) }
        return out
    }

    fun matches(unit: String, qnums: List<Pair<Double, String>>): Boolean {
        if (qnums.isEmpty()) return false
        for (r in ranges(unit)) for ((v, qk) in qnums) if (qk == r.kind && v >= r.lo && (if (r.exclusive) v < r.hi else v <= r.hi)) return true
        return false
    }
}

/** Grounded answers: statements are copied from the protocol sections, never generated from model memory. */
class AnswerComposer(private val data: EngineData, private val retriever: Retriever) {
    private val unitsById = data.sections.associate { it.id to it.units }
    private val wantsNumber = pyRegex("kab|kitn|how many|how much|age|umar|weeks?|hafte|mahine|days?|din\\b|dose|limit|when|fast|tez")
    private val digit = Regex("\\d")

    private fun unitScore(unit: String, q: Map<String, Double>, wantsNum: Boolean, qnums: List<Pair<Double, String>> = emptyList()): Double {
        val words = retriever.expand(unit).filter { it !in data.stop }.toSet()
        var s = 0.0
        for ((w, wt) in q) if (w in words) s += retriever.idf(w) * wt
        if (wantsNum && digit.containsMatchIn(unit)) s *= 1.35
        if (qnums.isNotEmpty() && NumericRanges.matches(unit, qnums)) s += NumericRanges.BONUS
        return s
    }

    private class Scored(val score: Double, val sid: String, val k: Int, val unit: String)

    fun compose(query: String, sections: List<Pair<String, Double>>, prefix: String = "", boostWords: String = "",
                maxSections: Int = MAX_CITATIONS, reserveFirst: Boolean = false): Answer {
        val q = retriever.weightedQuery(query, 0.6)
        for (w in boostWords.split(" ").filter { it.isNotEmpty() }) q[w] = maxOf(q[w] ?: 0.0, 1.6)
        val wn = wantsNumber.containsMatchIn(query.lowercase())
        val top = sections.maxOfOrNull { it.second }?.takeIf { it != 0.0 } ?: 1.0
        val qnums = NumericRanges.queryNumbers(query)
        val pool = ArrayList<Scored>()
        for ((sid, sc) in sections) unitsById.getValue(sid).forEachIndexed { k, u ->
            pool.add(Scored(unitScore(u, q, wn, qnums) * (0.45 + 0.55 * sc / top), sid, k, u))
        }
        val ordered = pool.sortedByDescending { it.score }
        val budget = MAX_CHARS - prefix.length - 12 * maxSections
        val chosen = ArrayList<Scored>()
        val contrib = LinkedHashMap<String, Double>()
        val allowed = ArrayList<String>()
        var used = 0
        var rest: List<Scored> = ordered
        if (reserveFirst && sections.isNotEmpty()) {
            // the ranker's first choice is always cited: its best statement is taken before the others compete for space
            val first = sections[0].first
            val mine = ordered.filter { it.sid == first }
            if (mine.isNotEmpty()) {
                val best = if (mine[0].score > 0) mine[0] else mine.minByOrNull { it.k }!!
                if (best.unit.length + 1 <= budget) {
                    chosen.add(best); contrib[first] = maxOf(best.score, 0.01); used += best.unit.length + 1; allowed.add(first)
                    rest = ordered.filter { it !== best }
                }
            }
        }
        for (c in rest) {
            if (c.score <= 0) continue
            if (c.sid !in allowed) { if (allowed.size >= maxSections) continue; allowed.add(c.sid) }
            if (used + c.unit.length + 1 > budget) {
                if (chosen.isEmpty()) {
                    chosen.add(Scored(c.score, c.sid, c.k, cutAtWord(c.unit, budget)))
                    contrib[c.sid] = (contrib[c.sid] ?: 0.0) + c.score
                    used = budget
                    break
                }
                continue
            }
            chosen.add(c)
            contrib[c.sid] = (contrib[c.sid] ?: 0.0) + c.score
            used += c.unit.length + 1
        }
        if (chosen.isEmpty()) {
            val sid = sections[0].first
            val u = unitsById.getValue(sid).joinToString(" ")
            chosen.add(Scored(0.0, sid, 0, if (u.length > budget) cutAtWord(u, budget) else u))
            contrib[sid] = 1.0
        }
        val order = contrib.entries.sortedByDescending { it.value }.map { it.key }.take(maxSections)
        val parts = order.map { sid ->
            chosen.filter { it.sid == sid }.sortedBy { it.k }.joinToString(" ") { it.unit } + " ($sid)"
        }
        return Answer((prefix + parts.joinToString(" ")).trim().take(MAX_CHARS), order)
    }

    private fun cutAtWord(u: String, budget: Int): String {
        val cut = u.substring(0, minOf(budget, u.length))
        val i = cut.lastIndexOf(' ')
        return if (i < 0) cut else cut.substring(0, i)
    }

    fun forRetrieval(query: String, hits: List<Hit>, reserveFirst: Boolean = false) =
        compose(query, hits.take(3).map { it.id to it.score }, reserveFirst = reserveFirst)

    fun forEscalation(query: String, sids: List<String>, evidence: List<String>): Answer {
        val boost = evidence.joinToString(" ") { data.conceptWords[it] ?: "" }
        val sections = sids.take(3).mapIndexed { i, s -> s to 1.0 - 0.1 * i }
        return compose(query, sections, data.refer, boost, minOf(MAX_CITATIONS, maxOf(1, sids.size)))
    }

    fun forRefusal() = Answer(data.refusalText, listOf("SCP-1.2"))
    fun forNothingFound() = Answer(data.nothingText, listOf("SCP-1.1"))

    private val numberRe = Regex("\\d+(?:\\.\\d+)?")
    private val tagRe = Regex("\\([A-Z]{2,4}-\\d+\\.\\d+\\)")
    private val byId = data.sections.associateBy { it.id }

    /** Every citation must be a real leaf section (at most two) and every number must come from a cited section or the question. */
    fun validate(answer: String, cited: List<String>, question: String = ""): Validation {
        val problems = ArrayList<String>()
        if (cited.size > MAX_CITATIONS) problems.add("more than $MAX_CITATIONS citations")
        for (c in cited) if (c !in byId) problems.add("$c is not a leaf section")
        if (cited.isEmpty()) problems.add("no citation")
        val source = cited.mapNotNull { byId[it]?.clean }.joinToString(" ") + " " + cited.joinToString(" ") + " " + question
        val allowed = numberRe.findAll(source).map { it.value }.toMutableSet().apply { addAll(listOf("108", "102", "1.1")) }
        for (m in numberRe.findAll(tagRe.replace(answer, ""))) if (m.value !in allowed) problems.add("number ${m.value} is not in the cited sections")
        if (answer.length > MAX_CHARS) problems.add("answer longer than the official limit")
        return Validation(problems.isEmpty(), problems)
    }

    companion object { const val MAX_CHARS = 400; const val MAX_CITATIONS = 2 }
}
