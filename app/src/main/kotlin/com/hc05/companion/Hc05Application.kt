package com.hc05.companion

import com.hc05.companion.emergency.EmergencyContactsStore
import com.hc05.companion.emergency.EmergencyEventStore
import java.io.File
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import com.hc05.companion.core.ai.AssistantGateway
import com.hc05.companion.core.ai.ProtocolCitation
import com.hc05.companion.core.ai.SafetyFirstAssistantPipeline
import com.hc05.companion.core.ai.nativeengine.LiteRtLmInferenceEngine
import com.hc05.companion.core.ai.nativeengine.LocalModelInstaller
import com.hc05.companion.core.ai.nativeengine.RoutableOfflineInferenceEngine
import com.hc05.companion.core.ai.runtime.DevAssistantGateway
import com.hc05.companion.core.ai.runtime.H5AssistantGateway
import com.hc05.companion.core.ai.runtime.UnifiedSafetyEngine
import com.hc05.companion.core.ai.ClinicalSafetyEngine
import com.hc05.companion.core.h5.H5Engine
import com.hc05.companion.core.ai.runtime.HybridProtocolRetriever
import com.hc05.companion.core.ai.runtime.IndexedProtocolChunk
import com.hc05.companion.core.ai.runtime.MultilingualQueryNormalizer
import com.hc05.companion.core.ai.runtime.OllamaInferenceEngine
import com.hc05.companion.core.ai.runtime.ProtocolDrivenSafetyEngine
import com.hc05.companion.core.data.BuiltInProtocolCorpus
import com.hc05.companion.core.data.ConnectivityObserver
import com.hc05.companion.core.data.FieldPreferences
import com.hc05.companion.core.data.HcRepository
import com.hc05.companion.core.data.OfflineHcRepository
import com.hc05.companion.core.data.OnboardingPreferences
import com.hc05.companion.core.data.ThemePreferences
import com.hc05.companion.core.database.HcDatabase
import com.hc05.companion.core.localization.LanguageManager
import com.hc05.companion.ui.voice.BundledSpeech
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    private val database: HcDatabase = HcDatabase.getInstance(context)
    val repository: HcRepository = OfflineHcRepository(database)
    val languageManager: LanguageManager = LanguageManager(context)
    val themePreferences: ThemePreferences = ThemePreferences(context)
    val fieldPreferences: FieldPreferences = FieldPreferences(context)
    val onboardingPreferences: OnboardingPreferences = OnboardingPreferences(context)
    val connectivityObserver: ConnectivityObserver = ConnectivityObserver(context)

    /** Emergency records and the numbers to call. Plain files in the app's private storage, readable with no network. */
    val emergencyEvents by lazy { EmergencyEventStore(File(appContext.filesDir, "emergency/events.tsv")) }
    val emergencyContacts by lazy { EmergencyContactsStore(File(appContext.filesDir, "emergency/contacts.tsv")) }

    val ollamaDevConfigStore: OllamaDevConfigStore? = if (BuildConfig.OLLAMA_DEV_ENABLED) {
        OllamaDevConfigStore(context)
    } else {
        null
    }

    private val devInferenceEngine: OllamaInferenceEngine? = if (BuildConfig.OLLAMA_DEV_ENABLED) {
        OllamaInferenceEngine(
            initialConfig = ollamaDevConfigStore!!.loadConfig(),
            isDebugEnabled = true
        )
    } else {
        null
    }

    val protocolRetriever = HybridProtocolRetriever(
        initialVerifiedChunks = BuiltInProtocolCorpus.buildVerifiedChunks()
    )

    val safetyEngine = ProtocolDrivenSafetyEngine(
        hasVerifiedCorpusProvider = protocolRetriever::hasVerifiedCorpus
    )

    val liteRtInferenceEngine = LiteRtLmInferenceEngine()

    val localModelInstaller = LocalModelInstaller(
        context = context,
        liteRtEngine = liteRtInferenceEngine
    )

    val routableInferenceEngine = RoutableOfflineInferenceEngine(
        nativeEngine = liteRtInferenceEngine,
        debugFallbackEngine = devInferenceEngine
    )

    /**
     * Isolated AI gateway façade:
     * - Deterministic [ProtocolDrivenSafetyEngine] executes FIRST in BOTH Debug & Release builds.
     * - [routableInferenceEngine] uses on-device [LiteRtLmInferenceEngine] whenever an offline
     *   `.litertlm` model is installed & verified, falling back to host Ollama only in Debug.
     */
    private val legacyAssistantGateway: AssistantGateway = if (devInferenceEngine != null) {
        DevAssistantGateway(
            hybridRetriever = protocolRetriever,
            safetyEngine = safetyEngine,
            inferenceEngine = routableInferenceEngine,
            ollamaEngine = devInferenceEngine,
            hasValidatedRetriever = true,
            protocolTextFallback = true,
            isModelPaused = { fieldPreferences.batterySaver.value }
        )
    } else {
        SafetyFirstAssistantPipeline(
            safetyEngine = safetyEngine,
            retriever = protocolRetriever,
            inferenceEngine = routableInferenceEngine,
            hasValidatedRetriever = true,
            protocolTextFallback = true,
            isModelPaused = { fieldPreferences.batterySaver.value }
        )
    }

    /** H5 protocol-book assistant in front of the previous pipeline (see [H5AssistantGateway]). */
    val h5Engine: H5Engine by lazy { H5Engine() }

    /** Danger check shared by the Ask screen, Vaani and Sakhi: H5 rules first, then the earlier rules. */
    val unifiedSafetyEngine: ClinicalSafetyEngine = UnifiedSafetyEngine({ h5Engine }, safetyEngine)

    val assistantGateway: AssistantGateway = H5AssistantGateway(
        engineProvider = { h5Engine },
        legacySafety = safetyEngine,
        delegate = legacyAssistantGateway
    )

    suspend fun syncImportedProtocolsToRag() {
        repository.reindexImportedProtocolsIfNeeded()
        repository.observeProtocolChunks().collect { persisted ->
            val indexed = persisted.map { item ->
                val titleTokens = MultilingualQueryNormalizer
                    .normalize("${item.documentTitle} ${item.protocolCode} ${item.sectionId} ${item.sectionTitle}")
                    .canonicalTokens
                IndexedProtocolChunk(
                    citation = ProtocolCitation(
                        protocolId = item.protocolId,
                        protocolCode = item.protocolCode,
                        sectionTitle = item.sectionTitle,
                        excerpt = item.excerpt,
                        sourceLabel = item.sourceLabel,
                        documentTitle = item.documentTitle,
                        sectionId = item.sectionId,
                        pageReference = item.pageReference
                    ),
                    sectionId = item.sectionId,
                    tokens = item.normalizedTokens,
                    titleTokens = titleTokens,
                    isVerifiedOfficial = item.isVerifiedOfficial,
                    int8Vector = item.int8Vector,
                    int8Scale = item.int8Scale
                )
            }
            protocolRetriever.replaceImportedChunks(indexed.filter { !it.isVerifiedOfficial })
        }
    }

    suspend fun refreshDevAssistantIfEnabled() {
        (legacyAssistantGateway as? DevAssistantGateway)?.refreshStatus()
    }

    private fun matchLocalProtocolTopic(query: String): String? {
        val q = query.lowercase()
        return when {
            q.contains("anc") || q.contains("pregnan") || q.contains("bp") || q.contains("bleed") ||
                q.contains("గర్భ") || q.contains("गर्भ") -> "proto_anc"
            q.contains("hbnc") || q.contains("newborn") || q.contains("baby") || q.contains("cord") ||
                q.contains("నవజాత") || q.contains("नवजात") -> "proto_hbnc"
            q.contains("immun") || q.contains("vaccin") || q.contains("penta") || q.contains("bcg") ||
                q.contains("టీకా") || q.contains("टीका") -> "proto_imm"
            q.contains("ors") || q.contains("zinc") || q.contains("diarrh") ||
                q.contains("అతిసార") || q.contains("दस्त") -> "proto_ors"
            q.contains("fever") || q.contains("malaria") || q.contains("rdt") ||
                q.contains("జ్వరం") || q.contains("बुखार") -> "proto_fever"
            q.contains("emerg") || q.contains("108") || q.contains("102") || q.contains("refer") -> "proto_emerg"
            else -> null
        }
    }
}

class Hc05Application : Application() {
    lateinit var container: AppContainer
        private set

    /** Tracks cold-process launch so the brand intro plays only once per app process. */
    @Volatile
    var hasPlayedColdLaunchIntro: Boolean = false

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Hindi/Telugu speech packs copied in by hand (light builds): verified against pinned SHA-256, then used offline.
        Thread { runCatching { com.hc05.companion.ui.voice.VoicePacks.importWaitingPacks(this) } }.start()
        appScope.launch {
            container.repository.ensureInitialized()
        }
        appScope.launch {
            container.syncImportedProtocolsToRag()
        }
        appScope.launch {
            container.localModelInstaller.detectAndLoadInstalledModel()
        }
        if (BuildConfig.OLLAMA_DEV_ENABLED) {
            appScope.launch {
                container.refreshDevAssistantIfEnabled()
            }
        }
    }
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // The speech model is the largest thing in memory; it is loaded again when next needed.
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) BundledSpeech.release()
    }
}
