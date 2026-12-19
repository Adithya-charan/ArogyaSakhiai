package com.hc05.companion.core.p2p

import java.security.KeyFactory
import java.security.KeyPair
import java.security.spec.PKCS8EncodedKeySpec

/** Wraps secrets with a key that never leaves secure hardware/OS storage (Android Keystore AES-GCM on the phone). */
interface SecretVault {
    fun wrap(plain: ByteArray): ByteArray
    /** null when the wrapping key is gone or invalidated (new lock screen, factory reset, app data restored on another phone). */
    fun unwrap(blob: ByteArray): ByteArray?
}
interface BlobStore { fun read(): ByteArray?; fun write(b: ByteArray); fun clear() }

class MemoryBlobStore : BlobStore { var data: ByteArray? = null
    override fun read() = data; override fun write(b: ByteArray) { data = b }; override fun clear() { data = null } }

/** Test vault: a random AES key held in memory. Different instance = "key invalidated". */
class SoftwareVault(private val key: ByteArray = Crypto.random(32)) : SecretVault {
    override fun wrap(plain: ByteArray) = Crypto.seal(key, plain, "HC-VAULT".toByteArray())
    override fun unwrap(blob: ByteArray) = Crypto.open(key, blob, "HC-VAULT".toByteArray())
}

class KeyInvalidated : Exception("The protected device key is no longer usable; pairings must be redone")

/**
 * Persists the device identity (EC P-256 key pair + ids) only as ciphertext under [vault].
 * Layout of the plaintext: deviceId | workerId | role | pkcs8 private key.
 */
class IdentityStore(private val vault: SecretVault, private val blobs: BlobStore) {
    fun exists() = blobs.read() != null

    fun create(deviceId: String, workerId: String, role: Role): DeviceIdentity {
        val kp = Crypto.newKeyPair()
        val o = java.io.ByteArrayOutputStream(); val d = java.io.DataOutputStream(o)
        d.writeUTF(deviceId); d.writeUTF(workerId); d.writeUTF(role.name); val pk = kp.private.encoded; d.writeInt(pk.size); d.write(pk); d.writeInt(kp.public.encoded.size); d.write(kp.public.encoded)
        blobs.write(vault.wrap(o.toByteArray()))
        return DeviceIdentity(deviceId, workerId, role, kp)
    }

    /** @throws KeyInvalidated if the stored blob cannot be opened or is corrupt. */
    fun load(): DeviceIdentity {
        val blob = blobs.read() ?: throw KeyInvalidated()
        val plain = vault.unwrap(blob) ?: throw KeyInvalidated()
        return try {
            val i = java.io.DataInputStream(plain.inputStream())
            val id = i.readUTF(); val w = i.readUTF(); val r = Role.valueOf(i.readUTF())
            val pk = ByteArray(i.readInt()).also { i.readFully(it) }; val pub = ByteArray(i.readInt()).also { i.readFully(it) }
            DeviceIdentity(id, w, r, KeyPair(Crypto.publicKey(pub), KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(pk))))
        } catch (e: Exception) { throw KeyInvalidated() }
    }

    /** Recovery: discard the unusable identity. Caller must also revoke every pairing (peers hold the old public key). */
    fun reset() = blobs.clear()
}
