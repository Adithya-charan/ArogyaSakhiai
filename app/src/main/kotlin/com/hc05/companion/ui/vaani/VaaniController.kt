package com.hc05.companion.ui.vaani

import android.content.Context
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.hc05.companion.core.ai.runtime.voice.VaaniEngine
import com.hc05.companion.core.ai.runtime.voice.VaaniKey
import com.hc05.companion.core.ai.runtime.voice.VaaniLine
import com.hc05.companion.core.ai.runtime.voice.VaaniReply
import com.hc05.companion.core.ai.runtime.voice.VaaniStatus
import com.hc05.companion.ui.sakhi.OfflineSpeech
import com.hc05.companion.ui.sakhi.Speaker
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.hc05.companion.core.localization.R as LocR

/** What Sakhi is doing right now; each one follows a real event. */
internal enum class SakhiState { IDLE, LISTENING, THINKING, SPEAKING, CONFIRMING, ASKING, EMERGENCY }

/** Ties the microphone, the engine and the voice together for the panel. */
internal class VaaniController(
    private val context: Context,
    private val engine: VaaniEngine,
    private val scope: CoroutineScope,
    private val appLanguage: () -> String
) {
    private val speech = OfflineSpeech(context)
    private val speakers = HashMap<String, Speaker>()
    private var speaker by mutableStateOf<Speaker?>(null)
    private var listening by mutableStateOf(false)
    private var thinking by mutableStateOf(false)
    private var transcribing by mutableStateOf(false)

    var isOpen by mutableStateOf(false)
        private set
    var reply by mutableStateOf<VaaniReply?>(null)
        private set
    var answer by mutableStateOf("")
        private set
    var heard by mutableStateOf("")
        private set
    var level by mutableFloatStateOf(0f)
        private set

    /** A string resource explaining why the microphone did not help. */
    var notice by mutableStateOf<Int?>(null)
        private set

    /** The language the mic listens for; null follows the app language. */
    private var chosenLanguage by mutableStateOf<String?>(null)
    val listenLanguage: String get() = chosenLanguage ?: appLanguage()

    val canListen: Boolean get() = speech.isAvailable

    val state: SakhiState
        get() = when {
            listening -> SakhiState.LISTENING
            thinking || transcribing -> SakhiState.THINKING
            speaker?.isSpeaking == true -> SakhiState.SPEAKING
            reply?.status == VaaniStatus.EMERGENCY -> SakhiState.EMERGENCY
            reply?.status == VaaniStatus.CONFIRM -> SakhiState.CONFIRMING
            reply?.status == VaaniStatus.ASK_DETAIL -> SakhiState.ASKING
            else -> SakhiState.IDLE
        }

    fun open() {
        // Keep a question that is still waiting for an answer; drop a finished exchange.
        val waiting = reply?.status == VaaniStatus.CONFIRM || reply?.status == VaaniStatus.ASK_DETAIL
        if (!waiting || !engine.isAwaitingAnswer) {
            reply = null
            answer = ""
            heard = ""
        }
        isOpen = true
        notice = if (speech.isAvailable) null else LocR.string.vn_no_voice
    }

    /** "Hey Vaani" was heard. */
    fun wake() {
        if (listening || thinking || transcribing) return
        if (!isOpen) open()
        startListening()
    }

    fun close() {
        isOpen = false
        cancelListening()
        speaker?.stop()
    }

    fun nextListenLanguage() {
        cancelListening()
        val order = listOf("en", "te", "hi")
        chosenLanguage = order[(order.indexOf(listenLanguage) + 1) % order.size]
    }

    fun submit(text: String, confidence: Float? = null, byVoice: Boolean = false) {
        if (text.isBlank() || thinking) return
        // Typing or tapping an answer replaces whatever the microphone was doing.
        if (!byVoice) cancelListening()
        speaker?.stop()
        heard = text.trim()
        notice = null
        thinking = true
        val usedLanguage = listenLanguage
        scope.launch {
            var result = handle(text, confidence)
            if (byVoice && result.status == VaaniStatus.NOT_UNDERSTOOD) {
                // A command in another language than the one listened for ("भाषा हिंदी में बदलो" while the app listens in
                // English) comes out of this model as noise. Read the same recording as the other installed languages and
                // use one only if it is a clear request to change the language.
                val other = withContext(Dispatchers.Default) {
                    speech.otherLanguages(usedLanguage).firstNotNullOfOrNull { language ->
                        speech.transcribeLastAs(language)?.takeIf { engine.asksForLanguageChange(it) }
                    }
                }
                if (other != null) {
                    heard = other
                    result = handle(other, null)
                }
            }
            thinking = false
            show(result, byVoice)
        }
    }

    private suspend fun handle(text: String, confidence: Float?): VaaniReply = try {
        engine.handle(text, confidence)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        // A failed read or write is reported as a failure, never as done.
        VaaniReply(VaaniStatus.FAILED, listOf(VaaniLine(VaaniKey.FAILED)), appLanguage())
    }

    private fun show(result: VaaniReply, byVoice: Boolean) {
        reply = result
        answer = result.render(context)
        // After a change of language the microphone listens in the new one, unless a language was picked on the chip.
        if (result.actionId == "settings.language" && result.status == VaaniStatus.DONE) chosenLanguage = null
        // A danger screen or a book answer must not sit under the panel.
        if (result.status == VaaniStatus.EMERGENCY || result.actionId == "book.ask") isOpen = false
        if (result.status == VaaniStatus.STOPPED) {
            speaker?.stop()
            return
        }
        val wantsAnswer = result.status == VaaniStatus.CONFIRM || result.status == VaaniStatus.ASK_DETAIL
        say(result.language, answer) { if (byVoice && wantsAnswer && isOpen) startListening() }
    }

    private fun say(language: String, text: String, then: () -> Unit = {}) {
        val voice = speakers.getOrPut(language) {
            Speaker(context, language).also { it.onSilent = { notice = LocR.string.vn_no_tts } }
        }
        speaker = voice
        voice.speak(text, then)
    }

    fun repeat() {
        val last = reply ?: return
        say(last.language, answer)
    }

    fun stopSpeaking() = speaker?.stop() ?: Unit

    fun startListening() {
        if (!speech.isAvailable) {
            notice = LocR.string.vn_no_voice
            return
        }
        speaker?.stop()
        heard = ""
        notice = null
        transcribing = false
        listening = true
        speech.start(
            languageCode = listenLanguage,
            onPartial = { if (it.isNotBlank()) heard = it },
            onFinal = {
                listening = false
                transcribing = false
                level = 0f
                if (it.isBlank()) notice = LocR.string.vn_not_heard
                else submit(it, speech.lastConfidence, byVoice = true)
            },
            onLevel = { level = it },
            onProcessing = {
                listening = false
                transcribing = true
                level = 0f
            },
            onError = { code ->
                listening = false
                transcribing = false
                level = 0f
                notice = when (code) {
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_NO_MATCH -> LocR.string.vn_not_heard
                    // 12 and 13: language not supported / not downloaded (named from Android 13).
                    12, 13 -> LocR.string.vn_no_language
                    else -> LocR.string.vn_no_voice
                }
            }
        )
    }

    /** The stop button: use what has been said. */
    fun stopListening() {
        if (listening && !speech.finish()) cancelListening()
    }

    private fun cancelListening() {
        speech.stop()
        listening = false
        transcribing = false
        level = 0f
    }

    /** The app left the screen: the microphone must not stay open. */
    fun pause() = cancelListening()

    fun refuseMicrophone() {
        notice = LocR.string.vn_mic_denied
    }

    fun release() {
        speech.stop()
        speakers.values.forEach { it.shutdown() }
        speakers.clear()
    }
}
