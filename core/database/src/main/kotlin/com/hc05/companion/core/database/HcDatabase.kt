package com.hc05.companion.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.hc05.companion.core.database.dao.ActivityLogDao
import com.hc05.companion.core.database.dao.AppointmentDao
import com.hc05.companion.core.database.dao.EmergencyReferralDao
import com.hc05.companion.core.database.dao.HouseholdDao
import com.hc05.companion.core.database.dao.ImportedProtocolDao
import com.hc05.companion.core.database.dao.PendingSmsDao
import com.hc05.companion.core.database.dao.ProtocolChunkDao
import com.hc05.companion.core.database.dao.VisitTaskDao
import com.hc05.companion.core.database.dao.WorkerProfileDao
import com.hc05.companion.core.database.entity.ActivityLogEntity
import com.hc05.companion.core.database.entity.ShiftExportEntity
import com.hc05.companion.core.database.entity.ShiftRecordStateEntity
import com.hc05.companion.core.database.entity.AppointmentEntity
import com.hc05.companion.core.database.entity.EmergencyReferralEntity
import com.hc05.companion.core.database.entity.HouseholdEntity
import com.hc05.companion.core.database.entity.HouseholdMemberEntity
import com.hc05.companion.core.database.entity.ImportedProtocolEntity
import com.hc05.companion.core.database.entity.PendingSmsEntity
import com.hc05.companion.core.database.entity.*
import com.hc05.companion.core.database.entity.ProtocolChunkEntity
import com.hc05.companion.core.database.entity.VisitTaskEntity
import com.hc05.companion.core.database.entity.WorkerProfileEntity

@Database(
    entities = [
        WorkerProfileEntity::class,
        HouseholdEntity::class,
        HouseholdMemberEntity::class,
        VisitTaskEntity::class,
        AppointmentEntity::class,
        ActivityLogEntity::class,
        EmergencyReferralEntity::class,
        PendingSmsEntity::class,
        ImportedProtocolEntity::class,
        ProtocolChunkEntity::class,
        RegisteredDeviceEntity::class,
        TrustedDeviceEntity::class,
        TransferMessageEntity::class,
        TransferAttemptEntity::class,
        TransferAckEntity::class,
        SeenMessageEntity::class,
        SenderSequenceEntity::class,
        RelayQueueEntity::class,
        ReferralRecordEntity::class,
        HouseholdUpdateEventEntity::class,
        FollowUpEventEntity::class,
        ConflictRecordEntity::class,
        AuditEventEntity::class,
        ProtocolPackageEntity::class,
        ShiftRecordStateEntity::class,
        ShiftExportEntity::class,
        com.hc05.companion.core.database.entity.ReceivedShiftEntity::class,
        com.hc05.companion.core.database.entity.ReceivedShiftRecordEntity::class
    ],
    version = 7,
    exportSchema = false
)
@TypeConverters(HcTypeConverters::class)
abstract class HcDatabase : RoomDatabase() {
    abstract fun workerProfileDao(): WorkerProfileDao
    abstract fun householdDao(): HouseholdDao
    abstract fun visitTaskDao(): VisitTaskDao
    abstract fun appointmentDao(): AppointmentDao
    abstract fun activityLogDao(): ActivityLogDao
    abstract fun emergencyReferralDao(): EmergencyReferralDao
    abstract fun pendingSmsDao(): PendingSmsDao
    abstract fun importedProtocolDao(): ImportedProtocolDao
    abstract fun protocolChunkDao(): ProtocolChunkDao
    abstract fun networkDao(): com.hc05.companion.core.database.dao.NetworkDao
    abstract fun shiftDao(): com.hc05.companion.core.database.dao.ShiftDao

