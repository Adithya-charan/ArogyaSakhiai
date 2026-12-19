package com.hc05.companion.core.p2p

import java.security.KeyPair

enum class Role { ASHA, ANM }

/** Identity of one phone. On Android the key pair lives in the Keystore; here it is injected so the logic is testable. */
class DeviceIdentity(val deviceId: String, val workerId: String, val role: Role, val keys: KeyPair) {
    val publicBytes: ByteArray get() = keys.public.encoded
}

data class TrustedDevice(val deviceId: String, val workerId: String, val role: Role, val publicKey: ByteArray, val approvedByUser: Boolean)

/** Devices become trusted only after the user confirmed the pairing code on both phones. */
interface TrustStore {
    fun find(deviceId: String): TrustedDevice?
    fun save(d: TrustedDevice)
}
class MemoryTrustStore : TrustStore {
    private val m = HashMap<String, TrustedDevice>()
    override fun find(deviceId: String) = m[deviceId]
    override fun save(d: TrustedDevice) { m[d.deviceId] = d }
}

class HandshakeException(msg: String) : Exception(msg)

/** What one side sends first. [signature] covers everything else, proving it holds the identity private key. */
class Hello(val deviceId: String, val workerId: String, val role: Role, val identityKey: ByteArray, val ephemeralKey: ByteArray,
            val nonce: ByteArray, val signature: ByteArray) {
    fun signedBytes() = signedBytes(deviceId, workerId, role, identityKey, ephemeralKey, nonce)
    companion object {
        fun signedBytes(deviceId: String, workerId: String, role: Role, idKey: ByteArray, eph: ByteArray, nonce: ByteArray) =
            "HC-HELLO-1|$deviceId|$workerId|${role.name}|".toByteArray() + idKey + eph + nonce
    }
}

class Session(val key: ByteArray, val peer: TrustedDevice, val peerHello: Hello)

class Handshake(private val me: DeviceIdentity, private val trust: TrustStore) {
    private val eph = Crypto.newKeyPair()
    private val nonce = Crypto.random(16)

    fun hello(): Hello = Hello(me.deviceId, me.workerId, me.role, me.publicBytes, eph.public.encoded, nonce,
        Crypto.sign(me.keys.private, Hello.signedBytes(me.deviceId, me.workerId, me.role, me.publicBytes, eph.public.encoded, nonce)))

    /** Verifies the peer is a trusted (user-approved) device with a valid signature, then derives the AES-256 session key. */
    fun finish(theirs: Hello, mine: Hello): Session {
        val trusted = trust.find(theirs.deviceId) ?: throw HandshakeException("device is not paired")
        if (!trusted.approvedByUser) throw HandshakeException("pairing was not approved")
        if (!trusted.publicKey.contentEquals(theirs.identityKey)) throw HandshakeException("identity key does not match the paired key")
        if (trusted.role != theirs.role || trusted.workerId != theirs.workerId) throw HandshakeException("worker identity or role changed")
        if (!Crypto.verify(Crypto.publicKey(theirs.identityKey), theirs.signedBytes(), theirs.signature)) throw HandshakeException("invalid signature")
        val secret = Crypto.ecdh(eph.private, Crypto.publicKey(theirs.ephemeralKey))
        // order both nonces so both sides derive the same salt
        val (a, b) = listOf(mine.nonce, theirs.nonce).sortedWith { x, y -> Crypto.hex(x).compareTo(Crypto.hex(y)) }
        val key = Crypto.hkdf(secret, a + b, "HC-SESSION-1".toByteArray())
        return Session(key, trusted, theirs)
    }
}

/** End-to-end session between original sender and final recipient, used when a relay phone carries the message. */
object E2e {
    fun session(myKeys: java.security.KeyPair, peer: TrustedDevice): Session {
        val secret = Crypto.ecdh(myKeys.private, Crypto.publicKey(peer.publicKey))
        return Session(Crypto.hkdf(secret, ByteArray(0), "HC-E2E-1".toByteArray()), peer, Hello(peer.deviceId, peer.workerId, peer.role, peer.publicKey, ByteArray(0), ByteArray(0), ByteArray(0)))
    }
}
