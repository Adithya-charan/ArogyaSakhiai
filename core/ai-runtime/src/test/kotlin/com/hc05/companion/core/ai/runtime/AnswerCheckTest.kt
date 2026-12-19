package com.hc05.companion.core.ai.runtime

import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.AssistantResponse
import com.hc05.companion.core.ai.InferenceRequest
import com.hc05.companion.core.ai.InferenceResult
import com.hc05.companion.core.ai.ModelAvailability
import com.hc05.companion.core.ai.OfflineInferenceEngine
import com.hc05.companion.core.ai.ProtocolCitation
import com.hc05.companion.core.ai.ProtocolRetriever
import com.hc05.companion.core.ai.RetrievalAssessment
import com.hc05.companion.core.ai.RetrievedProtocolChunk
import com.hc05.companion.core.ai.SafetyFirstAssistantPipeline
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The checks that run after a model has written an answer. */
class AnswerCheckTest {

    private val citation = ProtocolCitation(
        protocolId = "proto_test",
        protocolCode = "TST-01",
        sectionTitle = "Visit schedule",
        excerpt = "Home visits are on days 1, 3 and 7.",
        sourceLabel = "Test text"
    )

    private fun pipeline(answer: String, cited: Boolean) = SafetyFirstAssistantPipeline(
        safetyEngine = ProtocolDrivenSafetyEngine(hasVerifiedCorpusProvider = { true }),
        retriever = object : ProtocolRetriever {
            override suspend fun retrieveRelevantChunks(query: AssistantQuery, maxResults: Int) =
                listOf(RetrievedProtocolChunk(citation, 1f))

            override suspend fun retrieveWithAssessment(query: AssistantQuery, maxResults: Int) =
                RetrievalAssessment(
                    chunks = retrieveRelevantChunks(query, maxResults),
                    hasSufficientEvidence = true
                )
        },
        inferenceEngine = object : OfflineInferenceEngine {
            override val availability: StateFlow<ModelAvailability> =
                MutableStateFlow(ModelAvailability.READY)
            override val modelIdentifier: String = "test"

            override suspend fun generateGroundedResponse(request: InferenceRequest) =
                InferenceResult(
                    answerText = answer,
                    usedCitations = if (cited) listOf(citation) else emptyList()
                )
        },
        protocolTextFallback = true
    )

    private suspend fun ask(answer: String, cited: Boolean): AssistantResponse.ProtocolAnswer =
        pipeline(answer, cited).processQuery(
            AssistantQuery(rawText = "when are the home visits", languageCode = "en")
        ) as AssistantResponse.ProtocolAnswer

    @Test
    fun rejectedModelAnswer_showsTheProtocolTextInstead() = runBlocking {
        val reply = ask("Something the validator threw away.", cited = false)
        assertEquals(citation.excerpt, reply.answerText)
        assertEquals(listOf(citation), reply.citations)
        assertTrue(reply.fromProtocolTextOnly)
    }

    @Test
    fun answerThatNamesADangerSign_isFlagged() = runBlocking {
        assertTrue(ask("Refer at once if there is heavy bleeding.", cited = true).mentionsDangerSign)
        assertFalse(ask("Home visits are on days 1, 3 and 7.", cited = true).mentionsDangerSign)
    }
}
