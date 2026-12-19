package com.hc05.companion.core.h5

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Kotlin engine must give the same decisions as the Python reference engine that produced the submission. */
class ParityTest {
    private val engine by lazy { H5Engine() }

    private fun golden(): List<Map<String, Any?>> {
        // the full file (with the official test questions) is local-only; the published subset is our own authored cases
        val stream = javaClass.getResourceAsStream("/h5/golden_answers_full.json") ?: javaClass.getResourceAsStream("/h5/golden_answers.json")!!
        val text = stream.use { String(it.readBytes(), Charsets.UTF_8) }
        return MiniJson(text).parse().asList().map { it.asMap() }
    }

    @Test fun everyPatternCompiles() {
        val d = EngineData.loadBundled()
        d.concepts.values.forEach { pyRegex(it) }
        d.population.values.forEach { pyRegex(it) }
        d.scopeCategories.values.forEach { pyRegex(it) }
        assertEquals(107, d.sections.size)
    }

    @Test fun decisionsCitationsAndTextMatchPython() {
        val g = golden()
        var decisionDiff = 0; var citeDiff = 0; var textDiff = 0
        val examples = ArrayList<String>()
        for (c in g) {
            val r = engine.answer(c["q"] as String)
            if (r.escalate != c["escalate"] || r.refused != c["refused"]) { decisionDiff++; examples.add("DECISION ${c["q"]}") }
            else if (r.citedSectionIds != c["cited"].asStrings()) { citeDiff++; examples.add("CITE ${c["q"]} ${r.citedSectionIds} vs ${c["cited"]}") }
            else if (r.answerText != c["answer"]) textDiff++
        }
        println("golden=${g.size} decisionDiff=$decisionDiff citeDiff=$citeDiff textDiff=$textDiff")
        examples.take(15).forEach(::println)
        assertEquals("escalate/refuse decisions differ from Python", 0, decisionDiff)
        assertEquals("citations differ from Python", 0, citeDiff)
        assertTrue("answer text differs for $textDiff questions", textDiff == 0)
    }

    /** The verifier now guards every retrieval answer in the app: it must not reject the book's own good answers. */
    @Test fun verifierAcceptsEveryRetrievalAnswerAndRejectsInventedText() {
        var checked = 0; val rejected = ArrayList<String>()
        for (c in golden()) {
            if (c["escalate"] == true || c["refused"] == true || c["stage"] != "retrieval") continue
            val r = engine.answer(c["q"] as String); checked++
            val v = engine.verify(r)
            if (!v.verified) rejected += "${c["q"]} -> ${v.problems}"
        }
        println("verifier checked=$checked rejected=${rejected.size}"); rejected.take(5).forEach(::println)
        assertTrue("checked only $checked", checked > 100)
        assertEquals("good answers rejected: $rejected", 0, rejected.size)
        val real = engine.answer("how many ANC visits should a pregnant woman have")
        if (real.stage == "retrieval") {
            assertFalse(engine.verify(real.copy(answerText = real.answerText + " Give 500 mg paracetamol every 4 hours for 12 days.")).verified)
            assertFalse(engine.verify(real.copy(citedSectionIds = listOf("ZZZ-9.9"))).verified)
        }
    }
}
