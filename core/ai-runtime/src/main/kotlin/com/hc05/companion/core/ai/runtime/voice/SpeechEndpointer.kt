package com.hc05.companion.core.ai.runtime.voice

import kotlin.math.sqrt

/**
 * Decides, from loudness alone, when a spoken command has started and finished. The offline speech
 * models need the whole utterance at once, and no voice-activity model is bundled.
 *
 * Feed it fixed-size frames of samples in -1..1 until [accept] returns something other than [State.WAITING]
 * or [State.SPEAKING].
 */
class SpeechEndpointer(
    private val sampleRate: Int = 16_000,
    private val startTimeoutMs: Int = 6_000,
    private val endSilenceMs: Int = 1_000,
    private val maximumMs: Int = 12_000
) {
    enum class State { WAITING, SPEAKING, FINISHED, NOTHING_HEARD }

    private var state = State.WAITING
    private var elapsedMs = 0
    private var quietMs = 0
    private var loudMs = 0
    private var floor = MAXIMUM_FLOOR

    /** 0..1, for the sound bars. */
    var level = 0f
        private set

    fun accept(frame: FloatArray, length: Int = frame.size): State {
        if (state == State.FINISHED || state == State.NOTHING_HEARD || length <= 0) return state
        var sum = 0.0
        for (i in 0 until length) sum += frame[i] * frame[i]
        val loudness = sqrt(sum / length).toFloat()
        val frameMs = length * 1000 / sampleRate
        elapsedMs += frameMs
        level = (sqrt(loudness) * 2.5f).coerceIn(0f, 1f)

        // The quietest frame so far stands for the room.
        floor = minOf(floor, maxOf(loudness, MINIMUM_FLOOR))
        val loud = loudness > maxOf(floor * 3f, MINIMUM_SPEECH)

        if (loud) {
            loudMs += frameMs
            quietMs = 0
        } else {
            quietMs += frameMs
            if (state == State.WAITING) loudMs = 0
        }
        if (state == State.WAITING && loudMs >= START_MS) state = State.SPEAKING
        state = when {
            state == State.SPEAKING && (quietMs >= endSilenceMs || elapsedMs >= maximumMs) -> State.FINISHED
            state == State.WAITING && elapsedMs >= startTimeoutMs -> State.NOTHING_HEARD
            else -> state
        }
        return state
    }

    private companion object {
        const val MINIMUM_FLOOR = 0.001f
        const val MAXIMUM_FLOOR = 0.01f
        const val MINIMUM_SPEECH = 0.008f
        const val START_MS = 200
    }
}
