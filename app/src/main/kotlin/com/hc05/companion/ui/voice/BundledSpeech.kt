package com.hc05.companion.ui.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.SpeechRecognizer
import android.util.Log
import com.hc05.companion.core.ai.runtime.voice.SpeechEndpointer
import com.hc05.companion.core.ai.runtime.voice.SpokenNumbers
import com.k2fsa.sherpa.onnx.KaldiModelConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

private const val TAG = "SakhiVoice"

/**
 * The speech models packaged inside the app (see tools/prepare_voice_models.py). One language is held
 * in memory at a time and everything runs on the phone.
 */
internal object BundledSpeech {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    // Touched only on the worker thread.
    private var recognizer: OfflineRecognizer? = null
    private var loadedLanguage: String? = null

    fun has(context: Context, language: String): Boolean {
        val file = if (language == "en") "files.list" else "model.int8.onnx"
        return runCatching { context.assets.list("voice/$language")?.contains(file) == true }.getOrDefault(false) ||
            (language != "en" && VoicePacks.isInstalled(context, language))
    }

    private fun packagedInApk(context: Context, language: String) =
        runCatching { context.assets.list("voice/$language")?.contains("model.int8.onnx") == true }.getOrDefault(false)

    fun isPackaged(context: Context): Boolean = listOf("en", "te", "hi").any { has(context, it) }

    /** Loads ahead of time, so the first command does not wait as long. */
    fun warmUp(context: Context, language: String) {
        val app = context.applicationContext
        worker.execute { runCatching { load(app, language) }.onFailure { Log.w(TAG, "load $language failed", it) } }
    }

    /** Gives the words in [samples] (16 kHz, -1..1) on the main thread. */
    fun transcribe(context: Context, language: String, samples: FloatArray, done: (Result<String>) -> Unit) {
        val app = context.applicationContext
        worker.execute {
            val result = runCatching { decode(app, language, samples) }
                .onFailure { Log.w(TAG, "recognition failed for $language", it) }
            main.post { done(result) }
        }
    }

    /** The same, waiting for the answer. Never call it on the main thread. */
    fun transcribeNow(context: Context, language: String, samples: FloatArray): String =
        worker.submit<String> { decode(context.applicationContext, language, samples) }.get()

    /** Frees the model, for example when the app leaves the screen. */
    fun release() {
        worker.execute {
            recognizer?.release()
            recognizer = null
            loadedLanguage = null
        }
    }

    private fun decode(context: Context, language: String, samples: FloatArray): String {
        val engine = load(context, language)
        val stream = engine.createStream()
        try {
            stream.acceptWaveform(samples, VoiceMic.SAMPLE_RATE)
            engine.decode(stream)
            return engine.getResult(stream).text.replace("<unk>", " ").trim().replace(Regex("\\s+"), " ")
        } finally {
            stream.release()
        }
    }

    private fun load(context: Context, language: String): OfflineRecognizer {
        recognizer?.let { if (loadedLanguage == language) return it }
        recognizer?.release()
        recognizer = null
        loadedLanguage = null
        val created = if (language == "en") {
            // This model reads several files itself, so it needs them on disk rather than in the APK.
            val model = OfflineModelConfig(kaldi = KaldiModelConfig(englishDirectory(context).path), numThreads = 2)
            OfflineRecognizer(assetManager = null, config = OfflineRecognizerConfig(modelConfig = model))
        } else if (!packagedInApk(context, language)) {
            // Installed later from a checksum-verified pack (see VoicePacks): plain files, not APK assets.
            val dir = VoicePacks.installedDir(context, language)
            val model = OfflineModelConfig(
                nemo = OfflineNemoEncDecCtcModelConfig(model = File(dir, "model.int8.onnx").path),
                tokens = File(dir, "tokens.txt").path,
                numThreads = 2
            )
            OfflineRecognizer(assetManager = null, config = OfflineRecognizerConfig(modelConfig = model))
        } else {
            val model = OfflineModelConfig(
                nemo = OfflineNemoEncDecCtcModelConfig(model = "voice/$language/model.int8.onnx"),
                tokens = "voice/$language/tokens.txt",
                numThreads = 2
            )
            OfflineRecognizer(assetManager = context.assets, config = OfflineRecognizerConfig(modelConfig = model))
        }
        recognizer = created
        loadedLanguage = language
        return created
    }

