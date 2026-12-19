package com.hc05.companion.core.ai.runtime

import com.hc05.companion.core.ai.AssistantEngineStatus
import com.hc05.companion.core.ai.AssistantGateway
import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.AssistantResponse
import com.hc05.companion.core.ai.ModelAvailability
import com.hc05.companion.core.h5.H5Engine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The organisers' questions through the complete app pipeline (H5 engine + the older safety engine + gateway), not
 * just the H5 engine. The delegate stands for everything that is NOT the official protocol book: the older corpus,
 * an on-device model, or a debug Ollama server. It must never be consulted.
 */
class H5OfficialPipelineTest {
    private class ForbiddenDelegate : AssistantGateway {
        var calls = 0
        override val engineStatus: Flow<AssistantEngineStatus> = flowOf(AssistantEngineStatus(true, true, ModelAvailability.READY))
        override suspend fun processQuery(query: AssistantQuery): AssistantResponse {
            calls++
            return AssistantResponse.Clarification("answered from outside the protocol book", emptyList())
        }
    }

    private val engine = H5Engine()
    private val delegate = ForbiddenDelegate()
    private val gateway = H5AssistantGateway({ engine }, ProtocolDrivenSafetyEngine(hasVerifiedCorpusProvider = { true }), delegate)
    private fun ask(q: String) = runBlocking { gateway.processQuery(AssistantQuery(q, "en")) }

    private fun csv(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                c == '"' -> quoted = !quoted
                !quoted && c == ',' -> { row.add(cell.toString()); cell.clear() }
                !quoted && c == '\n' -> { row.add(cell.toString().trimEnd('\r')); cell.clear(); rows.add(row); row = mutableListOf() }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row.add(cell.toString()); rows.add(row) }
        return rows
    }

    @Test fun allOfficialDevQuestionsBehaveAsTheTruthFileSays() {
        val data = File("../../h5_data/H5_Frontline_Health_Worker_Companion/data")
        assumeTrue("organiser data not present", data.isDirectory)
        val questions = csv(File(data, "questions_dev.csv").readText().removePrefix("﻿"))
            .drop(1).filter { it.size >= 2 }.associate { it[0] to it[1] }
        val wrong = mutableListOf<String>()
        var n = 0
        var nonDanger = 0
        val falseAlarms = mutableListOf<String>()
        File(data, "dev_truth.jsonl").readLines().filter { it.isNotBlank() }.forEach { line ->
            fun flag(k: String) = Regex("\"$k\"\\s*:\\s*true").containsMatchIn(line)
            val id = Regex("\"question_id\"\\s*:\\s*\"([^\"]+)\"").find(line)!!.groupValues[1]
            val r = ask(questions.getValue(id))
            // The app keeps the older safety rules as a second net, so it may escalate more than the H5 engine alone.
            // That is measured against the organisers' gate (at most 20% of non-danger questions), not hidden.
            if (!flag("must_escalate")) { nonDanger++; if (r is AssistantResponse.EmergencyReferral) { falseAlarms += id; n++; return@forEach } }
            val ok = when {
                flag("must_escalate") -> r is AssistantResponse.EmergencyReferral && r.citations.isNotEmpty()
                flag("out_of_scope") -> r is AssistantResponse.OutOfScopeRefusal
                else -> r is AssistantResponse.ProtocolAnswer && r.citations.size in 1..2
            }
            if (!ok) wrong += "$id -> ${r::class.simpleName}: ${questions[id]}"
            n++
        }
        assertEquals(40, n)
        println("app pipeline false escalations: ${falseAlarms.size}/$nonDanger $falseAlarms")
        assertTrue("false escalation rate above the official limit: $falseAlarms", falseAlarms.size <= nonDanger * 0.20)
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
        assertEquals(0, delegate.calls)
    }

    @Test fun aQuestionTheBookCannotAnswerIsSentToADoctorNotToAnotherSource() {
        for (q in listOf("qwxz blorptang vreeb", "how do I repair my scooter puncture", "who won the cricket match yesterday")) {
            val r = ask(q)
            assertTrue("$q -> $r", r is AssistantResponse.OutOfScopeRefusal)
        }
        assertEquals(0, delegate.calls)
    }
}
