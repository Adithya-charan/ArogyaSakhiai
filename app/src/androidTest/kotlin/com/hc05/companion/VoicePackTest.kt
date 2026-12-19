package com.hc05.companion

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** A voice pack with a wrong checksum must be refused and install nothing. (EMULATOR) */
@RunWith(AndroidJUnit4::class)
class VoicePackTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun tamperedPackIsRejectedAndNothingIsInstalled() {
        val dir = File(ctx.cacheDir, "fake-pack/te").apply { deleteRecursively(); mkdirs() }
        File(dir, "model.int8.onnx").writeText("not the real model"); File(dir, "tokens.txt").writeText("x")
        val before = com.hc05.companion.ui.voice.VoicePacks.isInstalled(ctx, "te")
        if (before) return   // a real pack is already installed on this device: do not touch it
        assertFalse(com.hc05.companion.ui.voice.VoicePacks.install(ctx, "te", dir))
        assertFalse(com.hc05.companion.ui.voice.VoicePacks.isInstalled(ctx, "te"))
        assertFalse(File(ctx.filesDir, "voice-pack/te/model.int8.onnx").exists())
    }

    @Test fun missingFilesAreRejected() {
        val dir = File(ctx.cacheDir, "empty-pack").apply { deleteRecursively(); mkdirs() }
        assertFalse(com.hc05.companion.ui.voice.VoicePacks.install(ctx, "hi", dir))
        assertFalse(com.hc05.companion.ui.voice.VoicePacks.install(ctx, "xx", dir))
    }
}