    companion object {
        private const val DATABASE_NAME = "hc05_field_companion.db"


        /** v5: offline healthcare network tables. Purely additive; existing data is untouched. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                NETWORK_V5_SQL.forEach { db.execSQL(it) }
            }
        }
        /** v6: shift export bookkeeping. Purely additive. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `shift_record_state` (`entityType` TEXT NOT NULL, `entityId` TEXT NOT NULL, `contentHash` TEXT NOT NULL, `packageId` TEXT NOT NULL, `exportedAt` INTEGER NOT NULL, PRIMARY KEY(`entityType`, `entityId`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `shift_exports` (`packageId` TEXT NOT NULL, `shiftId` TEXT NOT NULL, `shiftDate` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `opCount` INTEGER NOT NULL, `checksum` TEXT NOT NULL, `status` TEXT NOT NULL, `filePath` TEXT NOT NULL, `ackStatus` TEXT, `ackApplied` INTEGER NOT NULL, `ackDuplicate` INTEGER NOT NULL, `ackConflict` INTEGER NOT NULL, `ackRejected` INTEGER NOT NULL, `ackAt` INTEGER, `reviewStatus` TEXT, `reviewNote` TEXT, PRIMARY KEY(`packageId`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_shift_exports_createdAt` ON `shift_exports` (`createdAt`)")
            }
        }
        /** v7: shift data received directly from an ASHA phone. Purely additive. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `received_shifts` (`shiftKey` TEXT NOT NULL, `shiftId` TEXT NOT NULL, `shiftDate` TEXT NOT NULL, `senderWorkerId` TEXT NOT NULL, `senderDeviceId` TEXT NOT NULL, `receivedAt` INTEGER NOT NULL, `households` INTEGER NOT NULL, `members` INTEGER NOT NULL, `visits` INTEGER NOT NULL, `appointments` INTEGER NOT NULL, `referrals` INTEGER NOT NULL, `total` INTEGER NOT NULL, PRIMARY KEY(`shiftKey`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_received_shifts_receivedAt` ON `received_shifts` (`receivedAt`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `received_shift_records` (`shiftKey` TEXT NOT NULL, `entityType` TEXT NOT NULL, `entityId` TEXT NOT NULL, `title` TEXT NOT NULL, `detail` TEXT NOT NULL, PRIMARY KEY(`shiftKey`, `entityType`, `entityId`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_received_shift_records_shiftKey_entityType` ON `received_shift_records` (`shiftKey`, `entityType`)")
            }
        }
        private val NETWORK_V5_SQL = listOf(
            "CREATE TABLE IF NOT EXISTS `registered_devices` (`deviceId` TEXT NOT NULL, `workerId` TEXT NOT NULL, `role` TEXT NOT NULL, `publicKeyHex` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`deviceId`))",
            "CREATE TABLE IF NOT EXISTS `trusted_devices` (`deviceId` TEXT NOT NULL, `pairedAt` INTEGER NOT NULL, `approvedByUser` INTEGER NOT NULL, `verificationCode` TEXT NOT NULL, PRIMARY KEY(`deviceId`), FOREIGN KEY(`deviceId`) REFERENCES `registered_devices`(`deviceId`) ON UPDATE NO ACTION ON DELETE CASCADE)",
            "CREATE TABLE IF NOT EXISTS `transfer_messages` (`messageId` TEXT NOT NULL, `senderDeviceId` TEXT NOT NULL, `recipientDeviceId` TEXT NOT NULL, `messageType` TEXT NOT NULL, `schemaVersion` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `expiryTime` INTEGER NOT NULL, `sequence` INTEGER NOT NULL, `envelope` BLOB NOT NULL, `status` TEXT NOT NULL, `attempts` INTEGER NOT NULL, `nextAttemptAt` INTEGER NOT NULL, `lastError` TEXT, `urgent` INTEGER NOT NULL, `direction` TEXT NOT NULL, PRIMARY KEY(`messageId`))",
            "CREATE INDEX IF NOT EXISTS `index_transfer_messages_status_nextAttemptAt` ON `transfer_messages` (`status`, `nextAttemptAt`)",
            "CREATE INDEX IF NOT EXISTS `index_transfer_messages_recipientDeviceId` ON `transfer_messages` (`recipientDeviceId`)",
            "CREATE TABLE IF NOT EXISTS `transfer_attempts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `messageId` TEXT NOT NULL, `startedAt` INTEGER NOT NULL, `outcome` TEXT NOT NULL, `durationMs` INTEGER NOT NULL, `bytes` INTEGER NOT NULL, FOREIGN KEY(`messageId`) REFERENCES `transfer_messages`(`messageId`) ON UPDATE NO ACTION ON DELETE CASCADE)",
            "CREATE INDEX IF NOT EXISTS `index_transfer_attempts_messageId` ON `transfer_attempts` (`messageId`)",
            "CREATE TABLE IF NOT EXISTS `transfer_acknowledgements` (`messageId` TEXT NOT NULL, `ackMessageId` TEXT NOT NULL, `receivedAt` INTEGER NOT NULL, PRIMARY KEY(`messageId`), FOREIGN KEY(`messageId`) REFERENCES `transfer_messages`(`messageId`) ON UPDATE NO ACTION ON DELETE CASCADE)",
            "CREATE TABLE IF NOT EXISTS `seen_messages` (`messageId` TEXT NOT NULL, `seenAt` INTEGER NOT NULL, PRIMARY KEY(`messageId`))",
            "CREATE TABLE IF NOT EXISTS `sender_sequences` (`senderDeviceId` TEXT NOT NULL, `lastSequence` INTEGER NOT NULL, PRIMARY KEY(`senderDeviceId`))",
            "CREATE TABLE IF NOT EXISTS `relay_queue` (`messageId` TEXT NOT NULL, `finalRecipientDeviceId` TEXT NOT NULL, `heldSince` INTEGER NOT NULL, `expiryTime` INTEGER NOT NULL, `envelope` BLOB NOT NULL, PRIMARY KEY(`messageId`))",
            "CREATE INDEX IF NOT EXISTS `index_relay_queue_finalRecipientDeviceId` ON `relay_queue` (`finalRecipientDeviceId`)",
            "CREATE TABLE IF NOT EXISTS `referral_records` (`referralId` TEXT NOT NULL, `memberRef` TEXT NOT NULL, `reason` TEXT NOT NULL, `protocolSection` TEXT, `urgent` INTEGER NOT NULL, `creatorWorkerId` TEXT NOT NULL, `recipientWorkerId` TEXT NOT NULL, `status` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`referralId`))",
            "CREATE INDEX IF NOT EXISTS `index_referral_records_status` ON `referral_records` (`status`)",
            "CREATE INDEX IF NOT EXISTS `index_referral_records_memberRef` ON `referral_records` (`memberRef`)",
            "CREATE TABLE IF NOT EXISTS `household_update_events` (`updateId` TEXT NOT NULL, `entityId` TEXT NOT NULL, `senderWorkerId` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `revision` INTEGER NOT NULL, `baseRevision` INTEGER NOT NULL, `kind` TEXT NOT NULL, `data` TEXT NOT NULL, `provenance` TEXT NOT NULL, `validationStatus` TEXT NOT NULL, PRIMARY KEY(`updateId`))",
            "CREATE INDEX IF NOT EXISTS `index_household_update_events_entityId_revision` ON `household_update_events` (`entityId`, `revision`)",
            "CREATE INDEX IF NOT EXISTS `index_household_update_events_validationStatus` ON `household_update_events` (`validationStatus`)",
            "CREATE TABLE IF NOT EXISTS `follow_up_events` (`eventId` TEXT NOT NULL, `memberRef` TEXT NOT NULL, `itemCode` TEXT NOT NULL, `action` TEXT NOT NULL, `dueDate` TEXT, `workerId` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, PRIMARY KEY(`eventId`))",
            "CREATE INDEX IF NOT EXISTS `index_follow_up_events_memberRef` ON `follow_up_events` (`memberRef`)",
            "CREATE TABLE IF NOT EXISTS `conflict_records` (`conflictId` TEXT NOT NULL, `entityId` TEXT NOT NULL, `versionUpdateIds` TEXT NOT NULL, `resolved` INTEGER NOT NULL, `resolvedBy` TEXT, `chosenUpdateId` TEXT, `detectedAt` INTEGER NOT NULL, PRIMARY KEY(`conflictId`))",
            "CREATE INDEX IF NOT EXISTS `index_conflict_records_entityId` ON `conflict_records` (`entityId`)",
            "CREATE TABLE IF NOT EXISTS `audit_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `at` INTEGER NOT NULL, `actorWorkerId` TEXT NOT NULL, `action` TEXT NOT NULL, `subjectId` TEXT, `detail` TEXT)",
            "CREATE INDEX IF NOT EXISTS `index_audit_events_at` ON `audit_events` (`at`)",
            "CREATE TABLE IF NOT EXISTS `protocol_packages` (`key` TEXT NOT NULL, `packageId` TEXT NOT NULL, `version` INTEGER NOT NULL, `source` TEXT NOT NULL, `indexVersion` TEXT NOT NULL, `approval` TEXT NOT NULL, `documentHashes` TEXT NOT NULL, `publisherKeyHex` TEXT NOT NULL, `installedAt` INTEGER, `active` INTEGER NOT NULL, PRIMARY KEY(`key`))",
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_protocol_packages_packageId_version` ON `protocol_packages` (`packageId`, `version`)",
        )

        /** Adds the due date used by rescheduling; existing visits keep their text labels. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE visit_tasks ADD COLUMN dueEpochDay INTEGER")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `protocol_chunks` (
                        `chunkId` TEXT NOT NULL,
                        `protocolId` TEXT NOT NULL,
                        `protocolCode` TEXT NOT NULL,
                        `documentTitle` TEXT NOT NULL,
                        `sectionId` TEXT NOT NULL,
                        `sectionTitle` TEXT NOT NULL,
                        `pageReference` TEXT,
                        `excerpt` TEXT NOT NULL,
                        `sourceLabel` TEXT NOT NULL,
                        `chunkOrder` INTEGER NOT NULL,
                        `normalizedTokensCsv` TEXT NOT NULL,
                        `int8Scale` REAL NOT NULL DEFAULT 0.0,
                        `int8Vector` BLOB,
                        `isVerifiedOfficial` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`chunkId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_protocol_chunks_protocolId` ON `protocol_chunks` (`protocolId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_protocol_chunks_protocolCode` ON `protocol_chunks` (`protocolCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_protocol_chunks_sectionId` ON `protocol_chunks` (`sectionId`)")
            }
        }

        @Volatile
        private var instance: HcDatabase? = null

        fun getInstance(context: Context): HcDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    HcDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
