package com.hc05.companion.core.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/**
 * Deterministic safety engine contract.
 * Implementations MUST inspect queries for obstetric, neonatal, paediatric, and general
 * clinical red flags BEFORE any RAG retrieval or LLM inference runs.
 */
interface ClinicalSafetyEngine {
    suspend fun evaluatePreInference(query: AssistantQuery): SafetyPreCheckResult
}

/**
 * Offline RAG retriever contract over bundled NHM protocols and user-imported text guides.
 */
interface ProtocolRetriever {
    suspend fun retrieveRelevantChunks(
        query: AssistantQuery,
        maxResults: Int = 3
    ): List<RetrievedProtocolChunk>

    suspend fun retrieveWithAssessment(
        query: AssistantQuery,
        maxResults: Int = 3
    ): RetrievalAssessment {
        val chunks = retrieveRelevantChunks(query, maxResults)
        return RetrievalAssessment(
            chunks = chunks,
            hasSufficientEvidence = chunks.isNotEmpty(),
            failureReason = if (chunks.isEmpty()) "No matching verified protocol sections found." else null
        )
    }
}

/**
 * On-device local LLM / SLM inference engine contract (e.g. llama.cpp, LiteRT, MediaPipe).
 */
interface OfflineInferenceEngine {
    val availability: StateFlow<ModelAvailability>
    val modelIdentifier: String?

    suspend fun generateGroundedResponse(request: InferenceRequest): InferenceResult

    fun generateGroundedResponseStreaming(request: InferenceRequest): Flow<InferenceStreamEvent> = flow {
        emit(InferenceStreamEvent.Completed(generateGroundedResponse(request)))
    }
}

/**
 * Single façade consumed by the presentation layer (`AssistantViewModel`), isolating
 * UI and Room storage from AI/RAG implementation details.
 */
interface AssistantGateway {
    val engineStatus: Flow<AssistantEngineStatus>

    suspend fun processQuery(query: AssistantQuery): AssistantResponse

    fun processQueryStreaming(query: AssistantQuery): Flow<AssistantStreamEvent> = flow {
        emit(AssistantStreamEvent.FinalResponse(processQuery(query)))
    }
}

/**
 * Production orchestration pipeline enforcing deterministic safety checks prior to
 * retrieval and local model inference.
 *
 * The AI/RAG integrator can instantiate this class directly once [ClinicalSafetyEngine],
 * [ProtocolRetriever], and [OfflineInferenceEngine] implementations are ready.
 */
