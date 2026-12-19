package com.hc05.companion.core.h5

data class H5Result(
    val answerText: String,
    val citedSectionIds: List<String>,
    val escalate: Boolean,
    val refused: Boolean,
    val stage: String,            // danger | scope | retrieval | nothing_found
    val ruleIds: List<String>,
    val validationProblems: List<String>,
    val latencyMs: Double,
)

/**
 * One offline healthcare engine used by the Ask screen, Vaani, Sakhi and the submission tests.
 * Order of work: danger signs (deterministic) -> scope (deterministic) -> retrieval and a grounded answer.
 * Nothing after the first step can undo it, and there is no language model in this path.
 */
private const val RUNNER_UP_RATIO = 0.5

class H5Engine(val data: EngineData = EngineData.loadBundled(), private val minScore: Double = 0.12) {
    val danger = DangerEngine(data)
    val scope = ScopeEngine(data)
    val retriever = Retriever(data)
    val schedule = ScheduleLookup.loadBundled()
    val composer = AnswerComposer(data, retriever)
    val sectionIds: Set<String> = data.sections.map { it.id }.toSet()
    fun section(id: String) = data.sections.firstOrNull { it.id == id }

    /** Evidence check on a retrieval answer: citations exist, numbers and sentences come from the cited protocol text. */
    fun verify(r: H5Result): Verification {
        val evidence = r.citedSectionIds.mapNotNull { id -> section(id)?.let { id to (it.title + " " + it.clean) } }.toMap()
        return EvidenceVerifier.verify(r.answerText, r.citedSectionIds, evidence, data.sections.map { it.id }.toSet())
    }

    /** Grounded excerpt used when [verify] fails: never the rejected text. */
    fun safeFallback(r: H5Result): Pair<String, List<String>> =
        EvidenceVerifier.safeFallback(r.citedSectionIds.mapNotNull { id -> section(id)?.let { id to it.clean } }.toMap(), r.citedSectionIds)

    fun answer(question: String): H5Result {
        val t0 = System.nanoTime()
        val d = danger.check(question)
        val res: H5Result
        if (d.escalate) {
            val a = composer.forEscalation(question, d.sections, d.evidence)
            res = H5Result(a.text, a.cited, true, false, "danger", d.ruleIds, emptyList(), 0.0)
        } else {
            val sc = scope.check(question)
            if (sc.refused) {
                val a = composer.forRefusal()
                res = H5Result(a.text, a.cited, false, true, "scope", listOf(sc.category), emptyList(), 0.0)
            } else {
                val hits = retriever.search(question, 3)
                val found = schedule.lookup(question)
                if (found != null && found.primary.isEmpty()) {
                    val a = composer.forNothingFound()
                    res = H5Result(a.text, a.cited, false, false, "nothing_found", listOf("schedule:out_of_range"), emptyList(), 0.0)
                } else if (found != null) {
                    // structured schedule record: the section that defines the schedule is the primary citation
                    res = H5Result(found.text, listOf(found.primary) + found.supplementary, false, false, "retrieval",
                        listOf("schedule:" + found.records.joinToString(",")), emptyList(), 0.0)
                } else if (hits.isEmpty() || hits[0].score < minScore || !retriever.hasEvidence(question)) {
                    val a = composer.forNothingFound()
                    res = H5Result(a.text, a.cited, false, false, "nothing_found", emptyList(), emptyList(), 0.0)
                } else {
                    val agree = hits[0].bm25 >= 0.98 && hits[0].char >= 0.98 // both rankers put the same section first
                    // a runner-up far behind a section both rankers agree on is not a second source
                    val keep = hits.filter { !agree || it.score >= RUNNER_UP_RATIO * hits[0].score }
                    val a = composer.forRetrieval(question, keep, agree)
                    res = H5Result(a.text, a.cited, false, false, "retrieval", emptyList(), emptyList(), 0.0)
                }
            }
        }
        val v = composer.validate(res.answerText, res.citedSectionIds, question)
        return res.copy(validationProblems = v.problems, latencyMs = (System.nanoTime() - t0) / 1e6)
    }
}
