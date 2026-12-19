package com.hc05.companion.core.database.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import com.hc05.companion.core.database.entity.ActivityLogEntity
import com.hc05.companion.core.database.entity.AppointmentEntity
import com.hc05.companion.core.database.entity.EmergencyReferralEntity
import com.hc05.companion.core.database.entity.HouseholdEntity
import com.hc05.companion.core.database.entity.HouseholdMemberEntity
import com.hc05.companion.core.database.entity.ImportedProtocolEntity
import com.hc05.companion.core.database.entity.PendingSmsEntity
import com.hc05.companion.core.database.entity.ProtocolChunkEntity
import com.hc05.companion.core.database.entity.VisitTaskEntity
import com.hc05.companion.core.database.entity.WorkerProfileEntity
import com.hc05.companion.core.model.SmsDispatchStatus
import kotlinx.coroutines.flow.Flow

data class HouseholdWithMembersRelation(
    @Embedded val household: HouseholdEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "householdId"
    )
    val members: List<HouseholdMemberEntity>
)

@Dao
interface WorkerProfileDao {
    @Query("SELECT * FROM worker_profile LIMIT 1")
    fun observeWorkerProfile(): Flow<WorkerProfileEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWorkerProfile(profile: WorkerProfileEntity)
}

@Dao
interface HouseholdDao {
    @Query("SELECT * FROM households ORDER BY CASE riskLevel WHEN 'HIGH' THEN 0 WHEN 'MODERATE' THEN 1 ELSE 2 END, id ASC")
    fun observeAllHouseholds(): Flow<List<HouseholdEntity>>

    @Transaction
    @Query("SELECT * FROM households WHERE id = :householdId")
    fun observeHouseholdWithMembers(householdId: String): Flow<HouseholdWithMembersRelation?>

    @Query("SELECT * FROM households WHERE id = :householdId LIMIT 1")
    suspend fun getHouseholdById(householdId: String): HouseholdEntity?

    @Query("SELECT COUNT(*) FROM households")
    suspend fun countHouseholds(): Int

