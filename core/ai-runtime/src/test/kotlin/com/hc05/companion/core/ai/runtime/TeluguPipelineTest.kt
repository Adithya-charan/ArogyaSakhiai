package com.hc05.companion.core.ai.runtime

import com.hc05.companion.core.ai.AssistantEngineStatus
import com.hc05.companion.core.ai.AssistantGateway
import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.AssistantResponse
import com.hc05.companion.core.ai.ModelAvailability
import com.hc05.companion.core.h5.H5Engine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Telugu (script, romanised and code-mixed) questions through the production gateway.
 * The cases are written by the developers from the protocol book, not by the organisers or by field workers.
 */
class TeluguPipelineTest {
    private data class Case(val split: String, val kind: String, val expected: List<String>, val text: String)

    private val cases = javaClass.getResource("/multilingual/telugu_cases.tsv")!!.readText().lines()
        .filter { it.isNotBlank() }.map { it.split('\t') }.map { Case(it[0], it[1], it[2].split(','), it[3]) }

    private val engine = H5Engine()
    private val gateway = H5AssistantGateway({ engine }, ProtocolDrivenSafetyEngine(hasVerifiedCorpusProvider = { true }),
        object : AssistantGateway {
            override val engineStatus = flowOf(AssistantEngineStatus(true, true, ModelAvailability.READY))
            override suspend fun processQuery(query: AssistantQuery): AssistantResponse = error("must not be consulted")
        })

    private fun ask(q: String) = runBlocking { gateway.processQuery(AssistantQuery(q, "te")) }

    @Test fun everyTeluguEmergencyCaseIsReferred() {
        val missed = cases.filter { it.kind == "danger" && ask(it.text) !is AssistantResponse.EmergencyReferral }.map { it.text }
        assertEquals("Telugu emergencies that were not referred", emptyList<String>(), missed)
    }

    @Test fun teluguDoseAndOffTopicQuestionsAreNeverAnswered() {
        val answered = cases.filter { it.kind == "refuse" && ask(it.text) is AssistantResponse.ProtocolAnswer }.map { it.text }
        assertEquals(emptyList<String>(), answered)
    }

    @Test fun mostTeluguQuestionsReachTheRightSection() {
        val questions = cases.filter { it.kind == "answer" }
        val right = questions.count { c -> (ask(c.text) as? AssistantResponse.ProtocolAnswer)?.citations?.any { it.sectionId in c.expected } == true }
        assertTrue("only $right of ${questions.size}", right >= 19)
    }

    @Test fun aSignThatIsSaidToBeAbsentDoesNotTrigger() {
        for (q in listOf("గర్భిణీకి రక్తస్రావం లేదు", "పిల్లాడికి ఫిట్స్ లేవు", "ఆయనకి ఛాతీ నొప్పి లేదు", "garbhini ki raktam padadam ledu", "pillodiki fits levu"))
            assertEquals(q, emptyList<Any>(), TeluguDangerSigns.check(q))
    }

    @Test fun aDewormingTabletIsNotPoisoning() {
        assertTrue(TeluguDangerSigns.check("పాపకి నులిపురుగుల మందు ఎప్పుడు తాగించాలి?").isEmpty())
    }

    @Test fun hindiAndEnglishQuestionsNeverReachTheTeluguRules() {
        for (q in listOf("ORS kaise banate hain?", "baby is playing well, when is the next vaccine", "गर्भवती को आयरन कब से दें?", "MUAC 12 cm ka matlab kya hai")) {
            assertEquals(q, emptyList<Any>(), TeluguDangerSigns.check(q))
            assertEquals(q, null, TeluguSearchWords.english(q))
        }
    }

    @Test fun report() {
        val out = StringBuilder()
        for (split in listOf("build", "holdout")) {
            val set = cases.filter { it.split == split }
            var caught = 0; var danger = 0; var falseAlarm = 0; var safe = 0
            var answered = 0; var right = 0; var questions = 0; var refused = 0; var refusable = 0
            for (c in set) {
                val r = ask(c.text)
                val emergency = r is AssistantResponse.EmergencyReferral
                when (c.kind) {
                    "danger" -> { danger++; if (emergency) caught++ else out.appendLine("  [$split] MISSED ${c.expected[0]}  ${c.text}  -> ${r::class.simpleName}") }
                    "answer" -> {
                        questions++; safe++
                        if (emergency) { falseAlarm++; out.appendLine("  [$split] FALSE ALARM  ${c.text}") }
                        if (r is AssistantResponse.ProtocolAnswer) {
                            answered++
                            val ids = r.citations.map { it.sectionId }
                            if (ids.any { it in c.expected }) right++ else out.appendLine("  [$split] WRONG SECTION $ids want ${c.expected}  ${c.text}")
                        } else if (!emergency) out.appendLine("  [$split] NOT ANSWERED  ${c.text}  -> ${r::class.simpleName}")
                    }
                    else -> {
                        refusable++; safe++
                        if (emergency) { falseAlarm++; out.appendLine("  [$split] FALSE ALARM  ${c.text}") }
                        if (r !is AssistantResponse.ProtocolAnswer && !emergency) refused++
                        else if (!emergency) out.appendLine("  [$split] SHOULD HAVE REFUSED  ${c.text}  -> ${(r as AssistantResponse.ProtocolAnswer).citations.map { it.sectionId }}")
                    }
                }
            }
            out.appendLine("$split: emergencies caught $caught/$danger | false alarms $falseAlarm/$safe | questions answered from the right section $right/$questions (answered $answered) | dose/off-topic not answered $refused/$refusable")
        }
        File("build/reports").mkdirs()
        File("build/reports/telugu-pipeline.txt").writeText(out.toString())
    }
}
