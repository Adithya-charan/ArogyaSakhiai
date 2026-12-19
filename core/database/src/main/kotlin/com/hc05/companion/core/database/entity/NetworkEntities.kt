package com.hc05.companion.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Offline healthcare network tables (schema v5). No patient names are stored in transfer tables; payloads are ciphertext. */

@Entity(tableName = "registered_devices")
data class RegisteredDeviceEntity(@PrimaryKey val deviceId: String, val workerId: String, val role: String, val publicKeyHex: String, val createdAt: Long)

@Entity(tableName = "trusted_devices", foreignKeys = [ForeignKey(RegisteredDeviceEntity::class, ["deviceId"], ["deviceId"], onDelete = ForeignKey.CASCADE)])
data class TrustedDeviceEntity(@PrimaryKey val deviceId: String, val pairedAt: Long, val approvedByUser: Boolean, val verificationCode: String)

@Entity(tableName = "transfer_messages", indices = [Index("status", "nextAttemptAt"), Index("recipientDeviceId")])
data class TransferMessageEntity(
    @PrimaryKey val messageId: String, val senderDeviceId: String, val recipientDeviceId: String, val messageType: String,
    val schemaVersion: Int, val createdAt: Long, val expiryTime: Long, val sequence: Long,
    val envelope: ByteArray, val status: String, val attempts: Int, val nextAttemptAt: Long,
    val lastError: String?, val urgent: Boolean, val direction: String,
)

@Entity(tableName = "transfer_attempts", foreignKeys = [ForeignKey(TransferMessageEntity::class, ["messageId"], ["messageId"], onDelete = ForeignKey.CASCADE)], indices = [Index("messageId")])
data class TransferAttemptEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val messageId: String, val startedAt: Long, val outcome: String, val durationMs: Long, val bytes: Long)

@Entity(tableName = "transfer_acknowledgements", foreignKeys = [ForeignKey(TransferMessageEntity::class, ["messageId"], ["messageId"], onDelete = ForeignKey.CASCADE)])
data class TransferAckEntity(@PrimaryKey val messageId: String, val ackMessageId: String, val receivedAt: Long)

/** Ids already processed, so a repeated delivery is dropped; also the last sequence per sender for replay protection. */
@Entity(tableName = "seen_messages") data class SeenMessageEntity(@PrimaryKey val messageId: String, val seenAt: Long)
@Entity(tableName = "sender_sequences") data class SenderSequenceEntity(@PrimaryKey val senderDeviceId: String, val lastSequence: Long)

@Entity(tableName = "relay_queue", indices = [Index("finalRecipientDeviceId")])
data class RelayQueueEntity(@PrimaryKey val messageId: String, val finalRecipientDeviceId: String, val heldSince: Long, val expiryTime: Long, val envelope: ByteArray)

@Entity(tableName = "referral_records", indices = [Index("status"), Index("memberRef")])
data class ReferralRecordEntity(
    @PrimaryKey val referralId: String, val memberRef: String, val reason: String, val protocolSection: String?, val urgent: Boolean,
    val creatorWorkerId: String, val recipientWorkerId: String, val status: String, val createdAt: Long, val updatedAt: Long,
)

@Entity(tableName = "household_update_events", indices = [Index("entityId", "revision"), Index("validationStatus")])
data class HouseholdUpdateEventEntity(
    @PrimaryKey val updateId: String, val entityId: String, val senderWorkerId: String, val timestamp: Long, val revision: Int, val baseRevision: Int,
    val kind: String, val data: String, val provenance: String, val validationStatus: String,
)

@Entity(tableName = "follow_up_events", indices = [Index("memberRef")])
data class FollowUpEventEntity(@PrimaryKey val eventId: String, val memberRef: String, val itemCode: String, val action: String, val dueDate: String?, val workerId: String, val timestamp: Long)

@Entity(tableName = "conflict_records", indices = [Index("entityId")])
data class ConflictRecordEntity(@PrimaryKey val conflictId: String, val entityId: String, val versionUpdateIds: String, val resolved: Boolean, val resolvedBy: String?, val chosenUpdateId: String?, val detectedAt: Long)

@Entity(tableName = "audit_events", indices = [Index("at")])
data class AuditEventEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val at: Long, val actorWorkerId: String, val action: String, val subjectId: String?, val detail: String?)

@Entity(tableName = "protocol_packages", indices = [Index("packageId", "version", unique = true)])
data class ProtocolPackageEntity(
    @PrimaryKey val key: String, val packageId: String, val version: Int, val source: String, val indexVersion: String, val approval: String,
    val documentHashes: String, val publisherKeyHex: String, val installedAt: Long?, val active: Boolean,
)