    @Query("SELECT COUNT(*) FROM household_members WHERE householdId = :householdId")
    suspend fun countMembersForHousehold(householdId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHouseholds(households: List<HouseholdEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHousehold(household: HouseholdEntity)

    @Update
    suspend fun updateHousehold(household: HouseholdEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMembers(members: List<HouseholdMemberEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMember(member: HouseholdMemberEntity)

    @Query("SELECT * FROM household_members")
    fun observeAllMembers(): Flow<List<HouseholdMemberEntity>>

    @Query("SELECT * FROM household_members WHERE id = :memberId LIMIT 1")
    fun observeMemberById(memberId: String): Flow<HouseholdMemberEntity?>

    @Query("DELETE FROM household_members WHERE id = :memberId")
    suspend fun deleteMemberById(memberId: String)

    @Query("DELETE FROM households")
    suspend fun clearAllHouseholds()
}

@Dao
interface VisitTaskDao {
    @Query("SELECT * FROM visit_tasks ORDER BY dueOrder ASC")
    fun observeAllVisits(): Flow<List<VisitTaskEntity>>

    @Query("SELECT * FROM visit_tasks WHERE householdId = :householdId ORDER BY dueOrder ASC")
    fun observeVisitsForHousehold(householdId: String): Flow<List<VisitTaskEntity>>

    @Query("SELECT * FROM visit_tasks WHERE id = :visitId LIMIT 1")
    suspend fun getVisitById(visitId: String): VisitTaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVisits(visits: List<VisitTaskEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVisit(visit: VisitTaskEntity)

    @Update
    suspend fun updateVisit(visit: VisitTaskEntity)

    @Query("DELETE FROM visit_tasks")
    suspend fun clearAllVisits()
}

@Dao
interface AppointmentDao {
    @Query("SELECT * FROM appointments ORDER BY isCompleted ASC, isDueToday DESC, id ASC")
    fun observeAppointments(): Flow<List<AppointmentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAppointments(appointments: List<AppointmentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAppointment(appointment: AppointmentEntity)

    @Query("SELECT * FROM appointments WHERE id = :appointmentId LIMIT 1")
    suspend fun getAppointmentById(appointmentId: String): AppointmentEntity?

    @Query("DELETE FROM appointments")
    suspend fun clearAllAppointments()
}

@Dao
interface ActivityLogDao {
    @Query("SELECT * FROM activity_logs ORDER BY createdAtEpochMillis DESC LIMIT 25")
    fun observeRecentActivity(): Flow<List<ActivityLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertActivityLogs(logs: List<ActivityLogEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertActivityLog(log: ActivityLogEntity)

    @Query("DELETE FROM activity_logs")
    suspend fun clearAllActivity()
}

@Dao
interface EmergencyReferralDao {
    @Query("SELECT * FROM emergency_referrals ORDER BY createdAtEpochMillis DESC")
    fun observeReferrals(): Flow<List<EmergencyReferralEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReferral(referral: EmergencyReferralEntity)

    @Query("DELETE FROM emergency_referrals")
    suspend fun clearAllReferrals()
}

@Dao
interface PendingSmsDao {
    @Query("SELECT * FROM pending_sms_queue ORDER BY createdAtEpochMillis DESC")
    fun observePendingSms(): Flow<List<PendingSmsEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSms(sms: PendingSmsEntity)

    @Query("UPDATE pending_sms_queue SET status = :status, updatedAtEpochMillis = :updatedAt WHERE id = :smsId")
    suspend fun updateSmsStatus(smsId: String, status: SmsDispatchStatus, updatedAt: Long)

    @Query("DELETE FROM pending_sms_queue WHERE id = :smsId")
    suspend fun deleteSmsById(smsId: String)

    @Query("DELETE FROM pending_sms_queue")
    suspend fun clearAllSms()
}

@Dao
interface ImportedProtocolDao {
    @Query("SELECT * FROM imported_protocols ORDER BY importedAtEpochMillis DESC")
    fun observeImportedProtocols(): Flow<List<ImportedProtocolEntity>>

    @Query("SELECT * FROM imported_protocols ORDER BY importedAtEpochMillis DESC")
    suspend fun getAllImportedProtocols(): List<ImportedProtocolEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProtocol(protocol: ImportedProtocolEntity)

    @Query("DELETE FROM imported_protocols WHERE id = :protocolId")
    suspend fun deleteProtocolById(protocolId: String)

    @Query("DELETE FROM imported_protocols")
    suspend fun clearImportedProtocols()
}

@Dao
interface ProtocolChunkDao {
    @Query("SELECT * FROM protocol_chunks ORDER BY protocolId ASC, chunkOrder ASC")
    fun observeAllChunks(): Flow<List<ProtocolChunkEntity>>

    @Query("SELECT * FROM protocol_chunks ORDER BY protocolId ASC, chunkOrder ASC")
    suspend fun getAllChunks(): List<ProtocolChunkEntity>

    @Query("SELECT * FROM protocol_chunks WHERE protocolId = :protocolId ORDER BY chunkOrder ASC")
    suspend fun getChunksForProtocol(protocolId: String): List<ProtocolChunkEntity>

    @Query("SELECT COUNT(*) FROM protocol_chunks")
    suspend fun countChunks(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChunks(chunks: List<ProtocolChunkEntity>)

    @Query("DELETE FROM protocol_chunks WHERE protocolId = :protocolId")
    suspend fun deleteChunksForProtocol(protocolId: String)

    @Query("DELETE FROM protocol_chunks")
    suspend fun clearAllChunks()

    @Transaction
    suspend fun replaceChunksForProtocol(protocolId: String, chunks: List<ProtocolChunkEntity>) {
        deleteChunksForProtocol(protocolId)
        if (chunks.isNotEmpty()) {
            insertChunks(chunks)
        }
    }
}
