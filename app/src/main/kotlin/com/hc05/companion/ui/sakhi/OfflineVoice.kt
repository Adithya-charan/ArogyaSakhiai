package com.hc05.companion.ui.sakhi

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.hc05.companion.core.ai.runtime.voice.SpokenNumbers
import com.hc05.companion.ui.voice.BundledSpeech
import com.hc05.companion.ui.voice.CommandRecorder
import com.hc05.companion.ui.voice.VoiceMic
import java.util.Locale

/** "te" -> "te-IN", used by both the recognizer and the voice. */
internal fun speechTag(languageCode: String): String = when (languageCode) {
    "te" -> "te-IN"
    "hi" -> "hi-IN"
    else -> "en-IN"
}

/** Starts an activity such as the dialler, ignoring phones that have none. */
internal fun Context.startActivitySafely(intent: Intent): Boolean =
    runCatching { startActivity(intent) }.isSuccess

/**
 * Speech to text that stays on the phone: the models packaged with the app, or Android's on-device
 * recognizer (Android 12+) for a build without them. With neither, [isAvailable] is false and typing is used.
 */
class OfflineSpeech(private val context: Context) {
    private val platform: Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    val isAvailable: Boolean = platform || BundledSpeech.isPackaged(context)

    private val bundled = CommandRecorder(context)
    private var recognizer: SpeechRecognizer? = null

    /** The recognizer's own score for the last result, when it gives one. */
    var lastConfidence: Float? = null
        private set

    fun start(
        languageCode: String,
        onPartial: (String) -> Unit,
        onFinal: (String) -> Unit,
        onLevel: (Float) -> Unit,
        onError: (Int) -> Unit,
        onProcessing: () -> Unit = {}
    ) {
        stop()
        lastConfidence = null
        if (BundledSpeech.has(context, languageCode)) {
            // The packaged models take the whole sentence at once, so there are no partial words.
            bundled.start(languageCode, onFinal, onLevel, onProcessing, onError)
            return
        }
        if (!platform || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            // Neither a packaged model for this language nor an on-device recognizer.
            onError(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
            return
        }
        VoiceMic.recording = true
        val created = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        created.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = onLevel(0f)
            override fun onError(error: Int) {
                VoiceMic.recording = false
                onError(error)
            }
            override fun onResults(results: Bundle?) {
                VoiceMic.recording = false
                lastConfidence = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)?.firstOrNull()
                    ?.takeIf { it >= 0f }
                onFinal(results.firstText())
            }
            override fun onPartialResults(partialResults: Bundle?) = onPartial(partialResults.firstText())
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        recognizer = created
        created.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechTag(languageCode))
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
        )
    }

    /** Stop was tapped: true when the words said so far will still arrive in onFinal. */
    fun finish(): Boolean = bundled.finish()

    /** Languages other than [used] that have a packaged or installed recogniser on this phone. */
    fun otherLanguages(used: String): List<String> = listOf("en", "hi", "te").filter { it != used && BundledSpeech.has(context, it) }

    /** The last recording read as [languageCode]; slow, so never on the main thread. Null when it cannot be read. */
    fun transcribeLastAs(languageCode: String): String? {
        val samples = bundled.lastSamples ?: return null
        return runCatching { SpokenNumbers.toDigits(BundledSpeech.transcribeNow(context, languageCode, samples)) }.getOrNull()
    }

    fun stop() {
        bundled.cancel()
        recognizer?.let {
            it.destroy()
            VoiceMic.recording = false
        }
        recognizer = null
    }

    private fun Bundle?.firstText(): String =
        this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
}

/** Reads answers aloud with an installed offline voice; [isReady] stays false without one. */
class Speaker(context: Context, languageCode: String) {
    var isReady by mutableStateOf(false)
        private set

    private var speakingNow by mutableStateOf(false)

    /** True only while sound is actually being produced. */
    var isSpeaking: Boolean
        get() = speakingNow
        private set(value) {
            if (value == speakingNow) return
            speakingNow = value
            VoiceMic.speaking += if (value) 1 else -1
        }

    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var initialised = false

    /** Called when a request to speak finds no installed offline voice for this language, so the screen can say so. */
    var onSilent: (() -> Unit)? = null
    private var waiting: Pair<String, () -> Unit>? = null
    private var onDone: () -> Unit = {}

    init {
        engine = TextToSpeech(context.applicationContext) { status ->
            val tts = engine
            if (status == TextToSpeech.SUCCESS && tts != null) {
                val locale = Locale.forLanguageTag(speechTag(languageCode))
                val supported = tts.setLanguage(locale) >= TextToSpeech.LANG_AVAILABLE
                val offline = runCatching {
                    tts.voices?.firstOrNull {
                        it.locale.language == locale.language && !it.isNetworkConnectionRequired
                    }
                }.getOrNull()
                if (offline != null) tts.voice = offline
                isReady = supported && offline != null
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        main.post { isSpeaking = true }
                    }

                    override fun onDone(utteranceId: String?) = finished()

                    @Deprecated("Replaced by onError with a code")
                    override fun onError(utteranceId: String?) = finished()
                })
            }
            initialised = true
            waiting?.let { (text, then) -> speak(text, then) }
            waiting = null
        }
    }

    private fun finished() {
        main.post {
            isSpeaking = false
            onDone()
            onDone = {}
        }
    }

    /** [then] runs when the words have been spoken, or at once if this phone cannot speak them. */
    fun speak(text: String, then: () -> Unit = {}) {
        if (!initialised) {
            waiting = text to then
            return
        }
        if (!isReady) {
            onSilent?.invoke()
            then()
            return
        }
        onDone = then
        engine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "sakhi")
    }

    fun stop() {
        waiting = null
        onDone = {}
        engine?.stop()
        isSpeaking = false
    }

    fun shutdown() {
        stop()
        engine?.shutdown()
        engine = null
    }
}

@Composable
internal fun rememberSpeaker(languageCode: String): Speaker {
    val context = LocalContext.current
    val speaker = remember(context, languageCode) { Speaker(context, languageCode) }
    DisposableEffect(speaker) { onDispose { speaker.shutdown() } }
    return speaker
}
