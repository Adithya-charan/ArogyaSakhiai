package com.hc05.companion.ui.viewmodel

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hc05.companion.BuildConfig
import com.hc05.companion.OllamaDevConfigStore
import com.hc05.companion.core.ai.AssistantEngineStatus
import com.hc05.companion.core.ai.AssistantGateway
import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.AssistantResponse
import com.hc05.companion.core.ai.AssistantStreamEvent
import com.hc05.companion.core.ai.ModelAvailability
import com.hc05.companion.core.ai.nativeengine.LocalModelInstaller
import com.hc05.companion.core.ai.nativeengine.ModelInstallState
import com.hc05.companion.core.ai.runtime.DevAssistantGateway
import com.hc05.companion.core.ai.runtime.OllamaConfig
import com.hc05.companion.core.localization.LanguageManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * If answering fails, the worker still needs a screen with "call" and "check danger signs" on it.
 * Cancellation is not a failure and passes through untouched.
 */
internal fun Flow<AssistantStreamEvent>.orUnavailable(): Flow<AssistantStreamEvent> = catch { error ->
    if (error is CancellationException || error !is Exception) throw error
    emit(
        AssistantStreamEvent.FinalResponse(
            AssistantResponse.EngineUnavailable(
                status = AssistantEngineStatus(
                    safetyEngineConnected = false,
                    retrieverConnected = false,
                    modelAvailability = ModelAvailability.ERROR
                )
            )
        )
    )
}

@Immutable
data class AssistantChatEntry(
    val id: String,
    val isFromUser: Boolean,
    val userText: String = "",
    val response: AssistantResponse? = null,
    val isStreaming: Boolean = false,
    val isCancelledNotice: Boolean = false,
    val timestampLabel: String
)

@Immutable
data class AssistantUiState(
    val messages: List<AssistantChatEntry> = emptyList(),
    val inputDraft: String = "",
    val engineStatus: AssistantEngineStatus = AssistantEngineStatus(
        safetyEngineConnected = false,
        retrieverConnected = false,
        modelAvailability = ModelAvailability.UNAVAILABLE
    ),
    val isProcessing: Boolean = false,
    val debugConfig: OllamaConfig? = null,
    val isDebugProviderConfigurable: Boolean = false,
    val modelInstallState: ModelInstallState = ModelInstallState.NotInstalled,
    val isStandaloneNativeReady: Boolean = false,
    /** Wall-clock time of the most recent answer, for the Device screen. */
    val lastAnswerMillis: Long? = null
)

