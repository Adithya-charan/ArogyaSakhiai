package com.hc05.companion.ui.sakhi

import android.speech.SpeechRecognizer

/** Why voice input did not produce words. Each one needs different advice on screen. */
internal enum class VoiceProblem {
    NOT_HEARD,
    MIC_DENIED,
    MIC_DID_NOT_OPEN,
    LANGUAGE_NOT_ON_PHONE,
    OTHER;

    companion object {
        fun of(code: Int): VoiceProblem = when (code) {
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_NO_MATCH -> NOT_HEARD
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> MIC_DENIED
            SpeechRecognizer.ERROR_AUDIO, SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> MIC_DID_NOT_OPEN
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> LANGUAGE_NOT_ON_PHONE
            else -> OTHER
        }
    }
}
