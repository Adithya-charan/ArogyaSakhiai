package com.hc05.companion.ui.voice

import android.content.Context
import android.util.Log
import java.io.File
import java.security.MessageDigest

/**
 * Hindi and Telugu speech models can be left out of the APK (build with -PlightVoice=true) and installed later from a folder,
 * for example copied over USB to  Android/data/com.hc05.companion/files/voice-pack/<hi|te>/ .
 * Every file is checked against the SHA-256 pinned below before it is accepted, then kept in private storage.
 * Nothing is downloaded: after the pack is installed the app works fully offline.
 */
internal object VoicePacks {
    private const val TAG = "VoicePacks"

    private val PINNED: Map<String, Map<String, String>> = mapOf(
        "hi" to mapOf(
            "model.int8.onnx" to "3db6505d5b03fe003b031daa646cab6b36dbd61ac0caed0da417b670b35797ec",
            "tokens.txt" to "152e58dc9469feb8f74fb006245616ad7cd91b3f7a5ace72ec53f970db10c981"
        ),
        "te" to mapOf(
            "model.int8.onnx" to "33708e72e55629c23591dbedc3917c5e19796afbcb696c324cb1ac32f2a912e5",
            "tokens.txt" to "dc0b7bbb9eca8d3c8aebf1eb86e3144c90d692b4008cf5a32d46437b942b23ac"
        )
    )

    fun installedDir(context: Context, language: String) = File(context.filesDir, "voice-pack/$language")

    fun isInstalled(context: Context, language: String): Boolean {
        val files = PINNED[language] ?: return false
        return files.keys.all { File(installedDir(context, language), it).isFile } && File(installedDir(context, language), ".verified").isFile
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input -> val buffer = ByteArray(1 shl 16); while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) } }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** True when every file of [language] in [source] matches its pinned checksum and was copied in. A bad file installs nothing. */
    fun install(context: Context, language: String, source: File): Boolean {
        val files = PINNED[language] ?: return false
        if (files.keys.any { !File(source, it).isFile }) return false
        val bad = files.filter { (name, hash) -> sha256(File(source, name)) != hash }
        if (bad.isNotEmpty()) { Log.w(TAG, "$language: checksum mismatch for ${bad.keys}"); return false }
        val target = installedDir(context, language).apply { deleteRecursively(); mkdirs() }
        files.keys.forEach { File(source, it).copyTo(File(target, it), overwrite = true) }
        File(target, ".verified").writeText("ok")
        return true
    }

    /** Looks for a pack the user copied to the app's external files folder. Slow: call off the main thread. */
    fun importWaitingPacks(context: Context) {
        val root = context.getExternalFilesDir("voice-pack") ?: return
        PINNED.keys.filter { !isInstalled(context, it) }.forEach { language ->
            val folder = File(root, language)
            if (folder.isDirectory && install(context, language, folder)) Log.i(TAG, "$language voice pack installed")
        }
    }
}
