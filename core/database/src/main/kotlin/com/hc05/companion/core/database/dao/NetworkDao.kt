package com.hc05.companion.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.hc05.companion.core.database.entity.*

/** All persistence for the offline network. Methods are synchronous: callers run on the transport/IO thread, never the UI thread. */
@Dao
interface NetworkDao {
    // transfer queue (outgoing, incoming-log and relay rows share one table; `direction` = OUT | IN | RELAY)
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertMessage(m: TransferMessageEntity): Long
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun upsertMessage(m: TransferMessageEntity)
    @Query("SELECT * FROM transfer_messages WHERE messageId = :id") fun message(id: String): TransferMessageEntity?
    @Query("SELECT * FROM transfer_messages ORDER BY createdAt") fun allMessages(): List<TransferMessageEntity>
    @Query("SELECT * FROM transfer_messages WHERE status = :status ORDER BY createdAt DESC") fun messagesByStatus(status: String): List<TransferMessageEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertAttempt(a: TransferAttemptEntity): Long
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun upsertAck(a: TransferAckEntity)
    @Query("DELETE FROM transfer_messages WHERE status = 'ACKNOWLEDGED' AND createdAt < :before") fun purgeAcknowledged(before: Long): Int

    // duplicate + replay protection
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertSeen(s: SeenMessageEntity): Long
    @Query("SELECT COUNT(*) FROM seen_messages WHERE messageId = :id") fun seenCount(id: String): Int
    @Query("SELECT lastSequence FROM sender_sequences WHERE senderDeviceId = :d") fun lastSequence(d: String): Long?
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun upsertSequence(s: SenderSequenceEntity)

    // devices and trust
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun upsertDevice(d: RegisteredDeviceEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun upsertTrust(t: TrustedDeviceEntity)
    @Query("SELECT * FROM registered_devices WHERE deviceId = :id") fun device(id: String): RegisteredDeviceEntity?
    @Query("SELECT * FROM trusted_devices WHERE deviceId = :id") fun trust(id: String): TrustedDeviceEntity?
    @Query("DELETE FROM trusted_devices WHERE deviceId = :id") fun revokeTrust(id: String): Int
    @Query("DELETE FROM trusted_devices") fun revokeAllTrust(): Int
    @Query("SELECT d.* FROM registered_devices d INNER JOIN trusted_devices t ON t.deviceId = d.deviceId ORDER BY t.pairedAt DESC") fun trustedDevices(): List<RegisteredDeviceEntity>

    // referrals
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertReferral(r: ReferralRecordEntity): Long
    @Query("UPDATE referral_records SET status = :status, updatedAt = :at WHERE referralId = :id") fun setReferralStatus(id: String, status: String, at: Long): Int
    @Query("SELECT * FROM referral_records WHERE referralId = :id") fun referral(id: String): ReferralRecordEntity?
    @Query("SELECT * FROM referral_records ORDER BY createdAt DESC") fun referrals(): List<ReferralRecordEntity>
    @Query("SELECT COUNT(*) FROM referral_records WHERE referralId = :id") fun referralCount(id: String): Int

    // household updates, conflicts, follow-ups
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertUpdateEvent(e: HouseholdUpdateEventEntity): Long
    @Query("SELECT * FROM household_update_events WHERE entityId = :entityId ORDER BY revision, timestamp") fun updateEvents(entityId: String): List<HouseholdUpdateEventEntity>
    @Query("SELECT * FROM household_update_events ORDER BY timestamp DESC LIMIT :n") fun recentUpdateEvents(n: Int): List<HouseholdUpdateEventEntity>
    @Query("UPDATE household_update_events SET validationStatus = :status WHERE updateId = :id") fun setUpdateStatus(id: String, status: String): Int
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun upsertConflict(c: ConflictRecordEntity)
    @Query("SELECT * FROM conflict_records WHERE resolved = 0 ORDER BY detectedAt DESC") fun openConflicts(): List<ConflictRecordEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertFollowUp(e: FollowUpEventEntity): Long
    @Query("SELECT * FROM follow_up_events WHERE itemCode = :referralId ORDER BY timestamp") fun followUpsFor(referralId: String): List<FollowUpEventEntity>

    // audit (never contains patient details: ids and actions only)
    @Insert fun audit(e: AuditEventEntity): Long
    @Query("SELECT * FROM audit_events ORDER BY id DESC LIMIT :n") fun recentAudit(n: Int): List<AuditEventEntity>
}
