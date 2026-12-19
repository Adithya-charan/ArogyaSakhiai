package com.hc05.companion

import android.os.Bundle
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hc05.companion.core.ai.runtime.voice.SpokenNumbers
import com.hc05.companion.core.ai.runtime.voice.VaaniEngine
import com.hc05.companion.core.ai.runtime.voice.VaaniFilter
import com.hc05.companion.core.ai.runtime.voice.VaaniScreen
import com.hc05.companion.ui.vaani.AppVaaniHost
import com.hc05.companion.ui.vaani.VaaniNavigator
import com.hc05.companion.ui.voice.BundledSpeech
import com.hc05.companion.ui.voice.WakeWord
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs the packaged speech models on recorded audio. The recordings are made by
 * tools/make_test_audio.ps1 (computer voices), so this shows the pipeline works, not how well it
 * hears a real person.
 */
@RunWith(AndroidJUnit4::class)
class OfflineVoiceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val recordings = instrumentation.context.assets

    private fun report(line: String) {
        Log.i(TAG, line)
        instrumentation.sendStatus(0, Bundle().apply { putString("stream", "$line\n") })
    }

    private fun names(prefix: String): List<String> =
        recordings.list("").orEmpty().filter { it.startsWith(prefix) && it.endsWith(".wav") }.sorted()

    /** A 16-bit PCM WAV as mono 16 kHz samples. */
    private fun decodeWav(bytes: ByteArray): FloatArray {
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var at = 12
        var rate = 16_000
        var channels = 1
        while (at + 8 <= bytes.size) {
            val id = String(bytes, at, 4, Charsets.US_ASCII)
            val size = buffer.getInt(at + 4)
            if (id == "fmt ") {
                channels = buffer.getShort(at + 10).toInt()
                rate = buffer.getInt(at + 12)
            } else if (id == "data") {
                val count = minOf(size, bytes.size - at - 8) / 2 / channels
                val mono = FloatArray(count) { buffer.getShort(at + 8 + it * 2 * channels) / 32768f }
                if (rate == 16_000) return mono
                return FloatArray((count.toLong() * 16_000 / rate).toInt()) {
                    val position = it.toDouble() * rate / 16_000
                    val left = position.toInt().coerceAtMost(count - 1)
                    val right = (left + 1).coerceAtMost(count - 1)
                    mono[left] + (mono[right] - mono[left]) * (position - left).toFloat()
                }
            }
            at += 8 + size + (size and 1)
        }
        error("no audio data")
    }

    private fun wav(name: String): FloatArray = decodeWav(recordings.open(name).use { it.readBytes() })

    private fun transcribe(language: String, samples: FloatArray): Pair<String, Long> {
        val started = SystemClock.elapsedRealtime()
        val text = BundledSpeech.transcribeNow(app, language, samples)
        return text to SystemClock.elapsedRealtime() - started
    }

    @Test
    fun englishModelReadsItsOwnSample() {
        assumeTrue(names("en_sample").isNotEmpty())
        val (text, millis) = transcribe("en", wav("en_sample.wav"))
        report("en sample ($millis ms incl. loading): $text")
        assertTrue(text, text.lowercase().contains("country"))
    }

    /** Speaks commands to the English model, then gives what it heard to the real engine. */
    @Test
    fun englishCommandsReachTheEngine() = runBlocking {
        val files = names("cmd_")
        assumeTrue(files.isNotEmpty())
        val container = (app.applicationContext as Hc05Application).container
        container.repository.ensureInitialized()
        var did = ""
        val navigator = object : VaaniNavigator {
            override val screen = VaaniScreen.HOME
            override val openFamilyId: String? = null
            override fun open(screen: VaaniScreen) { did = "open $screen" }
            override fun back() = true
            override fun openFamily(familyId: String) { did = "family $familyId" }
            override fun showVisits(filter: VaaniFilter) { did = "visits $filter" }
            override fun showFamilies(filter: VaaniFilter, query: String) { did = "families $filter $query" }
            override fun askBook(question: String) { did = "book: $question" }
            override fun showDanger(heard: String, ruleId: String) { did = "DANGER $ruleId" }
        }
        for (file in files) {
            // A fresh engine each time, so one command cannot answer another's question.
            val engine = VaaniEngine(AppVaaniHost(container, navigator), container.safetyEngine)
            val (heard, millis) = transcribe("en", wav(file))
            val text = SpokenNumbers.toDigits(heard)
            did = ""
            val reply = if (text.isBlank()) null else engine.handle(text, null)
            report("$file ($millis ms): \"$text\" -> ${reply?.status} ${reply?.actionId.orEmpty()} $did")
        }
    }

    /** No Hindi or Telugu recordings exist on a computer without those voices; check the models run. */
    @Test
    fun hindiAndTeluguModelsLoadAndRun() {
        val samples = if (names("en_sample").isNotEmpty()) wav("en_sample.wav") else FloatArray(32_000)
        for (language in listOf("hi", "te")) {
            val (_, loading) = transcribe(language, samples)
            val (text, again) = transcribe(language, samples)
            report("$language: first run $loading ms, second $again ms, ${samples.size / 16} ms of English audio gave \"$text\"")
        }
    }

    /** Uses this device's own Hindi and Telugu voices, only if they work without a network. */
    @Test
    fun hindiAndTeluguFromTheDevicesOwnVoices() {
        val ready = CountDownLatch(1)
        var status = TextToSpeech.ERROR
        val tts = TextToSpeech(app) { status = it; ready.countDown() }
        try {
            assumeTrue("no text-to-speech engine", ready.await(20, TimeUnit.SECONDS) && status == TextToSpeech.SUCCESS)
            var spoken = 0
            for ((language, sentences) in mapOf(
                "hi" to listOf("आज की विज़िट दिखाओ", "बच्चा सांस नहीं ले रहा है", "बीपी एक सौ पचास बटा सौ दर्ज करो"),
                "te" to listOf("ఈ రోజు విజిట్లు చూపించు", "బిడ్డ ఊపిరి తీసుకోవడం లేదు", "బీపీ నూట యాభై బై వంద నమోదు చేయి")
            )) {
                val voice = runCatching {
                    tts.voices?.firstOrNull {
                        it.locale.language == language && !it.isNetworkConnectionRequired &&
                            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features
                    }
                }.getOrNull()
                if (voice == null) {
                    report("$language: no offline voice on this device")
                    continue
                }
                tts.language = Locale(language, "IN")
                tts.voice = voice
                sentences.forEachIndexed { index, sentence ->
                    val file = File(app.cacheDir, "$language$index.wav")
                    val done = CountDownLatch(1)
                    var failed = false
                    tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit
                        override fun onDone(utteranceId: String?) = done.countDown()

                        @Deprecated("Replaced by onError with a code")
                        override fun onError(utteranceId: String?) {
                            failed = true
                            done.countDown()
                        }
                    })
                    tts.synthesizeToFile(sentence, Bundle(), file, file.name)
                    if (done.await(30, TimeUnit.SECONDS) && !failed && file.length() > 1000) {
                        val (text, millis) = transcribe(language, decodeWav(file.readBytes()))
                        report("$language ($millis ms) said \"$sentence\" heard \"${SpokenNumbers.toDigits(text)}\"")
                        spoken++
                    } else {
                        report("$language: the voice could not make audio for \"$sentence\"")
                    }
                    file.delete()
                }
            }
            assumeTrue("no Hindi or Telugu audio could be made", spoken > 0)
        } finally {
            tts.shutdown()
        }
    }

    /**
     * Other speech must never wake the app. Hearing the phrase is only held to a floor, because the
     * model misses some voices altogether; the report gives the count for each voice.
     */
    @Test
    fun wakeWordIsMostlyHeardAndOtherSpeechIsNot() {
        val wake = names("wake_")
        val others = names("nowake_") + names("cmd_")
        assumeTrue("no wake-word model in this build", WakeWord.isPackaged(app))
        assumeTrue(wake.isNotEmpty())
        val silence = FloatArray(16_000)
        fun heard(file: String) = WakeWord.detects(app, silence + wav(file) + silence)
        val hits = wake.filter(::heard)
        val mistaken = others.filter(::heard)
        val voices = wake.groupBy { it.split('_')[2] }
            .map { (voice, files) -> "$voice ${files.count { it in hits }}/${files.size}" }
        report("wake word: heard ${hits.size} of ${wake.size} $voices")
        report("wake word: fired on ${mistaken.size} of ${others.size} other recordings $mistaken")
        assertEquals("false alarms", emptyList<String>(), mistaken)
        assertTrue("heard only ${hits.size} of ${wake.size}", hits.size * 2 >= wake.size)
    }

    private companion object {
        const val TAG = "SakhiVoiceTest"
    }
}
