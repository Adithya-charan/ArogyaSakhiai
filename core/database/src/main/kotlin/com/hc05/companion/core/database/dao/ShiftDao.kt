package com.hc05.companion.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.hc05.companion.core.database.entity.*

@Dao
interface ShiftDao {
    @Query("SELECT * FROM shift_record_state") fun recordStates(): List<ShiftRecordStateEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun putRecordStates(rows: List<ShiftRecordStateEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun putExport(row: ShiftExportEntity)
    @Query("SELECT * FROM shift_exports ORDER BY createdAt DESC") fun exports(): List<ShiftExportEntity>
    @Query("SELECT * FROM shift_exports WHERE packageId = :id") fun export(id: String): ShiftExportEntity?
    @Query("UPDATE shift_exports SET status = :status WHERE packageId = :id") fun setStatus(id: String, status: String)
    @Query("UPDATE shift_exports SET reviewStatus = :rs, reviewNote = :note WHERE packageId = :id") fun setReview(id: String, rs: String, note: String)
    @Query("UPDATE shift_exports SET status = :status, ackStatus = :ackStatus, ackApplied = :a, ackDuplicate = :d, ackConflict = :c, ackRejected = :r, ackAt = :at WHERE packageId = :id")
    fun setAck(id: String, status: String, ackStatus: String, a: Int, d: Int, c: Int, r: Int, at: Long)

    @Query("SELECT * FROM households") fun households(): List<HouseholdEntity>
    @Query("SELECT * FROM household_members") fun members(): List<HouseholdMemberEntity>
    @Query("SELECT * FROM visit_tasks") fun visits(): List<VisitTaskEntity>
    @Query("SELECT * FROM appointments") fun appointments(): List<AppointmentEntity>
    @Query("SELECT * FROM referral_records") fun referrals(): List<ReferralRecordEntity>

    // ANM side: shift data received directly from an ASHA phone.
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun putReceivedShift(row: ReceivedShiftEntity): Long
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun putReceivedRecords(rows: List<ReceivedShiftRecordEntity>)
    @Query("SELECT * FROM received_shifts ORDER BY receivedAt DESC") fun receivedShifts(): List<ReceivedShiftEntity>
    @Query("SELECT * FROM received_shifts WHERE shiftKey = :key") fun receivedShift(key: String): ReceivedShiftEntity?
    @Query("SELECT * FROM received_shift_records WHERE shiftKey = :key AND entityType = :type ORDER BY title") fun receivedRecords(key: String, type: String): List<ReceivedShiftRecordEntity>
}
