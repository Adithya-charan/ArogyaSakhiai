package com.hc05.companion.core.ai

/**
 * Pure Kotlin contracts for offline clinical AI, RAG retrieval, protocol citations,
 * and deterministic pre-inference safety escalation.
 *
 * This module has zero dependencies on Jetpack Compose, Android Context, or Room.
 */

enum class ModelAvailability {
    UNAVAILABLE,
    INITIALIZING,
    READY,
    ERROR
}

data class AssistantEngineStatus(
    val safetyEngineConnected: Boolean,
    val retrieverConnected: Boolean,
    val modelAvailability: ModelAvailability,
    val modelIdentifier: String? = null
) {
    val isOperational: Boolean
        get() = safetyEngineConnected && modelAvailability == ModelAvailability.READY
}

data class AssistantQuery(
    val rawText: String,
    val languageCode: String,
    val householdContextTag: String? = null
)

/** Why the app declined to answer, so the screen can say the right thing. */
enum class RefusalCategory {
    MEDICINE,
    DIAGNOSIS,
    NOT_IN_BOOK,
    /** How the app stores or shares data. Answered by the Privacy and data screen, not by the protocol book. */
    APP_PRIVACY,
    /** What is in one family's own records. Answered by the Families screen, not by the protocol book. */
    HOUSEHOLD_RECORD
}

data class DangerSignMatch(
    val ruleId: String,
    val label: String,
    val severity: String,
    val recommendedProtocolId: String? = null
)

sealed interface SafetyPreCheckResult {
    data object SafeToProceed : SafetyPreCheckResult

    data class EmergencyEscalation(
        val dangerSigns: List<DangerSignMatch>,
        val escalationSummary: String,
        val immediateActionInstruction: String,
        val matchedProtocolId: String? = null,
        val citations: List<ProtocolCitation> = emptyList()
    ) : SafetyPreCheckResult

    data class OutOfScope(
        val reason: String,
        val guidance: String? = null,
        val suggestedProtocolId: String? = null,
        val category: RefusalCategory = RefusalCategory.NOT_IN_BOOK
    ) : SafetyPreCheckResult

    data class ClarificationNeeded(
        val prompt: String,
        val suggestedOptions: List<String>
    ) : SafetyPreCheckResult
}

data class ProtocolCitation(
    val protocolId: String,
    val protocolCode: String,
    val sectionTitle: String,
    val excerpt: String,
    val sourceLabel: String,
    val documentTitle: String = "",
    val sectionId: String = "",
    val pageReference: String? = null
)

data class RetrievedProtocolChunk(
    val citation: ProtocolCitation,
    val relevanceScore: Float
)

data class RetrievalAssessment(
    val chunks: List<RetrievedProtocolChunk>,
    val hasSufficientEvidence: Boolean,
    val failureReason: String? = null
)

data class InferenceRequest(
    val query: AssistantQuery,
    val retrievedChunks: List<RetrievedProtocolChunk>
)

data class InferenceResult(
    val answerText: String,
    val usedCitations: List<ProtocolCitation>,
    val confidenceNote: String? = null
)

/**
 * Incremental inference output emitted during token streaming.
 */
sealed interface InferenceStreamEvent {
    data class PartialText(val accumulatedText: String) : InferenceStreamEvent
    data class Completed(val result: InferenceResult) : InferenceStreamEvent
}

/**
 * Incremental assistant pipeline output keeping deterministic safety checks ahead of streaming.
 */
sealed interface AssistantStreamEvent {
    data class PartialAnswer(val accumulatedText: String) : AssistantStreamEvent
    data class FinalResponse(val response: AssistantResponse) : AssistantStreamEvent
}

/**
 * Structured response contract rendered by the HC-05 Assistant UI.
 * All four clinical/conversational response shapes plus the honest unavailable
 * state are represented explicitly.
 */
sealed interface AssistantResponse {
    data class ProtocolAnswer(
        val answerText: String,
        val citations: List<ProtocolCitation>,
        val clinicalNotice: String? = null,
        /** True when no model wrote the answer and the protocol text is shown as it is. */
        val fromProtocolTextOnly: Boolean = false,
        /** The answer itself names a danger sign, so the screen offers the emergency check. */
        val mentionsDangerSign: Boolean = false
    ) : AssistantResponse

    data class EmergencyReferral(
        val headline: String,
        val dangerSigns: List<DangerSignMatch>,
        val immediateInstruction: String,
        val citations: List<ProtocolCitation> = emptyList(),
        val suggestedProtocolId: String? = null
    ) : AssistantResponse

    data class Clarification(
        val question: String,
        val options: List<String> = emptyList()
    ) : AssistantResponse

    data class OutOfScopeRefusal(
        val reason: String,
        val guidance: String,
        val suggestedProtocolId: String? = null,
        val category: RefusalCategory = RefusalCategory.NOT_IN_BOOK
    ) : AssistantResponse

    data class EngineUnavailable(
        val status: AssistantEngineStatus,
        val suggestedProtocolId: String? = null,
        val errorMessage: String? = null
    ) : AssistantResponse
}
