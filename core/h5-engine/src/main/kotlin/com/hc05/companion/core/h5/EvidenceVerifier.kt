package com.hc05.companion.core.h5

data class Verification(val verified: Boolean, val problems: List<String>, val unsupported: List<String>)

/**
 * Separate verification layer. Receives the retrieved evidence (section id -> text) and a candidate answer
 * with its citations, and accepts it only when every citation was retrieved, at most two leaf ids are cited,
 * every number appears in the cited text, and every sentence is mostly made of words found in the evidence.
 */
object EvidenceVerifier {
    private val num = Regex("\\d+(?:\\.\\d+)?")
    private val word = Regex("[\\p{L}]{4,}")
    private val markers = Regex("\\((?:[A-Z]{2,4}-\\d+(?:\\.\\d+)*)\\)")

    fun verify(answer: String, cited: List<String>, evidence: Map<String, String>, leafIds: Set<String>,
               minOverlap: Double = 0.6): Verification {
        val problems = ArrayList<String>()
        val unsupported = ArrayList<String>()
        if (cited.isEmpty()) problems += "no citation"
        if (cited.size > 2) problems += "more than two citations"
        for (c in cited) {
            if (c !in leafIds) problems += "$c is not a leaf section"
            if (c !in evidence) problems += "$c was not in the retrieved evidence"
        }
        val support = cited.mapNotNull { evidence[it] }.joinToString(" ").lowercase()
        val supportWords = word.findAll(support).map { it.value }.toSet()
        val body = markers.replace(answer.replace(Regex(" This is the general schedule\\.[^.]*\\."), " "), " ").replace(Regex("REFER IMMEDIATELY[^.]*\\."), " ")
        for (n in num.findAll(body).map { it.value }.toSet()) if (!Regex("(?<![\\d.])" + Regex.escape(n) + "(?![\\d])").containsMatchIn(support)) problems += "number $n not in cited text"
        for (sentence in body.split(Regex("(?<=[.!?])\\s+")).map { it.trim() }.filter { it.length > 12 }) {
            val ws = word.findAll(sentence.lowercase()).map { it.value }.toList()
            if (ws.isEmpty()) continue
            val hit = ws.count { it in supportWords || supportWords.any { s -> s.startsWith(it.take(5)) } }.toDouble() / ws.size
            if (hit < minOverlap) unsupported += sentence
        }
        if (unsupported.isNotEmpty()) problems += "${unsupported.size} sentence(s) not supported by the cited text"
        return Verification(problems.isEmpty(), problems, unsupported)
    }

    /** Safe fallback when verification fails: a grounded excerpt plus a redirect, never the rejected text. */
    fun safeFallback(evidence: Map<String, String>, cited: List<String>): Pair<String, List<String>> {
        val id = cited.firstOrNull { it in evidence } ?: return "I cannot confirm this from the protocol book. Please ask your ANM or doctor." to emptyList()
        return "From the protocol book (${id}): ${evidence[id]!!.take(300).trim()} I could not fully verify a summary, so please confirm with your ANM or doctor." to listOf(id)
    }
}
