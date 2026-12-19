package com.hc05.companion.core.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Field-use settings kept on the phone: big text, battery saver and the practice streak. */
class FieldPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("hc05_field_prefs", Context.MODE_PRIVATE)

    private val _bigText = MutableStateFlow(prefs.getBoolean(KEY_BIG_TEXT, false))
    val bigText: StateFlow<Boolean> = _bigText.asStateFlow()

    private val _batterySaver = MutableStateFlow(prefs.getBoolean(KEY_BATTERY_SAVER, false))
    val batterySaver: StateFlow<Boolean> = _batterySaver.asStateFlow()

    private val _showSakhiFace = MutableStateFlow(prefs.getBoolean(KEY_SHOW_FACE, true))
    val showSakhiFace: StateFlow<Boolean> = _showSakhiFace.asStateFlow()

    fun setShowSakhiFace(show: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_FACE, show).apply()
        _showSakhiFace.value = show
    }

    /** Off until the worker turns it on, because it keeps the microphone open while the app shows. */
    private val _wakeWord = MutableStateFlow(prefs.getBoolean(KEY_WAKE_WORD, false))
    val wakeWord: StateFlow<Boolean> = _wakeWord.asStateFlow()

    fun setWakeWord(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WAKE_WORD, enabled).apply()
        _wakeWord.value = enabled
    }

    private val _practiceStreak = MutableStateFlow(prefs.getInt(KEY_STREAK, 0))
    val practiceStreak: StateFlow<Int> = _practiceStreak.asStateFlow()

    fun setBigText(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIG_TEXT, enabled).apply()
        _bigText.value = enabled
    }

    fun setBatterySaver(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BATTERY_SAVER, enabled).apply()
        _batterySaver.value = enabled
    }

    /** A right answer extends the streak; a wrong one starts it again. */
    fun recordPracticeAnswer(correct: Boolean) {
        val next = if (correct) _practiceStreak.value + 1 else 0
        prefs.edit().putInt(KEY_STREAK, next).apply()
        _practiceStreak.value = next
    }

    /** Missed practice cases and when each is due again, as written by the Learn screen. */
    var practiceReviews: String
        get() = prefs.getString(KEY_REVIEWS, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_REVIEWS, value).apply()

    private companion object {
        const val KEY_SHOW_FACE = "show_sakhi_face"
        const val KEY_WAKE_WORD = "wake_word"
        const val KEY_BIG_TEXT = "big_text"
        const val KEY_BATTERY_SAVER = "battery_saver"
        const val KEY_STREAK = "practice_streak"
        const val KEY_REVIEWS = "practice_reviews"
    }
}
