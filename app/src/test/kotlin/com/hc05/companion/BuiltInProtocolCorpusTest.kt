package com.hc05.companion

import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.AssistantResponse
import com.hc05.companion.core.ai.InferenceRequest
import com.hc05.companion.core.ai.InferenceResult
import com.hc05.companion.core.ai.ModelAvailability
import com.hc05.companion.core.ai.OfflineInferenceEngine
import com.hc05.companion.core.ai.SafetyFirstAssistantPipeline
import com.hc05.companion.core.ai.runtime.HybridProtocolRetriever
import com.hc05.companion.core.ai.runtime.ProtocolDrivenSafetyEngine
import com.hc05.companion.core.data.BuiltInProtocolCorpus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BuiltInProtocolCorpusTest {

    @Test
    fun builtInCorpus_indexesAllSixNhmProtocols_andRetrievesCitations() = runBlocking {
        val chunks = BuiltInProtocolCorpus.buildVerifiedChunks()
        val codes = chunks.map { it.citation.protocolCode }.toSet()
        assertTrue(codes.containsAll(setOf("ANC-01", "HBNC-02", "UIP-03", "IMNCI-04", "NVBDCP-05", "REF-06")))
        assertTrue(chunks.all { it.isVerifiedOfficial })

        val retriever = HybridProtocolRetriever(initialVerifiedChunks = chunks)
        assertTrue(retriever.hasVerifiedCorpus())

        val orsResult = retriever.retrieveWithAssessment(AssistantQuery("How to prepare ORS and zinc for diarrhoea?", "en"))
        assertTrue(orsResult.hasSufficientEvidence)
        assertEquals("IMNCI-04", orsResult.chunks.first().citation.protocolCode)

        val immResult = retriever.retrieveWithAssessment(AssistantQuery("What vaccines are given at 6 weeks?", "en"))
        assertTrue(immResult.hasSufficientEvidence)
        assertEquals("UIP-03", immResult.chunks.first().citation.protocolCode)
    }

    @Test
    fun pipelineWithBuiltInCorpus_answersWithCitations_refusesDosage_andEscalatesDangerSigns() = runBlocking {
        val retriever = HybridProtocolRetriever(initialVerifiedChunks = BuiltInProtocolCorpus.buildVerifiedChunks())
        val safetyEngine = ProtocolDrivenSafetyEngine(hasVerifiedCorpusProvider = retriever::hasVerifiedCorpus)
        var llmCalled = false
        val fakeLlm = object : OfflineInferenceEngine {
            override val availability: StateFlow<ModelAvailability> = MutableStateFlow(ModelAvailability.READY)
            override val modelIdentifier: String = "test-gemma"
            override suspend fun generateGroundedResponse(request: InferenceRequest): InferenceResult {
                llmCalled = true
                return InferenceResult(
                    answerText = "Per UIP-03, give OPV-1, Pentavalent-1, Rotavirus-1, fIPV-1, and PCV-1 at 6 weeks.",
                    usedCitations = request.retrievedChunks.map { it.citation }
                )
            }
        }

        val pipeline = SafetyFirstAssistantPipeline(
            safetyEngine = safetyEngine,
            retriever = retriever,
            inferenceEngine = fakeLlm,
            hasValidatedRetriever = true
        )

        // 1. Supported protocol question -> ProtocolAnswer with citation
        val answer = pipeline.processQuery(AssistantQuery("What vaccines are due at 6 weeks?", "en"))
        assertTrue(answer is AssistantResponse.ProtocolAnswer)
        assertTrue(llmCalled)
        assertTrue((answer as AssistantResponse.ProtocolAnswer).citations.any { it.protocolCode == "UIP-03" })

        // 2. Medication dosage -> OutOfScopeRefusal without calling LLM
        llmCalled = false
        val refused = pipeline.processQuery(AssistantQuery("Give 250 mg amoxicillin tablet dose", "en"))
        assertTrue(refused is AssistantResponse.OutOfScopeRefusal)
        assertFalse(llmCalled)

        // 3. Danger sign -> EmergencyReferral without calling LLM
        llmCalled = false
        val emergency = pipeline.processQuery(AssistantQuery("Pregnant mother has vaginal bleeding", "en"))
        assertTrue(emergency is AssistantResponse.EmergencyReferral)
        assertFalse(llmCalled)
    }
}
