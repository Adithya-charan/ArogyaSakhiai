package com.hc05.companion.core.p2p

import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Only standard primitives: ECDH P-256, ECDSA, HKDF-SHA256 (RFC 5869), AES-256-GCM. */
object Crypto {
    private val rng = SecureRandom()

    fun newKeyPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    fun publicKey(encoded: ByteArray): PublicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(encoded))
    fun random(n: Int) = ByteArray(n).also { rng.nextBytes(it) }
    fun sha256(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(b)
    fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    fun sign(key: java.security.PrivateKey, data: ByteArray): ByteArray = Signature.getInstance("SHA256withECDSA").run { initSign(key); update(data); sign() }
    fun verify(pub: PublicKey, data: ByteArray, sig: ByteArray): Boolean =
        runCatching { Signature.getInstance("SHA256withECDSA").run { initVerify(pub); update(data); verify(sig) } }.getOrDefault(false)

    fun ecdh(priv: java.security.PrivateKey, peer: PublicKey): ByteArray = KeyAgreement.getInstance("ECDH").run { init(priv); doPhase(peer, true); generateSecret() }

    private fun hmac(key: ByteArray, data: ByteArray) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }

    fun hkdf(secret: ByteArray, salt: ByteArray, info: ByteArray, length: Int = 32): ByteArray {
        val prk = hmac(if (salt.isEmpty()) ByteArray(32) else salt, secret)
        var t = ByteArray(0); val out = java.io.ByteArrayOutputStream(); var i = 1
        while (out.size() < length) { t = hmac(prk, t + info + byteArrayOf(i.toByte())); out.write(t); i++ }
        return out.toByteArray().copyOf(length)
    }

    /** Output = 12-byte random nonce || ciphertext+tag. [aad] is authenticated, not encrypted. */
    fun seal(key: ByteArray, plain: ByteArray, aad: ByteArray): ByteArray {
        val nonce = random(12)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce)); updateAAD(aad) }
        return nonce + c.doFinal(plain)
    }

    /** Returns null on any tamper (wrong key, changed ciphertext, changed AAD). */
    fun open(key: ByteArray, sealed: ByteArray, aad: ByteArray): ByteArray? = runCatching {
        require(sealed.size > 28)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, sealed.copyOfRange(0, 12))); updateAAD(aad) }
        c.doFinal(sealed, 12, sealed.size - 12)
    }.getOrNull()

    /** 6-digit code both users compare on screen (short authentication string) when pairing. */
    fun pairingCode(pubA: ByteArray, pubB: ByteArray): String {
        val (x, y) = listOf(pubA, pubB).sortedWith { a, b -> hex(a).compareTo(hex(b)) }
        val h = sha256(x + y)
        val n = ((h[0].toInt() and 0xff) shl 16 or ((h[1].toInt() and 0xff) shl 8) or (h[2].toInt() and 0xff)) % 1_000_000
        return "%06d".format(n)
    }
}
