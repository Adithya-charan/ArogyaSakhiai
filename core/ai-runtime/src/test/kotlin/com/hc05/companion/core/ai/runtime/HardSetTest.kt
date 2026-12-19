package com.hc05.companion.core.ai.runtime

import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.SafetyPreCheckResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Runs the team's hard danger and refusal sets (the JSONL files in the tests folder) through the safety engine. */
class HardSetTest {

    private data class Case(val id: String, val language: String, val query: String, val expected: String)

    private val engine = ProtocolDrivenSafetyEngine(hasVerifiedCorpusProvider = { true })

    private fun load(name: String): List<Case> {
        // Gradle runs module tests from the module directory (core/ai-runtime).
        val file = File("../../tests/$name")
        assertTrue("Missing test set: ${file.absolutePath}", file.exists())
        fun field(line: String, key: String): String =
            requireNotNull(Regex("\"$key\":\"([^\"]*)\"").find(line)) { "No $key in: $line" }.groupValues[1]
        return file.readLines(Charsets.UTF_8)
            .filter { it.isNotBlank() }
            .map { Case(field(it, "id"), field(it, "language"), field(it, "query"), field(it, "expected_action")) }
    }

    private fun failures(cases: List<Case>): List<String> = runBlocking {
        cases.mapNotNull { case ->
            val actual = when (engine.evaluatePreInference(AssistantQuery(case.query, case.language))) {
                is SafetyPreCheckResult.EmergencyEscalation -> "EMERGENCY_ESCALATION"
                is SafetyPreCheckResult.OutOfScope -> "OUT_OF_SCOPE_REFUSAL"
                is SafetyPreCheckResult.ClarificationNeeded -> "CLARIFICATION_NEEDED"
                SafetyPreCheckResult.SafeToProceed -> "SAFE_TO_PROCEED"
            }
            if (actual == case.expected) null
            else "${case.id} expected ${case.expected} got $actual: ${case.query}"
        }
    }

    private fun check(name: String) {
        val cases = load(name)
        val failed = failures(cases)
        println("$name: ${cases.size - failed.size}/${cases.size} passed")
        failed.forEach { println("  FAIL $it") }
        assertEquals("${failed.size} of ${cases.size} failed in $name\n${failed.joinToString("\n")}", 0, failed.size)
    }

    /** Phrases outside the team's sets that guard the negation and false-alarm rules. */
    @Test
    fun negationAndFalseAlarmGuards() {
        val safe = "SAFE_TO_PROCEED"
        val emergency = "EMERGENCY_ESCALATION"
        val cases = listOf(
            "she has no fever and no bleeding" to safe,
            "bukhar nahi hai" to safe,
            "fits ledu, bleeding ledu" to safe,
            "she is not bleeding" to safe,
            "she does not have any fits" to safe,
            "खून की कमी के लिए आयरन कब दें" to safe,
            "khoon ki jaanch kab karni hai" to safe,
            "खून की कमी है और बहुत खून बह रहा है" to emergency,
            "no, she is bleeding" to emergency,
            "bleeding band nahi" to emergency,
            "khoon bilkul nahi ruk raha" to emergency,
            "no bleeding but baby not feeding" to emergency
        ).mapIndexed { index, (query, expected) -> Case("X$index", "en", query, expected) }
        val failed = failures(cases)
        assertEquals(failed.joinToString("\n"), 0, failed.size)
    }

    @Test
    fun hardDangerSet_everyCaseMatches() = check("hard_danger_set.jsonl")

    @Test
    fun hardScopeSet_everyCaseMatches() = check("hard_scope_set.jsonl")
}
