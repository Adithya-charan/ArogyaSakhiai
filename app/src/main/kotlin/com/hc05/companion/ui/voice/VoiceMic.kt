package com.hc05.companion.ui.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Who is using the microphone and the speaker, so the wake word never competes with either. */
internal object VoiceMic {
    /** True while a command is being recorded. */
    var recording by mutableStateOf(false)

    /** How many voices are speaking aloud. */
    var speaking by mutableIntStateOf(0)

    const val SAMPLE_RATE = 16_000
    private const val FRAME = SAMPLE_RATE / 10

    /**
     * Reads 100 ms frames of samples in -1..1 until [keepGoing] or [onFrame] returns false. Runs on the
     * calling thread and keeps nothing. Returns false when the microphone could not be opened; the
     * caller must already hold the RECORD_AUDIO permission.
     */
    @SuppressLint("MissingPermission")
    fun capture(keepGoing: () -> Boolean, onFrame: (FloatArray, Int) -> Boolean): Boolean {
        val minimum = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val recorder = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minimum, FRAME * 4)
            )
        }.getOrNull() ?: return false
        try {
            if (recorder.state != AudioRecord.STATE_INITIALIZED) return false
            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) return false
            val pcm = ShortArray(FRAME)
            val samples = FloatArray(FRAME)
            while (keepGoing()) {
                val read = recorder.read(pcm, 0, FRAME)
                if (read <= 0) return false
                for (i in 0 until read) samples[i] = pcm[i] / 32768f
                if (!onFrame(samples, read)) break
            }
            return true
        } catch (failure: RuntimeException) {
            return false
        } finally {
            runCatching { recorder.stop() }
            recorder.release()
        }
    }
}
