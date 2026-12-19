package com.hc05.companion.core.h5

import kotlin.math.ln
import kotlin.math.pow

data class Hit(val id: String, val score: Double, val bm25: Double, val char: Double)

/** Hinglish/Hindi/Telugu word expansion, BM25 and character n-gram TF-IDF over the protocol leaf sections. No model. */
class Retriever(private val data: EngineData, idfPower: Double = 1.5, private val expWeight: Double = 0.6,
                b: Double = 0.4, private val wBm25: Double = 1.0, private val wChar: Double = 0.4, k1: Double = 1.4) {
    private val stop = data.stop
    private val tokenRe = Regex("[a-z0-9]+(?:-[a-z0-9]+)*|[ऀ-ॿఀ-౿]+")
    private val ids = data.sections.map { it.id }
    private val topics = data.sections.map { QueryUnderstanding.sectionTopics(it.id, it.title) }

    private companion object {
        /** English function words: they occur in the protocol text but say nothing about the topic. */
        const val CODE_WEIGHT = 1.6
        const val ORD_WEIGHT = 0.3
        /** A section of the topic the question names (ANC, vaccines, newborn...) scores x1.3. */
        const val TOPIC_BOOST = 1.3
        val FILLER = "how what who why where when which can should would could will my me our their his her its am not no yes any all some one two have has had get got give done make want know tell please help much many yesterday today tomorrow".split(' ').toSet()
    }

    fun tokenize(text: String): List<String> {
        val out = ArrayList<String>()
        for (m in tokenRe.findAll(TextNorm.fold(text))) {
            out.add(m.value)
            if ('-' in m.value) out.addAll(m.value.split("-"))
        }
        return out
    }

    fun expand(text: String): List<String> {
        val toks = tokenize(text)
        val out = ArrayList<String>(toks)
        for (t in toks) data.hinglish[t]?.let { out.addAll(it) }
        return out
    }

    fun words(text: String): List<String> = expand(text).filter { it !in stop && it.isNotEmpty() }

    /**
     * False when not one topical word of the question occurs in the protocol book (nonsense, unrelated chat).
     * Questions containing an Indic script are exempt: the character n-grams carry those.
     */
    fun hasEvidence(query: String): Boolean {
        if (query.any { it in '\u0900'..'\u0dff' }) return true
        return weightedQuery(query, 0.6).keys.any { w ->
            w.length >= 3 && w !in FILLER && !w.all { c -> c.isDigit() } && bm25HasTerm(w)
        }
    }

    fun weightedQuery(text: String, expansionWeight: Double): LinkedHashMap<String, Double> {
        val ords = QueryUnderstanding.ordinalPositions(text)
        fun numberWord(w: String) = w in QueryUnderstanding.ORDINALS && QueryUnderstanding.isNumberWord(text, w)
        val typed = tokenize(text).filter { it !in stop && !numberWord(it) }
        val q = LinkedHashMap<String, Double>()
        for (w in typed) q[w] = maxOf(q[w] ?: 0.0, 1.0)
        val expanded = words(text)
        for (w in expanded) if (w !in q && !numberWord(w)) q[w] = expansionWeight
        for ((_, n) in ords) {
            q[QueryUnderstanding.ordinalToken(n)] = ORD_WEIGHT
            // dose / visit codes: "second dose of penta" -> penta-2
            for (w in LinkedHashSet(typed + expanded)) {
                if (w !in QueryUnderstanding.ORDINALS && w.length > 1 && !w.all { it.isDigit() }) q["$w-$n"] = CODE_WEIGHT
            }
        }
        return q
    }

    // ---- BM25
    private val tf = data.sections.map { s -> LinkedHashMap<String, Int>().also { m -> for (t in s.bm25) m[t] = (m[t] ?: 0) + 1 } }
    private val dl = data.sections.map { it.bm25.size }
    private val avg = dl.sum().toDouble() / maxOf(1, dl.size)
    private val df = HashMap<String, Int>().also { m -> for (c in tf) for (k in c.keys) m[k] = (m[k] ?: 0) + 1 }
    private fun bm25HasTerm(term: String): Boolean = (df[term] ?: 0) > 0
    private val n = ids.size
    private val kk1 = k1
    private val bb = b
    private val power = idfPower

    fun idf(term: String): Double {
        val d = df[term] ?: 0
        return ln(1 + (n - d + 0.5) / (d + 0.5)).pow(power)
    }

    private fun bm25(query: Map<String, Double>): DoubleArray {
        val out = DoubleArray(n)
        for (i in 0 until n) {
            var s = 0.0
            for ((t, qc) in query) {
                val f = tf[i][t] ?: continue
                s += idf(t) * f * (kk1 + 1) / (f + kk1 * (1 - bb + bb * dl[i] / avg)) * qc
            }
            out[i] = s
        }
        return out
    }

    // ---- character n-grams
    private fun ngrams(text: String): LinkedHashMap<String, Int> {
        val c = LinkedHashMap<String, Int>()
        for (w in tokenize(text)) {
            if (w in stop) continue
            val p = " $w "
            for (len in 3..5) for (k in 0..(p.length - len)) { val g = p.substring(k, k + len); c[g] = (c[g] ?: 0) + 1 }
        }
        return c
    }

    private val docGrams = data.sections.map { ngrams(it.char) }
    private val gramIdf: Map<String, Double> = HashMap<String, Int>().also { m -> for (v in docGrams) for (g in v.keys) m[g] = (m[g] ?: 0) + 1 }
        .mapValues { ln((1.0 + n) / (1.0 + it.value)) + 1 }
    private val docWeights = docGrams.map { weigh(it) }

    private fun weigh(v: Map<String, Int>): LinkedHashMap<String, Double> {
        val w = LinkedHashMap<String, Double>()
        var sq = 0.0
        for ((g, c) in v) { val x = (1 + ln(c.toDouble())) * (gramIdf[g] ?: 1.0); w[g] = x; sq += x * x }
        val norm = Math.sqrt(sq).let { if (it == 0.0) 1.0 else it }
        for (g in w.keys.toList()) w[g] = w.getValue(g) / norm
        return w
    }

    private fun char(query: String): DoubleArray {
        val q = weigh(ngrams(query))
        return DoubleArray(n) { i -> var s = 0.0; for ((g, x) in docWeights[i]) s += (q[g] ?: 0.0) * x; s }
    }

    private fun norm(d: DoubleArray): DoubleArray { val m = d.maxOrNull() ?: 0.0; return DoubleArray(d.size) { if (m > 0) d[it] / m else 0.0 } }

    fun search(query: String, k: Int = 3): List<Hit> {
        val b = norm(bm25(weightedQuery(query, expWeight)))
        val c = norm(char(expand(query).joinToString(" ")))
        val qt = QueryUnderstanding.topicsOf(query)
        return ids.indices.map {
            var s = wBm25 * b[it] + wChar * c[it]
            if (qt.isNotEmpty() && topics[it].any { t -> t in qt }) s *= TOPIC_BOOST
            Hit(ids[it], s, b[it], c[it])
        }.sortedByDescending { it.score }.take(k)
    }
}
