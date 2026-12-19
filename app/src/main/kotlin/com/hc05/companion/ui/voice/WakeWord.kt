package com.hc05.companion.ui.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.util.concurrent.Executors

/**
 * Listens for "Hey Vaani" with a small keyword model. Audio is checked on the phone and thrown away;
 * it runs only while a screen of this app is showing.
 */
internal object WakeWord {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var generation = 0

    // Created on the worker thread and kept: it is small, and listening restarts often.
    private var spotter: KeywordSpotter? = null

    fun isPackaged(context: Context): Boolean =
        runCatching { context.assets.list("voice/kws")?.contains("keywords.txt") == true }.getOrDefault(false)

    fun start(context: Context, onHeard: () -> Unit) {
        val app = context.applicationContext
        val id = ++generation
        worker.execute {
            if (generation != id) return@execute
            runCatching {
                val engine = spotter(app)
                val stream = engine.createStream()
                try {
                    VoiceMic.capture(keepGoing = { generation == id }) { frame, length ->
                        if (heard(engine, stream, frame.copyOf(length))) {
                            main.post { if (generation == id) onHeard() }
                        }
                        true
                    }
                } finally {
                    stream.release()
                }
            }.onFailure { Log.w("SakhiVoice", "wake word stopped", it) }
        }
    }

    fun stop() {
        generation++
    }

    /** Whether [samples] (16 kHz) contain the wake phrase. Used by tests; never on the main thread. */
    fun detects(context: Context, samples: FloatArray): Boolean = worker.submit<Boolean> {
        val engine = spotter(context.applicationContext)
        val stream = engine.createStream()
        try {
            var found = false
            for (start in samples.indices step 1600) {
                val end = minOf(start + 1600, samples.size)
                if (heard(engine, stream, samples.copyOfRange(start, end))) found = true
            }
            found
        } finally {
            stream.release()
        }
    }.get()

    private fun heard(engine: KeywordSpotter, stream: OnlineStream, frame: FloatArray): Boolean {
        stream.acceptWaveform(frame, VoiceMic.SAMPLE_RATE)
        var found = false
        while (engine.isReady(stream)) {
            engine.decode(stream)
            if (engine.getResult(stream).keyword.isNotEmpty()) {
                engine.reset(stream)
                found = true
            }
        }
        return found
    }

    private fun spotter(context: Context): KeywordSpotter = spotter ?: KeywordSpotter(
        assetManager = context.assets,
        config = KeywordSpotterConfig(
            featConfig = FeatureConfig(sampleRate = VoiceMic.SAMPLE_RATE, featureDim = 80),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = "voice/kws/encoder.int8.onnx",
                    decoder = "voice/kws/decoder.onnx",
                    joiner = "voice/kws/joiner.int8.onnx"
                ),
                tokens = "voice/kws/tokens.txt",
                numThreads = 1,
                modelType = "zipformer2"
            ),
            keywordsFile = "voice/kws/keywords.txt",
            // Chosen on computer voices (tools/make_test_audio.ps1): the most clips heard with no
            // false wake. Lower thresholds also wake on "Hey Vinay". Re-check with real voices.
            keywordsScore = 2.5f,
            keywordsThreshold = 0.2f
        )
    ).also { spotter = it }
}

/**
 * Keeps the wake word running exactly while it may: switched on, this app on screen, the microphone
 * allowed, and nobody else recording or speaking. Returns true while it is listening.
 */
@Composable
internal fun rememberWakeWord(enabled: Boolean, onHeard: () -> Unit): Boolean {
    val context = LocalContext.current
    val currentOnHeard by rememberUpdatedState(onHeard)
    val packaged = remember(context) { WakeWord.isPackaged(context) }
    var resumed by remember { mutableStateOf(false) }
    var allowed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        onPauseOrDispose { resumed = false }
    }
    // The permission can also be granted from inside the app, without leaving it.
    if (enabled && !allowed) {
        allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }
    val active = enabled && packaged && resumed && allowed && !VoiceMic.recording && VoiceMic.speaking == 0
    DisposableEffect(active) {
        if (active) WakeWord.start(context) { currentOnHeard() }
        onDispose { WakeWord.stop() }
    }
    return active
}
