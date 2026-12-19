package com.hc05.companion

import androidx.test.platform.app.InstrumentationRegistry
import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.AssistantResponse
import com.hc05.companion.core.ai.SafetyPreCheckResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The production wiring (Hc05Application.container) answers through the H5 engine, with no model installed. */
class H5GatewayOnDeviceTest {
    private val container get() = (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Hc05Application).container

    private fun ask(q: String) = runBlocking { container.assistantGateway.processQuery(AssistantQuery(q, "en")) }

    @Test fun dangerSignGoesToEmergencyReferralWithEscCitation() {
        val r = ask("2 saal ke bachche ko jhatke aa rahe hain")
        assertTrue(r.toString(), r is AssistantResponse.EmergencyReferral)
        r as AssistantResponse.EmergencyReferral
        assertTrue(r.immediateInstruction.startsWith("REFER IMMEDIATELY"))
        assertTrue(r.citations.all { it.sectionId.startsWith("ESC-") } && r.citations.isNotEmpty())
    }

    @Test fun medicineDoseIsRefusedAndAProtocolQuestionIsAnsweredWithCitations() {
        assertTrue(ask("bachche ko paracetamol kitni deni hai") is AssistantResponse.OutOfScopeRefusal)
        val a = ask("MUAC 11.8 hai to kaunsi category hai")
        assertTrue(a.toString(), a is AssistantResponse.ProtocolAnswer)
        a as AssistantResponse.ProtocolAnswer
        assertTrue(a.citations.size in 1..2 && a.answerText.length <= 400)
    }

    @Test fun vaaniAndAskShareTheSameDangerCheck() {
        val s = runBlocking { container.unifiedSafetyEngine.evaluatePreInference(AssistantQuery("2 year old child is not able to drink or breastfeed", "en")) }
        assertTrue(s.toString(), s is SafetyPreCheckResult.EmergencyEscalation)
        assertEquals("ESC-5.1", (s as SafetyPreCheckResult.EmergencyEscalation).matchedProtocolId)
    }
}