class SafetyFirstAssistantPipeline(
    private val safetyEngine: ClinicalSafetyEngine,
    private val retriever: ProtocolRetriever,
    private val inferenceEngine: OfflineInferenceEngine,
    private val hasValidatedRetriever: Boolean = true,
    private val defaultOutOfScopeGuidance: String = "Consult the offline Protocol Library or PHC Medical Officer.",
    private val isNonClinicalAppQuery: (AssistantQuery) -> Boolean = { false },
    /** Lite mode: show the matching protocol text when no model can write an answer. */
    private val protocolTextFallback: Boolean = false,
    /** Battery saver: true skips the model even when it is ready. */
    private val isModelPaused: () -> Boolean = { false }
) : AssistantGateway {

    override val engineStatus: Flow<AssistantEngineStatus> =
        inferenceEngine.availability.map { availability ->
            AssistantEngineStatus(
                safetyEngineConnected = true,
                retrieverConnected = hasValidatedRetriever,
                modelAvailability = availability,
                modelIdentifier = inferenceEngine.modelIdentifier
            )
        }

    override suspend fun processQuery(query: AssistantQuery): AssistantResponse {
        preCheckOrNull(query)?.let { return it }

        val availability = inferenceEngine.availability.value
        if (protocolTextFallback && (availability != ModelAvailability.READY || isModelPaused())) {
            return protocolTextResponse(query)
        }
        if (availability != ModelAvailability.READY) {
            return engineUnavailableResponse(availability)
        }

        return try {
            val assessment = if (hasValidatedRetriever) {
                retriever.retrieveWithAssessment(query)
            } else {
                RetrievalAssessment(chunks = emptyList(), hasSufficientEvidence = false)
            }
            if (hasValidatedRetriever && (!assessment.hasSufficientEvidence || assessment.chunks.isEmpty()) &&
                !isNonClinicalAppQuery(query)
            ) {
                return AssistantResponse.OutOfScopeRefusal(
                    reason = assessment.failureReason ?: "Insufficient verified protocol evidence for this clinical question.",
                    guidance = defaultOutOfScopeGuidance
                )
            }
            val result = inferenceEngine.generateGroundedResponse(
                InferenceRequest(query = query, retrievedChunks = assessment.chunks)
            )
            checkedAnswer(query, result, assessment)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            engineUnavailableResponse(inferenceEngine.availability.value, t.message)
        }
    }

    override fun processQueryStreaming(query: AssistantQuery): Flow<AssistantStreamEvent> = flow {
        preCheckOrNull(query)?.let {
            emit(AssistantStreamEvent.FinalResponse(it))
            return@flow
        }

        val availability = inferenceEngine.availability.value
        if (protocolTextFallback && (availability != ModelAvailability.READY || isModelPaused())) {
            emit(AssistantStreamEvent.FinalResponse(protocolTextResponse(query)))
            return@flow
        }
        if (availability != ModelAvailability.READY) {
            emit(AssistantStreamEvent.FinalResponse(engineUnavailableResponse(availability)))
            return@flow
        }

        try {
            val assessment = if (hasValidatedRetriever) {
                retriever.retrieveWithAssessment(query)
            } else {
                RetrievalAssessment(chunks = emptyList(), hasSufficientEvidence = false)
            }
            if (hasValidatedRetriever && (!assessment.hasSufficientEvidence || assessment.chunks.isEmpty()) &&
                !isNonClinicalAppQuery(query)
            ) {
                emit(
                    AssistantStreamEvent.FinalResponse(
                        AssistantResponse.OutOfScopeRefusal(
                            reason = assessment.failureReason ?: "Insufficient verified protocol evidence for this clinical question.",
                            guidance = defaultOutOfScopeGuidance
                        )
                    )
                )
                return@flow
            }
            inferenceEngine.generateGroundedResponseStreaming(
                InferenceRequest(query = query, retrievedChunks = assessment.chunks)
            ).collect { event ->
                when (event) {
                    is InferenceStreamEvent.PartialText -> {
                        emit(AssistantStreamEvent.PartialAnswer(event.accumulatedText))
                    }
                    is InferenceStreamEvent.Completed -> {
                        emit(
                            AssistantStreamEvent.FinalResponse(
                                checkedAnswer(query, event.result, assessment)
                            )
                        )
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            emit(
                AssistantStreamEvent.FinalResponse(
                    engineUnavailableResponse(inferenceEngine.availability.value, t.message)
                )
            )
        }
    }

    private suspend fun preCheckOrNull(query: AssistantQuery): AssistantResponse? {
        return when (val preCheck = safetyEngine.evaluatePreInference(query)) {
            is SafetyPreCheckResult.EmergencyEscalation -> AssistantResponse.EmergencyReferral(
                headline = preCheck.escalationSummary,
                dangerSigns = preCheck.dangerSigns,
                immediateInstruction = preCheck.immediateActionInstruction,
                citations = preCheck.citations,
                suggestedProtocolId = preCheck.matchedProtocolId
            )
            is SafetyPreCheckResult.OutOfScope -> AssistantResponse.OutOfScopeRefusal(
                reason = preCheck.reason,
                guidance = preCheck.guidance ?: defaultOutOfScopeGuidance,
                suggestedProtocolId = preCheck.suggestedProtocolId,
                category = preCheck.category
            )
            is SafetyPreCheckResult.ClarificationNeeded -> AssistantResponse.Clarification(
                question = preCheck.prompt,
                options = preCheck.suggestedOptions
            )
            SafetyPreCheckResult.SafeToProceed -> null
        }
    }

    private suspend fun protocolTextResponse(query: AssistantQuery): AssistantResponse {
        val assessment = retriever.retrieveWithAssessment(query)
        val best = assessment.chunks.firstOrNull()
        if (!assessment.hasSufficientEvidence || best == null) {
            return AssistantResponse.OutOfScopeRefusal(
                reason = assessment.failureReason ?: "This isn't in the protocol book.",
                guidance = defaultOutOfScopeGuidance
            )
        }
        return protocolText(query, best)
    }

    private suspend fun protocolText(
        query: AssistantQuery,
        chunk: RetrievedProtocolChunk
    ): AssistantResponse.ProtocolAnswer = AssistantResponse.ProtocolAnswer(
        answerText = chunk.citation.excerpt,
        citations = listOf(chunk.citation),
        fromProtocolTextOnly = true,
        mentionsDangerSign = namesDangerSign(chunk.citation.excerpt, query.languageCode)
    )

    /**
     * Checks a model answer after it is written. The engines return no citations when they reject
     * an answer (made-up dose, source or diagnosis); the protocol text is shown instead.
     */
    private suspend fun checkedAnswer(
        query: AssistantQuery,
        result: InferenceResult,
        assessment: RetrievalAssessment
    ): AssistantResponse.ProtocolAnswer {
        val best = assessment.chunks.firstOrNull()
        if (protocolTextFallback && best != null && result.usedCitations.isEmpty()) {
            return protocolText(query, best)
        }
        return AssistantResponse.ProtocolAnswer(
            answerText = result.answerText,
            citations = result.usedCitations,
            clinicalNotice = result.confidenceNote,
            mentionsDangerSign = namesDangerSign(result.answerText, query.languageCode)
        )
    }

    private suspend fun namesDangerSign(text: String, languageCode: String): Boolean =
        safetyEngine.evaluatePreInference(AssistantQuery(rawText = text, languageCode = languageCode)) is
            SafetyPreCheckResult.EmergencyEscalation

    private fun engineUnavailableResponse(
        availability: ModelAvailability,
        errorMessage: String? = null
    ): AssistantResponse.EngineUnavailable = AssistantResponse.EngineUnavailable(
        status = AssistantEngineStatus(
            safetyEngineConnected = true,
            retrieverConnected = hasValidatedRetriever,
            modelAvailability = availability,
            modelIdentifier = inferenceEngine.modelIdentifier
        ),
        errorMessage = errorMessage
    )
}

/**
 * Default offline stub active while AI, RAG, and deterministic safety engines are not yet attached.
 * Never generates fake medical advice or fabricated protocol citations.
 */
class UnconnectedAssistantGateway(
    private val protocolMatcher: (String) -> String?
) : AssistantGateway {

    private val _engineStatus = MutableStateFlow(
        AssistantEngineStatus(
            safetyEngineConnected = false,
            retrieverConnected = false,
            modelAvailability = ModelAvailability.UNAVAILABLE,
            modelIdentifier = null
        )
    )
    override val engineStatus: Flow<AssistantEngineStatus> = _engineStatus.asStateFlow()

    override suspend fun processQuery(query: AssistantQuery): AssistantResponse {
        val status = _engineStatus.value
        return AssistantResponse.EngineUnavailable(
            status = status,
            suggestedProtocolId = protocolMatcher(query.rawText)
        )
    }
}
