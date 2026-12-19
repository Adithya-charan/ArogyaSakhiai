package com.hc05.companion.core.p2p

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

enum class MessageType { CONNECTION_TEST, REFERRAL, HOUSEHOLD_UPDATE, PREGNANCY_UPDATE, NEWBORN_UPDATE, IMMUNISATION_UPDATE, FOLLOW_UP_UPDATE, PROTOCOL_PACKAGE, LEARNING_PACKAGE, ACKNOWLEDGEMENT, SHIFT_DATA, NOTICE }
enum class TransferStatus { PENDING, IN_PROGRESS, DELIVERED, ACKNOWLEDGED, FAILED }

class RejectedMessage(val reason: String) : Exception(reason)

/** Envelope fields in the order required by the spec. The header is authenticated (AES-GCM AAD); only the payload is secret. */
data class Envelope(
    val messageId: String, val senderDeviceId: String, val senderWorkerId: String, val recipientDeviceId: String,
    val messageType: MessageType, val schemaVersion: Int, val createdAt: Long, val expiryTime: Long,
    val encryptedPayload: ByteArray, val sequence: Long, val integrityMetadata: String, val transferStatus: TransferStatus = TransferStatus.PENDING,
) {
    fun header(): ByteArray = "$messageId|$senderDeviceId|$senderWorkerId|$recipientDeviceId|${messageType.name}|$schemaVersion|$createdAt|$expiryTime|$sequence".toByteArray()

    fun encode(): ByteArray {
        val bo = ByteArrayOutputStream(); val o = DataOutputStream(bo)
        o.writeInt(MAGIC)
        listOf(messageId, senderDeviceId, senderWorkerId, recipientDeviceId, messageType.name, integrityMetadata).forEach { o.writeUTF(it) }
        o.writeInt(schemaVersion); o.writeLong(createdAt); o.writeLong(expiryTime); o.writeLong(sequence)
        o.writeInt(encryptedPayload.size); o.write(encryptedPayload); o.flush()
        return bo.toByteArray()
    }

    companion object {
        const val MAGIC = 0x48433031
        const val SCHEMA = 1
        const val MAX_PAYLOAD = 8 * 1024 * 1024

        /** Strict parse: truncated, oversized or unknown-type input is rejected, never partially accepted. */
        fun decode(bytes: ByteArray): Envelope = try {
            val i = DataInputStream(ByteArrayInputStream(bytes))
            if (i.readInt() != MAGIC) throw RejectedMessage("bad magic")
            val id = i.readUTF(); val sd = i.readUTF(); val sw = i.readUTF(); val rd = i.readUTF(); val t = i.readUTF(); val integ = i.readUTF()
            val type = MessageType.values().firstOrNull { it.name == t } ?: throw RejectedMessage("unsupported message type")
            val schema = i.readInt(); val created = i.readLong(); val expiry = i.readLong(); val seq = i.readLong()
            val n = i.readInt(); if (n < 0 || n > MAX_PAYLOAD) throw RejectedMessage("bad payload length")
            val p = ByteArray(n); i.readFully(p)
            if (i.available() != 0) throw RejectedMessage("trailing bytes")
            Envelope(id, sd, sw, rd, type, schema, created, expiry, p, seq, integ)
        } catch (e: RejectedMessage) { throw e } catch (e: Exception) { throw RejectedMessage("malformed or truncated message") }

        fun validateFields(e: Envelope, now: Long) {
            if (e.schemaVersion != SCHEMA) throw RejectedMessage("unsupported schema version ${e.schemaVersion}")
            if (e.messageId.isBlank() || e.senderDeviceId.isBlank() || e.recipientDeviceId.isBlank() || e.senderWorkerId.isBlank()) throw RejectedMessage("missing field")
            if (e.expiryTime <= now) throw RejectedMessage("message expired")
            if (e.createdAt > now + 5 * 60_000) throw RejectedMessage("created in the future")
            if (e.expiryTime <= e.createdAt) throw RejectedMessage("expiry before creation")
        }
    }
}

object Seal {
    fun build(session: Session, from: DeviceIdentity, to: String, type: MessageType, payload: ByteArray, id: String, seq: Long, now: Long, ttlMs: Long = 7L * 86_400_000): Envelope {
        val base = Envelope(id, from.deviceId, from.workerId, to, type, Envelope.SCHEMA, now, now + ttlMs, ByteArray(0), seq, "AES-256-GCM/hdr-aad")
        return base.copy(encryptedPayload = Crypto.seal(session.key, payload, base.header()))
    }
    /** Returns the plaintext payload, or throws [RejectedMessage] (tamper, wrong key, header change). */
    fun open(session: Session, e: Envelope): ByteArray =
        Crypto.open(session.key, e.encryptedPayload, e.header()) ?: throw RejectedMessage("authentication failed (tampered or wrong key)")
}