    private fun englishDirectory(context: Context): File {
        val target = File(context.filesDir, "voice/en")
        val marker = File(target, ".complete")
        val version = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
        if (marker.isFile && marker.readText() == version) return target
        marker.delete()
        context.assets.open("voice/en/files.list").bufferedReader().use { it.readLines() }
            .filter { it.isNotBlank() }
            .forEach { name ->
                val file = File(target, name)
                file.parentFile?.mkdirs()
                context.assets.open("voice/en/$name").use { input -> file.outputStream().use { input.copyTo(it) } }
            }
        marker.writeText(version)
        return target
    }
}

/** Records one command from the microphone and turns it into words. Call from the main thread. */
internal class CommandRecorder(context: Context) {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val generation = AtomicInteger()

    @Volatile
    private var finishRequested = false
    private var recording = false

    /** The last recording that held speech, kept so it can be read again as another language. Never stored or sent. */
    @Volatile
    var lastSamples: FloatArray? = null
        private set

    fun start(
        language: String,
        onFinal: (String) -> Unit,
        onLevel: (Float) -> Unit,
        onProcessing: () -> Unit,
        onError: (Int) -> Unit
    ) {
        cancel()
        lastSamples = null
        val id = generation.incrementAndGet()
        finishRequested = false
        recording = true
        VoiceMic.recording = true
        BundledSpeech.warmUp(context, language)
        thread(name = "sakhi-mic") {
            val endpointer = SpeechEndpointer()
            val frames = ArrayList<FloatArray>()
            var state = SpeechEndpointer.State.WAITING
            var speechFrame = -1
            val opened = VoiceMic.capture(keepGoing = { generation.get() == id && !finishRequested }) { frame, length ->
                frames.add(frame.copyOf(length))
                state = endpointer.accept(frame, length)
                if (state == SpeechEndpointer.State.SPEAKING && speechFrame < 0) speechFrame = frames.lastIndex
                val level = endpointer.level
                main.post { if (generation.get() == id) onLevel(level) }
                state == SpeechEndpointer.State.WAITING || state == SpeechEndpointer.State.SPEAKING
            }
            // Keep a little before the first loud frame; drop the silence before that.
            val first = if (speechFrame < 0) 0 else maxOf(0, speechFrame - 6)
            val samples = join(frames.subList(first, frames.size))
            // Never the words, only what the recorder decided.
            Log.d(TAG, "recorded ${samples.size / 16} ms, $state")
            main.post {
                if (generation.get() != id) return@post
                recording = false
                VoiceMic.recording = false
                onLevel(0f)
                when {
                    !opened -> onError(SpeechRecognizer.ERROR_AUDIO)
                    // The models invent words from silence, so only recognise when someone spoke.
                    speechFrame < 0 || samples.size < VoiceMic.SAMPLE_RATE / 3 ->
                        onError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                    else -> {
                        onProcessing()
                        lastSamples = samples
                        BundledSpeech.transcribe(context, language, samples) { result ->
                            if (generation.get() != id) return@transcribe
                            result.fold(
                                onSuccess = { onFinal(SpokenNumbers.toDigits(it)) },
                                onFailure = { onError(SpeechRecognizer.ERROR_CLIENT) }
                            )
                        }
                    }
                }
            }
        }
    }

    /** The worker tapped stop: use what has been said so far. False when nothing is being recorded. */
    fun finish(): Boolean {
        if (!recording) return false
        finishRequested = true
        return true
    }

    fun cancel() {
        generation.incrementAndGet()
        if (recording) {
            recording = false
            VoiceMic.recording = false
        }
    }

    private fun join(frames: List<FloatArray>): FloatArray {
        val samples = FloatArray(frames.sumOf { it.size })
        var at = 0
        for (frame in frames) {
            frame.copyInto(samples, at)
            at += frame.size
        }
        return samples
    }
}
