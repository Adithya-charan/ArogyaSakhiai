package com.hc05.companion.core.ai.runtime

import com.hc05.companion.core.ai.AssistantEngineStatus
import com.hc05.companion.core.ai.AssistantGateway
import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.AssistantResponse
import com.hc05.companion.core.ai.ClinicalSafetyEngine
import com.hc05.companion.core.ai.ModelAvailability
import com.hc05.companion.core.ai.SafetyPreCheckResult
import com.hc05.companion.core.h5.H5Engine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class H5AssistantGatewayTest {
    private class SafeEngine : ClinicalSafetyEngine {
        override suspend fun evaluatePreInference(query: AssistantQuery): SafetyPreCheckResult = SafetyPreCheckResult.SafeToProceed
    }

    private class CountingDelegate : AssistantGateway {
        var calls = 0
        override val engineStatus: Flow<AssistantEngineStatus> = flowOf(AssistantEngineStatus(true, true, ModelAvailability.READY))
        override suspend fun processQuery(query: AssistantQuery): AssistantResponse {
            calls++
            return AssistantResponse.Clarification("delegate", emptyList())
        }
    }

    private val engine = H5Engine()
    private fun ask(text: String, d: CountingDelegate = CountingDelegate()) =
        runBlocking { H5AssistantGateway({ engine }, SafeEngine(), d).processQuery(AssistantQuery(text, "en")) }

    @Test fun dangerSignIsEmergencyEvenWhenTheOlderSafetyEngineSaysSafeAndNoModelIsConsulted() {
        val d = CountingDelegate()
        val r = ask("2 saal ke bachche ko jhatke aa rahe hain", d)
        assertTrue(r is AssistantResponse.EmergencyReferral)
        r as AssistantResponse.EmergencyReferral
        assertTrue(r.immediateInstruction.startsWith("REFER IMMEDIATELY"))
        assertTrue(r.citations.isNotEmpty() && r.citations.all { it.sectionId.startsWith("ESC-") })
        assertEquals("the delegate (and any model behind it) must not be called", 0, d.calls)
    }

    @Test fun medicineDoseQuestionIsRefusedNotEscalated() {
        val d = CountingDelegate()
        val r = ask("bachche ko paracetamol kitni deni hai", d)
        assertTrue(r is AssistantResponse.OutOfScopeRefusal)
        assertEquals(0, d.calls)
    }

    @Test fun protocolQuestionGetsAGroundedAnswerWithAtMostTwoLeafCitations() {
        val r = ask("ORS kaise banate hai kitne paani me ek packet")
        assertTrue(r is AssistantResponse.ProtocolAnswer)
        r as AssistantResponse.ProtocolAnswer
        assertTrue(r.answerText.length <= 400)
        assertTrue(r.citations.size in 1..2)
        assertTrue(r.citations.all { Regex("[A-Z]{2,4}-\\d+\\.\\d+").matches(it.sectionId) })
        assertFalse(r.mentionsDangerSign)
    }
}
