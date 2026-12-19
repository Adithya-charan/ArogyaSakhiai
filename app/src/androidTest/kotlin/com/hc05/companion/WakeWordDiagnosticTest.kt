package com.hc05.companion

import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hc05.companion.ui.voice.WakeWord
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Times every stage of the "Hey Vaani" detector on this phone and prints each line as it happens, so a slow
 * or stuck stage shows up instead of a silent timeout. Uses the recorded computer-voice clips packaged in the
 * test APK; real human speech is NOT tested here.
 * Optional arguments: `-e wakeLimit 5` (how many wake clips), `-e otherLimit 5` (how many other clips).
 */
@RunWith(AndroidJUnit4::class)
class WakeWordDiagnosticTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val clips = instrumentation.context.assets

    private fun say(line: String) {
        Log.i("WakeDiag", line)
        instrumentation.sendStatus(0, Bundle().apply { putString("stream", "$line\n") })
    }

    private fun names(prefix: String) =
        clips.list("").orEmpty().filter { it.startsWith(prefix) && it.endsWith(".wav") }.sorted()

    private fun samples(name: String): FloatArray {
        val bytes = clips.open(name).use { it.readBytes() }
        // 44-byte canonical header; the clips are 16-bit mono PCM at 16 kHz.
        val count = (bytes.size - 44) / 2
        return FloatArray(count) { i ->
            val lo = bytes[44 + 2 * i].toInt() and 0xff
            val hi = bytes[45 + 2 * i].toInt()
            ((hi shl 8) or lo).toShort() / 32768f
        }
    }

    @Test
    fun everyStageOfTheDetectorIsTimed() {
        assumeTrue("no wake-word model in this build", WakeWord.isPackaged(app))
        val args = InstrumentationRegistry.getArguments()
        val wakeLimit = args.getString("wakeLimit")?.toInt() ?: 5
        val otherLimit = args.getString("otherLimit")?.toInt() ?: 5
        say("packaged=true wakeClips=${names("wake_").size} nowakeClips=${names("nowake_").size} cmdClips=${names("cmd_").size}")

        val silence = FloatArray(16_000)
        var t = SystemClock.elapsedRealtime()
        WakeWord.detects(app, silence)
        say("first call (loads the keyword model, one second of silence): ${SystemClock.elapsedRealtime() - t} ms")

        var heard = 0
        val wake = names("wake_").take(wakeLimit)
        for (name in wake) {
            val clip = samples(name)
            t = SystemClock.elapsedRealtime()
            val hit = WakeWord.detects(app, silence + clip + silence)
            if (hit) heard++
            say("wake  $name ${clip.size / 16} ms of audio -> heard=$hit in ${SystemClock.elapsedRealtime() - t} ms")
        }
        var false_ = 0
        val others = (names("nowake_") + names("cmd_")).take(otherLimit)
        for (name in others) {
            val clip = samples(name)
            t = SystemClock.elapsedRealtime()
            val hit = WakeWord.detects(app, silence + clip + silence)
            if (hit) false_++
            say("other $name ${clip.size / 16} ms of audio -> fired=$hit in ${SystemClock.elapsedRealtime() - t} ms")
        }
        say("SUMMARY heard $heard of ${wake.size} wake clips; fired on $false_ of ${others.size} other clips")
    }
}
