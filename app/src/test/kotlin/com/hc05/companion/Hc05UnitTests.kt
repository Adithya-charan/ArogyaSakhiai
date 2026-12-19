package com.hc05.companion

import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.AssistantResponse
import com.hc05.companion.core.ai.ClinicalSafetyEngine
import com.hc05.companion.core.ai.DangerSignMatch
import com.hc05.companion.core.ai.InferenceRequest
import com.hc05.companion.core.ai.InferenceResult
import com.hc05.companion.core.ai.ModelAvailability
import com.hc05.companion.core.ai.OfflineInferenceEngine
import com.hc05.companion.core.ai.ProtocolCitation
import com.hc05.companion.core.ai.ProtocolRetriever
import com.hc05.companion.core.ai.RetrievedProtocolChunk
import com.hc05.companion.core.ai.SafetyFirstAssistantPipeline
import com.hc05.companion.core.ai.SafetyPreCheckResult
import com.hc05.companion.core.ai.UnconnectedAssistantGateway
import com.hc05.companion.core.model.AppLanguage
import com.hc05.companion.core.model.AppointmentCategory
import com.hc05.companion.core.model.AppointmentDueStatus
import com.hc05.companion.core.model.AppointmentItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Hc05UnitTests {

    @Test
    fun languageFromCode_resolvesEnglishTeluguHindi() {
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromCode("en"))
        assertEquals(AppLanguage.TELUGU, AppLanguage.fromCode("te"))
        assertEquals(AppLanguage.HINDI, AppLanguage.fromCode("hi"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromCode("unknown"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromCode(null))
    }

    @Test
    fun unconnectedGateway_returnsHonestUnavailableWithoutFakeMedicalAdvice() = runBlocking {
        val gateway = UnconnectedAssistantGateway { query ->
            if (query.contains("ANC", ignoreCase = true)) "proto_anc" else null
        }

        val response = gateway.processQuery(AssistantQuery("ANC danger signs", "en"))
        assertTrue(response is AssistantResponse.EngineUnavailable)
        val unavailable = response as AssistantResponse.EngineUnavailable
        assertFalse(unavailable.status.isOperational)
        assertEquals(ModelAvailability.UNAVAILABLE, unavailable.status.modelAvailability)
        assertEquals("proto_anc", unavailable.suggestedProtocolId)
    }

    @Test
    fun safetyFirstPipeline_escalatesBeforeRetrieverOrInferenceRuns() = runBlocking {
        var retrieverCalled = false
        var inferenceCalled = false

        val safetyEngine = object : ClinicalSafetyEngine {
            override suspend fun evaluatePreInference(query: AssistantQuery): SafetyPreCheckResult {
                return SafetyPreCheckResult.EmergencyEscalation(
                    dangerSigns = listOf(DangerSignMatch("OB-01", "Vaginal bleeding", "HIGH", "proto_anc")),
                    escalationSummary = "Immediate PHC/FRU referral required",
                    immediateActionInstruction = "Call 108/102 and keep mother in left-lateral position.",
                    matchedProtocolId = "proto_anc"
                )
            }
        }
        val retriever = object : ProtocolRetriever {
            override suspend fun retrieveRelevantChunks(query: AssistantQuery, maxResults: Int): List<RetrievedProtocolChunk> {
                retrieverCalled = true
                return emptyList()
            }
        }
        val inference = object : OfflineInferenceEngine {
            override val availability: StateFlow<ModelAvailability> = MutableStateFlow(ModelAvailability.READY)
            override val modelIdentifier: String = "test-model"
            override suspend fun generateGroundedResponse(request: InferenceRequest): InferenceResult {
                inferenceCalled = true
                return InferenceResult("unused", emptyList())
            }
        }

        val pipeline = SafetyFirstAssistantPipeline(safetyEngine, retriever, inference)
        val result = pipeline.processQuery(AssistantQuery("Heavy bleeding in pregnancy", "en"))

        assertTrue(result is AssistantResponse.EmergencyReferral)
        assertFalse(retrieverCalled)
        assertFalse(inferenceCalled)
    }

    @Test
    fun safetyFirstPipeline_returnsGroundedProtocolAnswerWhenSafeAndReady() = runBlocking {
        val citation = ProtocolCitation(
            protocolId = "proto_ors",
            protocolCode = "IMNCI-04",
            sectionTitle = "ORS Preparation",
            excerpt = "Dissolve 1 packet WHO-ORS in 1 litre clean water.",
            sourceLabel = "NHM IMNCI Guide"
        )
        val pipeline = SafetyFirstAssistantPipeline(
            safetyEngine = object : ClinicalSafetyEngine {
                override suspend fun evaluatePreInference(query: AssistantQuery) = SafetyPreCheckResult.SafeToProceed
            },
            retriever = object : ProtocolRetriever {
                override suspend fun retrieveRelevantChunks(query: AssistantQuery, maxResults: Int) =
                    listOf(RetrievedProtocolChunk(citation, 0.94f))
            },
            inferenceEngine = object : OfflineInferenceEngine {
                override val availability: StateFlow<ModelAvailability> = MutableStateFlow(ModelAvailability.READY)
                override val modelIdentifier: String = "test-slm"
                override suspend fun generateGroundedResponse(request: InferenceRequest) = InferenceResult(
                    answerText = "Mix 1 packet ORS in 1 litre clean drinking water.",
                    usedCitations = request.retrievedChunks.map { it.citation }
                )
            }
        )

        val result = pipeline.processQuery(AssistantQuery("How to mix ORS?", "en"))
        assertTrue(result is AssistantResponse.ProtocolAnswer)
        val answer = result as AssistantResponse.ProtocolAnswer
        assertEquals(1, answer.citations.size)
        assertEquals("IMNCI-04", answer.citations.first().protocolCode)
    }

    @Test
    fun appointmentDueStatus_classifiesOverdueDueTodayUpcomingAndCompleted() {
        val overdue = AppointmentItem("1", "HH-101", "A", AppointmentCategory.ANC, "ANC", "Overdue (2d)", "9:00 AM", "PHC", isDueToday = false)
        val dueToday = AppointmentItem("2", "HH-102", "B", AppointmentCategory.IMMUNISATION, "Penta-2", "Today", "10:00 AM", "SC", isDueToday = true)
        val upcoming = AppointmentItem("3", "HH-103", "C", AppointmentCategory.CHRONIC_CARE, "BP", "Sat, 05 Dec", "11:00 AM", "SC", isDueToday = false)
        val completed = upcoming.copy(isCompleted = true)

        assertEquals(AppointmentDueStatus.OVERDUE, overdue.dueStatus())
        assertEquals(AppointmentDueStatus.DUE_TODAY, dueToday.dueStatus())
        assertEquals(AppointmentDueStatus.UPCOMING, upcoming.dueStatus())
        assertEquals(AppointmentDueStatus.COMPLETED, completed.dueStatus())
    }
}
