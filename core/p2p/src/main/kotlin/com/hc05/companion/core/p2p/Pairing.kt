package com.hc05.companion.core.p2p

import java.io.DataInputStream
import java.io.DataOutputStream

class PairingException(msg: String) : Exception(msg)

data class PeerIdentity(val deviceId: String, val workerId: String, val role: Role, val publicKey: ByteArray)

/**
 * Pairing over any byte stream (TCP inside the Wi-Fi Direct group on the phone).
 * 1. each side sends its identity + a random nonce
 * 2. both compute the same 6-digit code from the two public keys and show it; the humans compare it (stops a man-in-the-middle)
 * 3. each user explicitly approves; an approval frame is sent with a signature over (peer nonce, both keys) proving key possession
 * 4. only when BOTH approved and signatures verify is the peer returned for storage as trusted
 */
class PairingSession(private val me: DeviceIdentity, private val input: DataInputStream, private val output: DataOutputStream) {
    private val nonce = Crypto.random(16)
    lateinit var peer: PeerIdentity; private set
    private lateinit var peerNonce: ByteArray
    val code: String get() = Crypto.pairingCode(me.publicBytes, peer.publicKey)

    private fun frame(b: ByteArray) { output.writeInt(b.size); output.write(b); output.flush() }
    private fun readFrame(max: Int = 512): ByteArray { val n = input.readInt(); if (n !in 0..max) throw PairingException("bad frame"); return ByteArray(n).also { input.readFully(it) } }

    /** Step 1-2: exchange identities; returns the code both screens must show. */
    fun exchange(): String {
        output.writeUTF("HC-PAIR-1"); output.writeUTF(me.deviceId); output.writeUTF(me.workerId); output.writeUTF(me.role.name); frame(me.publicBytes); frame(nonce)
        if (input.readUTF() != "HC-PAIR-1") throw PairingException("not an Aarogyamitra device")
        val id = input.readUTF(); val w = input.readUTF(); val r = runCatching { Role.valueOf(input.readUTF()) }.getOrElse { throw PairingException("unknown role") }
        val key = readFrame(256); peerNonce = readFrame(32)
        runCatching { Crypto.publicKey(key) }.getOrElse { throw PairingException("invalid public key") }
        if (id.isBlank() || w.isBlank() || id == me.deviceId) throw PairingException("invalid identity")
        peer = PeerIdentity(id, w, r, key)
        return code
    }

    private fun proofBytes(signerNonceOfOther: ByteArray, a: ByteArray, b: ByteArray) = "HC-PAIR-PROOF".toByteArray() + signerNonceOfOther + a + b

    /** Step 3-4. [userApproved] is the explicit tap. Returns the peer on success; throws on refusal, bad proof or peer refusal. */
    fun complete(userApproved: Boolean): PeerIdentity {
        if (!userApproved) { output.writeUTF("DENY"); output.flush(); throw PairingException("you declined the pairing") }
        output.writeUTF("APPROVE"); frame(Crypto.sign(me.keys.private, proofBytes(peerNonce, me.publicBytes, peer.publicKey))); output.flush()
        val verdict = input.readUTF()
        if (verdict != "APPROVE") throw PairingException("the other user declined the pairing")
        val sig = readFrame(256)
        if (!Crypto.verify(Crypto.publicKey(peer.publicKey), proofBytes(nonce, peer.publicKey, me.publicBytes), sig)) throw PairingException("peer could not prove it owns its key")
        return peer
    }
}

fun TrustStore.savePaired(p: PeerIdentity) = save(TrustedDevice(p.deviceId, p.workerId, p.role, p.publicKey, true))