class AssistantViewModel(
    private val assistantGateway: AssistantGateway,
    private val languageManager: LanguageManager,
    private val ollamaDevConfigStore: OllamaDevConfigStore? = null,
    private val localModelInstaller: LocalModelInstaller? = null
) : ViewModel() {

    private val devGateway: DevAssistantGateway? =
        ((assistantGateway as? com.hc05.companion.core.ai.runtime.H5AssistantGateway)?.delegate ?: assistantGateway) as? DevAssistantGateway
    private val draft = MutableStateFlow("")
    private val messages = MutableStateFlow<List<AssistantChatEntry>>(emptyList())
    private val isProcessing = MutableStateFlow(false)
    private val debugConfig = MutableStateFlow(devGateway?.currentConfig())
    private var activeQueryJob: Job? = null
    private val lastAnswerMillis = MutableStateFlow<Long?>(null)

    private val installStateFlow = localModelInstaller?.installState
        ?: flowOf(ModelInstallState.NotInstalled)

    @Suppress("UNCHECKED_CAST")
    val uiState: StateFlow<AssistantUiState> = combine(
        messages,
        draft,
        assistantGateway.engineStatus,
        isProcessing,
        debugConfig,
        installStateFlow,
        lastAnswerMillis
    ) { values ->
        val messageList = values[0] as List<AssistantChatEntry>
        val draftText = values[1] as String
        val status = values[2] as AssistantEngineStatus
        val processing = values[3] as Boolean
        val cfg = values[4] as OllamaConfig?
        val installState = values[5] as ModelInstallState
        val nativeReady = installState is ModelInstallState.Installed &&
            status.modelAvailability == ModelAvailability.READY

        AssistantUiState(
            messages = messageList,
            inputDraft = draftText,
            engineStatus = status,
            isProcessing = processing,
            debugConfig = cfg,
            isDebugProviderConfigurable = BuildConfig.OLLAMA_DEV_ENABLED && devGateway != null,
            modelInstallState = installState,
            isStandaloneNativeReady = nativeReady,
            lastAnswerMillis = values[6] as Long?
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AssistantUiState(
            debugConfig = devGateway?.currentConfig(),
            isDebugProviderConfigurable = BuildConfig.OLLAMA_DEV_ENABLED && devGateway != null
        )
    )

    fun updateDraft(text: String) {
        draft.value = text
    }

    fun submitQuery(queryText: String, forcedProtocolId: String? = null) {
        val cleanText = queryText.trim()
        if (cleanText.isEmpty() || isProcessing.value) return

        val time = currentTimestamp()
        val userEntry = AssistantChatEntry(
            id = "U-${UUID.randomUUID().toString().take(8)}",
            isFromUser = true,
            userText = cleanText,
            timestampLabel = time
        )

        messages.update { it + userEntry }
        if (forcedProtocolId == null) {
            draft.value = ""
        }

        val streamingId = "A-${UUID.randomUUID().toString().take(8)}"
        val startedAtNanos = System.nanoTime()
        var lastUiEmitMs = 0L

        val currentJob = viewModelScope.launch {
            isProcessing.value = true
            try {
                assistantGateway.processQueryStreaming(
                    AssistantQuery(
                        rawText = cleanText,
                        languageCode = languageManager.currentLanguage.value.code
                    )
                ).orUnavailable().collect { event ->
                    when (event) {
                        is AssistantStreamEvent.PartialAnswer -> {
                            val nowMs = System.currentTimeMillis()
                            if (nowMs - lastUiEmitMs < STREAM_UI_THROTTLE_MS) return@collect
                            lastUiEmitMs = nowMs
                            val partial = event.accumulatedText
                            if (partial.isBlank()) return@collect
                            upsertStreamingEntry(
                                entryId = streamingId,
                                partialText = partial,
                                timestamp = currentTimestamp()
                            )
                        }
                        is AssistantStreamEvent.FinalResponse -> {
                            lastAnswerMillis.value = (System.nanoTime() - startedAtNanos) / 1_000_000L
                            val finalResponse = applyForcedProtocolFallback(event.response, forcedProtocolId)
                            finalizeStreamingEntry(
                                entryId = streamingId,
                                response = finalResponse,
                                timestamp = currentTimestamp()
                            )
                            isProcessing.value = false
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                isProcessing.value = false
                activeQueryJob = null
            }
        }
        activeQueryJob = currentJob
    }

    private fun upsertStreamingEntry(entryId: String, partialText: String, timestamp: String) {
        val partialResponse = AssistantResponse.ProtocolAnswer(
            answerText = partialText,
            citations = emptyList(),
            clinicalNotice = null
        )
        messages.update { list ->
            val idx = list.indexOfFirst { it.id == entryId }
            if (idx >= 0) {
                list.toMutableList().apply {
                    this[idx] = this[idx].copy(response = partialResponse, isStreaming = true)
                }
            } else {
                list + AssistantChatEntry(
                    id = entryId,
                    isFromUser = false,
                    response = partialResponse,
                    isStreaming = true,
                    timestampLabel = timestamp
                )
            }
        }
    }

    private fun finalizeStreamingEntry(entryId: String, response: AssistantResponse, timestamp: String) {
        messages.update { list ->
            val idx = list.indexOfFirst { it.id == entryId }
            if (idx >= 0) {
                list.toMutableList().apply {
                    this[idx] = this[idx].copy(
                        response = response,
                        isStreaming = false,
                        timestampLabel = timestamp
                    )
                }
            } else {
                list + AssistantChatEntry(
                    id = entryId,
                    isFromUser = false,
                    response = response,
                    isStreaming = false,
                    timestampLabel = timestamp
                )
            }
        }
    }

    private fun applyForcedProtocolFallback(
        rawResponse: AssistantResponse,
        forcedProtocolId: String?
    ): AssistantResponse = when (rawResponse) {
        is AssistantResponse.EngineUnavailable -> {
            if (forcedProtocolId != null && rawResponse.suggestedProtocolId.isNullOrBlank()) {
                rawResponse.copy(suggestedProtocolId = forcedProtocolId)
            } else {
                rawResponse
            }
        }
        is AssistantResponse.OutOfScopeRefusal -> {
            if (forcedProtocolId != null && rawResponse.suggestedProtocolId.isNullOrBlank()) {
                rawResponse.copy(suggestedProtocolId = forcedProtocolId)
            } else {
                rawResponse
            }
        }
        else -> rawResponse
    }

    fun cancelGeneration() {
        val job = activeQueryJob ?: return
        activeQueryJob = null
        job.cancel()
        isProcessing.value = false
        val cancelledEntry = AssistantChatEntry(
            id = "C-${UUID.randomUUID().toString().take(8)}",
            isFromUser = false,
            isCancelledNotice = true,
            timestampLabel = currentTimestamp()
        )
        messages.update { list ->
            val cleaned = list.map { entry ->
                if (entry.isStreaming) entry.copy(isStreaming = false) else entry
            }
            cleaned + cancelledEntry
        }
    }

    fun retryConnection() {
        val gw = devGateway ?: return
        viewModelScope.launch {
            gw.refreshStatus()
        }
    }

    fun updateDebugOllamaConfig(enabled: Boolean, baseUrl: String, modelId: String) {
        val gw = devGateway ?: return
        if (!BuildConfig.OLLAMA_DEV_ENABLED) return
        val updated = gw.currentConfig().copy(
            enabled = enabled,
            baseUrl = baseUrl.trim().trimEnd('/'),
            modelId = modelId.trim()
        )
        ollamaDevConfigStore?.saveConfig(updated)
        debugConfig.value = updated
        viewModelScope.launch {
            gw.updateOllamaConfig(updated)
        }
    }

    fun installModelFromUri(uri: Uri) {
        val installer = localModelInstaller ?: return
        viewModelScope.launch {
            installer.installFromUri(uri)
        }
    }

    fun removeInstalledModel() {
        val installer = localModelInstaller ?: return
        viewModelScope.launch {
            installer.removeInstalledModel()
        }
    }

    fun clearConversation() {
        activeQueryJob?.cancel()
        activeQueryJob = null
        isProcessing.value = false
        messages.value = emptyList()
    }

    private fun currentTimestamp(): String =
        SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(Date())

    companion object {
        private const val STREAM_UI_THROTTLE_MS = 60L
    }
}
