package com.hc05.companion.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Schema v6: what has been exported to the ANM hub. The clinical tables are not touched; a record is "pending" when its current
 * content hash differs from the hash recorded here. Nothing here is ever used to delete local data.
 */
@Entity(tableName = "shift_record_state", primaryKeys = ["entityType", "entityId"])
data class ShiftRecordStateEntity(val entityType: String, val entityId: String, val contentHash: String, val packageId: String, val exportedAt: Long)

/** One end-of-shift package. status: PACKAGE_CREATED, EXPORTED, SUBMITTED (hub reachable), ACKNOWLEDGED, REJECTED, PARTIALLY_IMPORTED. */
@Entity(tableName = "shift_exports", indices = [Index("createdAt")])
data class ShiftExportEntity(
    @PrimaryKey val packageId: String, val shiftId: String, val shiftDate: String, val createdAt: Long, val opCount: Int, val checksum: String,
    val status: String, val filePath: String, val ackStatus: String?, val ackApplied: Int, val ackDuplicate: Int, val ackConflict: Int, val ackRejected: Int, val ackAt: Long?,
    val reviewStatus: String? = null, val reviewNote: String? = null,
)

/** Schema v7: shift data an ANM phone received directly from a paired ASHA phone. shiftKey is the message id, so a resend is never stored twice. */
@Entity(tableName = "received_shifts", indices = [Index("receivedAt")])
data class ReceivedShiftEntity(
    @PrimaryKey val shiftKey: String, val shiftId: String, val shiftDate: String, val senderWorkerId: String, val senderDeviceId: String, val receivedAt: Long,
    val households: Int, val members: Int, val visits: Int, val appointments: Int, val referrals: Int, val total: Int,
)

@Entity(tableName = "received_shift_records", primaryKeys = ["shiftKey", "entityType", "entityId"], indices = [Index("shiftKey", "entityType")])
data class ReceivedShiftRecordEntity(val shiftKey: String, val entityType: String, val entityId: String, val title: String, val detail: String)
