package com.hc05.companion.network

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.hc05.companion.core.p2p.BlobStore
import com.hc05.companion.core.p2p.SecretVault
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-256-GCM key generated inside the Android Keystore (non-exportable). It only wraps the device identity key pair, so the
 * identity private key is never written to disk in plaintext. If the system invalidates the key (lock-screen reset, restored data), unwrap returns null.
 * Limitation: while in use the EC private key is a normal in-memory object (software EC), it is protected at rest, not inside the secure element.
 */
class KeystoreVault(private val alias: String = "hc_identity_wrap") : SecretVault {
    private fun key(create: Boolean): SecretKey? {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        if (!create) return null
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        return g.generateKey()
    }

    override fun wrap(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(true)) }
        return byteArrayOf(c.iv.size.toByte()) + c.iv + c.doFinal(plain)
    }

    override fun unwrap(blob: ByteArray): ByteArray? = runCatching {
        val k = key(false) ?: return null
        val n = blob[0].toInt(); val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, blob, 1, n)) }
        c.doFinal(blob, 1 + n, blob.size - 1 - n)
    }.getOrNull()

    fun deleteKey() { runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias) } }
}

/** Ciphertext file in noBackupFilesDir (excluded from backup; also allowBackup=false). */
class FileBlobStore(context: Context, name: String = "device_identity.bin") : BlobStore {
    private val f = File(context.noBackupFilesDir, name)
    override fun read() = if (f.exists()) f.readBytes() else null
    override fun write(b: ByteArray) { val t = File(f.path + ".tmp"); t.writeBytes(b); if (!t.renameTo(f)) { f.writeBytes(b); t.delete() } }
    override fun clear() { f.delete() }
}
