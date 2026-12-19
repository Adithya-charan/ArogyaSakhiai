package com.hc05.companion.core.ai.runtime

import com.hc05.companion.core.ai.AssistantEngineStatus
import com.hc05.companion.core.ai.AssistantGateway
import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.AssistantResponse
import com.hc05.companion.core.ai.AssistantStreamEvent
import com.hc05.companion.core.ai.ClinicalSafetyEngine
import com.hc05.companion.core.ai.ModelAvailability
import com.hc05.companion.core.ai.OfflineInferenceEngine
import com.hc05.companion.core.ai.SafetyFirstAssistantPipeline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Debug-build gateway delegating to [SafetyFirstAssistantPipeline]. Supports routing to
 * an on-device [OfflineInferenceEngine] when installed while preserving Ollama debug fallback.
 */
class DevAssistantGateway(
    private val hybridRetriever: HybridProtocolRetriever = HybridProtocolRetriever(),
    safetyEngine: ClinicalSafetyEngine = ProtocolDrivenSafetyEngine(
        hasVerifiedCorpusProvider = hybridRetriever::hasAnyIndexedChunks
    ),
    private val ollamaEngine: OllamaInferenceEngine,
    inferenceEngine: OfflineInferenceEngine = ollamaEngine,
    hasValidatedRetriever: Boolean = false,
    protocolTextFallback: Boolean = false,
    isModelPaused: () -> Boolean = { false }
) : AssistantGateway {

    private val pipeline = SafetyFirstAssistantPipeline(
        safetyEngine = safetyEngine,
        retriever = hybridRetriever,
        inferenceEngine = inferenceEngine,
        hasValidatedRetriever = hasValidatedRetriever,
        protocolTextFallback = protocolTextFallback,
        isModelPaused = isModelPaused
    )

    override val engineStatus: Flow<AssistantEngineStatus> = pipeline.engineStatus

    suspend fun refreshStatus(): ModelAvailability = ollamaEngine.refreshAvailability()

    suspend fun updateOllamaConfig(config: OllamaConfig): ModelAvailability =
        ollamaEngine.updateConfig(config)

    fun currentConfig(): OllamaConfig = ollamaEngine.snapshotConfig()

    override suspend fun processQuery(query: AssistantQuery): AssistantResponse {
        val cfg = ollamaEngine.snapshotConfig()
        var response = pipeline.processQuery(query)

        if (shouldReprobeOllama(cfg, response)) {
            val probed = try {
                ollamaEngine.refreshAvailability()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                ModelAvailability.ERROR
            }
            if (probed == ModelAvailability.READY) {
                response = pipeline.processQuery(query)
            }
        }

        return decorateUnavailableResponse(query, cfg, response)
    }

    override fun processQueryStreaming(query: AssistantQuery): Flow<AssistantStreamEvent> = flow {
        val cfg = ollamaEngine.snapshotConfig()
        var reprobeResult: AssistantResponse? = null

        pipeline.processQueryStreaming(query).collect { event ->
            when (event) {
                is AssistantStreamEvent.PartialAnswer -> emit(event)
                is AssistantStreamEvent.FinalResponse -> {
                    if (shouldReprobeOllama(cfg, event.response)) {
                        val probed = try {
                            ollamaEngine.refreshAvailability()
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Throwable) {
                            ModelAvailability.ERROR
                        }
                        if (probed == ModelAvailability.READY) {
                            pipeline.processQueryStreaming(query).collect { retryEvent ->
                                when (retryEvent) {
                                    is AssistantStreamEvent.PartialAnswer -> emit(retryEvent)
                                    is AssistantStreamEvent.FinalResponse -> {
                                        reprobeResult = decorateUnavailableResponse(query, cfg, retryEvent.response)
                                    }
                                }
                            }
                            reprobeResult?.let { emit(AssistantStreamEvent.FinalResponse(it)) }
                            return@collect
                        }
                    }
                    emit(AssistantStreamEvent.FinalResponse(decorateUnavailableResponse(query, cfg, event.response)))
                }
            }
        }
    }

    private fun shouldReprobeOllama(cfg: OllamaConfig, response: AssistantResponse): Boolean =
        cfg.enabled &&
            response is AssistantResponse.EngineUnavailable &&
            response.errorMessage == null &&
            (response.status.modelAvailability == ModelAvailability.INITIALIZING ||
                response.status.modelAvailability == ModelAvailability.ERROR)

    private fun decorateUnavailableResponse(
        query: AssistantQuery,
        cfg: OllamaConfig,
        response: AssistantResponse
    ): AssistantResponse = when (response) {
        is AssistantResponse.EngineUnavailable -> {
            if (response.errorMessage.isNullOrBlank()) {
                val reason = buildFriendlyErrorMessage(
                    lang = query.languageCode.lowercase(),
                    availability = response.status.modelAvailability,
                    cfg = cfg
                )
                response.copy(errorMessage = reason)
            } else {
                response
            }
        }
        else -> response
    }

    private fun buildFriendlyErrorMessage(
        lang: String,
        availability: ModelAvailability,
        cfg: OllamaConfig
    ): String? {
        if (!cfg.enabled) return null
        if (availability != ModelAvailability.ERROR) return null
        val url = cfg.normalizedBaseUrl()
        val model = cfg.modelId
        return when (lang) {
            "te" -> "ల్యాప్‌టాప్‌లోని Ollama ($url, మోడల్: $model) అందుబాటులో లేదు. Ollama రన్ అవుతుందో లేదో తనిఖీ చేసి మళ్లీ ప్రయత్నించండి."
            "hi" -> "लैपटॉप पर Ollama ($url, मॉडल: $model) से संपर्क नहीं हो सका। सुनिश्चित करें कि Ollama चल रहा है और पुनः प्रयास करें।"
            else -> "Could not reach Ollama ($model) at $url. Ensure Ollama is running on your host laptop, or use the offline Protocol Library."
        }
    }
}
