package com.hc05.companion.core.data

import com.hc05.companion.core.ai.runtime.RawProtocolDocument
import com.hc05.companion.core.ai.runtime.SectionAwareProtocolChunker
import com.hc05.companion.core.database.HcDatabase
import com.hc05.companion.core.database.SyntheticDataSeeder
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
import com.hc05.companion.core.model.ActivityLog
import com.hc05.companion.core.model.ActivityType
import com.hc05.companion.core.model.AppointmentCategory
import com.hc05.companion.core.model.AppointmentItem
import com.hc05.companion.core.model.ClinicalTag
import com.hc05.companion.core.model.EmergencyReferral
import com.hc05.companion.core.model.HealthWorker
import com.hc05.companion.core.model.Household
import com.hc05.companion.core.model.HouseholdMember
import com.hc05.companion.core.model.HouseholdWithMembers
import com.hc05.companion.core.model.ImportedProtocol
import com.hc05.companion.core.model.MemberGender
import com.hc05.companion.core.model.PendingSms
import com.hc05.companion.core.model.PersistedProtocolChunk
import com.hc05.companion.core.model.ProtocolCategory
import com.hc05.companion.core.model.RiskLevel
import com.hc05.companion.core.model.SmsDispatchStatus
import com.hc05.companion.core.model.VisitPriority
import com.hc05.companion.core.model.VisitStatus
import com.hc05.companion.core.model.VisitTask
import com.hc05.companion.core.model.VisitType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

interface HcRepository {
    suspend fun ensureInitialized()
    suspend fun resetSyntheticData()

    fun observeWorkerProfile(): Flow<HealthWorker?>
    suspend fun updateWorkerProfile(worker: HealthWorker)

    fun observeHouseholds(): Flow<List<Household>>
    fun observeHouseholdWithMembers(householdId: String): Flow<HouseholdWithMembers?>
    fun observeMember(memberId: String): Flow<HouseholdMember?>
    fun observeMembers(): Flow<List<HouseholdMember>>
    fun observeVisits(): Flow<List<VisitTask>>
    fun observeVisitsForHousehold(householdId: String): Flow<List<VisitTask>>
    fun observeAppointments(): Flow<List<AppointmentItem>>
    fun observeRecentActivity(): Flow<List<ActivityLog>>
    fun observeEmergencyReferrals(): Flow<List<EmergencyReferral>>
    fun observePendingSms(): Flow<List<PendingSms>>
    fun observeImportedProtocols(): Flow<List<ImportedProtocol>>
    fun observeProtocolChunks(): Flow<List<PersistedProtocolChunk>>
    suspend fun reindexImportedProtocolsIfNeeded()

    suspend fun completeOrUpdateVisit(
        visitId: String,
        status: VisitStatus,
        bp: String,
        tempC: String,
        notes: String
    )

    /** Moves a missed visit to a new day and keeps why it was missed. */
    suspend fun rescheduleVisit(visitId: String, dueEpochDay: Long, dueLabel: String, reason: String)

    suspend fun createVisit(
        householdId: String,
        householdHeadName: String,
        memberName: String,
        visitType: VisitType,
        priority: VisitPriority,
        reasonSummary: String,
        dueEpochDay: Long? = null,
        dueLabel: String = "Today"
    )

    suspend fun addSyntheticHousehold(
        headName: String,
        hamletOrWard: String,
        landmark: String,
        riskLevel: RiskLevel,
        hasPregnantMember: Boolean,
        hasInfantMember: Boolean,
        notes: String
    ): String

    suspend fun updateHousehold(
        householdId: String,
        headName: String,
        hamletOrWard: String,
        landmark: String,
        riskLevel: RiskLevel,
        hasPregnantMember: Boolean,
        hasInfantMember: Boolean,
        notes: String
    )

    suspend fun upsertMember(member: HouseholdMember): String
    suspend fun deleteMember(memberId: String, householdId: String)

    suspend fun createCareAppointment(
        householdId: String,
        beneficiaryName: String,
        category: AppointmentCategory,
        title: String,
        dueDateLabel: String,
        dueTimeLabel: String,
        locationLabel: String,
        notes: String
    )

    suspend fun toggleAppointmentCompleted(appointmentId: String)

    suspend fun logEmergencyReferral(
        householdId: String,
        patientName: String,
        reason: String,
        destinationFacility: String,
        transportType: String,
        notes: String,
        recipientNumber: String = "",
        recipientLabel: String = ""
    )

    suspend fun updateSmsStatus(smsId: String, status: SmsDispatchStatus)
    suspend fun deleteSms(smsId: String)

    suspend fun importProtocolDocument(
        title: String,
        category: ProtocolCategory,
        sourceFileName: String,
        contentBody: String
    )

    suspend fun deleteImportedProtocol(protocolId: String)
}

class OfflineHcRepository(
    private val database: HcDatabase
) : HcRepository {

    private val seeder = SyntheticDataSeeder(database)

    override suspend fun ensureInitialized() = withContext(Dispatchers.IO) {
        seeder.ensureSeeded()
    }

    override suspend fun resetSyntheticData() = withContext(Dispatchers.IO) {
        seeder.resetSyntheticData()
    }

    override fun observeWorkerProfile(): Flow<HealthWorker?> =
        database.workerProfileDao().observeWorkerProfile().map { it?.toModel() }

    override suspend fun updateWorkerProfile(worker: HealthWorker) = withContext(Dispatchers.IO) {
        database.workerProfileDao().insertWorkerProfile(
            WorkerProfileEntity(
                id = worker.id,
                name = worker.name.trim(),
                role = worker.role,
                workerCode = worker.workerCode.trim(),
                villageName = worker.villageName.trim(),
                subCentre = worker.subCentre.trim(),
                phcName = worker.phcName.trim(),
                ward = worker.ward.trim(),
                phoneNumber = worker.phoneNumber.trim()
            )
        )
    }

    override fun observeHouseholds(): Flow<List<Household>> =
        database.householdDao().observeAllHouseholds().map { list -> list.map { it.toModel() } }

    override fun observeHouseholdWithMembers(householdId: String): Flow<HouseholdWithMembers?> =
        database.householdDao().observeHouseholdWithMembers(householdId).map { it?.toModel() }

    override fun observeMember(memberId: String): Flow<HouseholdMember?> =
        database.householdDao().observeMemberById(memberId).map { it?.toModel() }

    override fun observeMembers(): Flow<List<HouseholdMember>> =
        database.householdDao().observeAllMembers().map { list -> list.map { it.toModel() } }

    override fun observeVisits(): Flow<List<VisitTask>> =
        database.visitTaskDao().observeAllVisits().map { list -> list.map { it.toModel() } }

    override fun observeVisitsForHousehold(householdId: String): Flow<List<VisitTask>> =
        database.visitTaskDao().observeVisitsForHousehold(householdId).map { list -> list.map { it.toModel() } }

    override fun observeAppointments(): Flow<List<AppointmentItem>> =
        database.appointmentDao().observeAppointments().map { list -> list.map { it.toModel() } }

    override fun observeRecentActivity(): Flow<List<ActivityLog>> =
        database.activityLogDao().observeRecentActivity().map { list -> list.map { it.toModel() } }

    override fun observeEmergencyReferrals(): Flow<List<EmergencyReferral>> =
        database.emergencyReferralDao().observeReferrals().map { list -> list.map { it.toModel() } }

    override fun observePendingSms(): Flow<List<PendingSms>> =
        database.pendingSmsDao().observePendingSms().map { list -> list.map { it.toModel() } }

    override fun observeImportedProtocols(): Flow<List<ImportedProtocol>> =
        database.importedProtocolDao().observeImportedProtocols().map { list -> list.map { it.toModel() } }

    override fun observeProtocolChunks(): Flow<List<PersistedProtocolChunk>> =
        database.protocolChunkDao().observeAllChunks().map { list -> list.map { it.toModel() } }

    override suspend fun reindexImportedProtocolsIfNeeded() = withContext(Dispatchers.IO) {
        val protocols = database.importedProtocolDao().getAllImportedProtocols()
        for (protocol in protocols) {
            val existing = database.protocolChunkDao().getChunksForProtocol(protocol.id)
            if (existing.isEmpty() && protocol.contentBody.isNotBlank()) {
                val entities = buildChunkEntities(protocol, isVerifiedOfficial = false)
                database.protocolChunkDao().replaceChunksForProtocol(protocol.id, entities)
            }
        }
    }

    override suspend fun completeOrUpdateVisit(
        visitId: String,
        status: VisitStatus,
        bp: String,
        tempC: String,
        notes: String
    ) = withContext(Dispatchers.IO) {
        val existing = database.visitTaskDao().getVisitById(visitId) ?: return@withContext
        val now = System.currentTimeMillis()
        val updated = existing.copy(
            status = status,
            recordedBp = bp.trim(),
            recordedTempC = tempC.trim(),
            clinicalNotes = notes.trim(),
            completedAtEpochMillis = if (status == VisitStatus.COMPLETED || status == VisitStatus.REFERRED) now else null
        )
        database.visitTaskDao().updateVisit(updated)

        val vitalsSuffix = buildString {
            if (bp.isNotBlank()) append(" · BP ${bp.trim()}")
            if (tempC.isNotBlank()) append(" · ${tempC.trim()}°C")
        }
        val titleText = when (status) {
            VisitStatus.COMPLETED -> "Visit completed for ${existing.memberName}"
            VisitStatus.REFERRED -> "Referred ${existing.memberName} to PHC"
            VisitStatus.RESCHEDULED -> "Visit rescheduled for ${existing.memberName}"
            VisitStatus.PENDING -> "Visit reopened for ${existing.memberName}"
        }
        database.activityLogDao().insertActivityLog(
            ActivityLogEntity(
                id = "ACT-${UUID.randomUUID().toString().take(8)}",
                householdId = existing.householdId,
                title = titleText,
                subtitle = "${existing.householdId} · ${existing.householdHeadName}$vitalsSuffix",
                timestampLabel = formatTimeLabel(now),
                activityType = if (status == VisitStatus.REFERRED) ActivityType.REFERRAL_LOGGED else ActivityType.VISIT_COMPLETED,
                createdAtEpochMillis = now
            )
        )
    }

    override suspend fun rescheduleVisit(
        visitId: String,
        dueEpochDay: Long,
        dueLabel: String,
        reason: String
    ) = withContext(Dispatchers.IO) {
        val existing = database.visitTaskDao().getVisitById(visitId) ?: return@withContext
        val now = System.currentTimeMillis()
        database.visitTaskDao().updateVisit(
            existing.copy(
                status = VisitStatus.RESCHEDULED,
                scheduledDateLabel = dueLabel,
                dueEpochDay = dueEpochDay,
                clinicalNotes = listOf(existing.clinicalNotes, reason.trim()).filter { it.isNotBlank() }
                    .joinToString("\n"),
                completedAtEpochMillis = null
            )
        )
        database.activityLogDao().insertActivityLog(
            ActivityLogEntity(
                id = "ACT-${UUID.randomUUID().toString().take(8)}",
                householdId = existing.householdId,
                title = "Visit rescheduled for ${existing.memberName}",
                subtitle = "${existing.householdId} · $dueLabel",
                timestampLabel = formatTimeLabel(now),
                activityType = ActivityType.VISIT_COMPLETED,
                createdAtEpochMillis = now
            )
        )
    }

    override suspend fun createVisit(
        householdId: String,
        householdHeadName: String,
        memberName: String,
        visitType: VisitType,
        priority: VisitPriority,
        reasonSummary: String,
        dueEpochDay: Long?,
        dueLabel: String
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val timeLabel = SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(Date(now))
        val newVisit = VisitTaskEntity(
            id = "V-${UUID.randomUUID().toString().take(6).uppercase(Locale.ENGLISH)}",
            householdId = householdId,
            householdHeadName = householdHeadName,
            memberName = memberName.ifBlank { householdHeadName },
            visitType = visitType,
            priority = priority,
            status = VisitStatus.PENDING,
            scheduledDateLabel = dueLabel,
            scheduledTimeLabel = timeLabel,
            dueOrder = if (priority == VisitPriority.URGENT) 0 else 10,
            reasonSummary = reasonSummary.ifBlank { "Field follow-up visit" },
            clinicalNotes = "",
            recordedBp = "",
            recordedTempC = "",
            completedAtEpochMillis = null,
            dueEpochDay = dueEpochDay
        )
        database.visitTaskDao().insertVisit(newVisit)
    }

    override suspend fun addSyntheticHousehold(
        headName: String,
        hamletOrWard: String,
        landmark: String,
        riskLevel: RiskLevel,
        hasPregnantMember: Boolean,
        hasInfantMember: Boolean,
        notes: String
    ): String = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val count = database.householdDao().countHouseholds()
        val newId = "HH-${101 + count}"
        val entity = HouseholdEntity(
            id = newId,
            headName = headName.trim(),
            hamletOrWard = hamletOrWard.trim().ifBlank { "Ward 4" },
            landmark = landmark.trim().ifBlank { "Village Main Path" },
            riskLevel = riskLevel,
            hasPregnantMember = hasPregnantMember,
            hasInfantMember = hasInfantMember,
            totalMembers = 1 + (if (hasPregnantMember) 1 else 0) + (if (hasInfantMember) 1 else 0),
            lastVisitedEpochMillis = now,
            notes = "[Synthetic] ${notes.trim().ifBlank { "Newly registered local synthetic household" }}",
            isSynthetic = true
        )
        database.householdDao().insertHousehold(entity)

        val members = buildList {
            add(
                HouseholdMemberEntity(
                    id = "M-$newId-1",
                    householdId = newId,
                    fullName = headName.trim(),
                    ageYears = 30,
                    ageMonths = 0,
                    gender = MemberGender.MALE,
                    relationshipToHead = "Head",
                    clinicalTag = ClinicalTag.NONE,
                    nextDueLabel = "—",
                    notes = "Synthetic primary contact"
                )
            )
            if (hasPregnantMember) {
                add(
                    HouseholdMemberEntity(
                        id = "M-$newId-2",
                        householdId = newId,
                        fullName = "ANC Member ($newId)",
                        ageYears = 24,
                        ageMonths = 0,
                        gender = MemberGender.FEMALE,
                        relationshipToHead = "Spouse",
                        clinicalTag = if (riskLevel == RiskLevel.HIGH) ClinicalTag.HIGH_RISK_ANC else ClinicalTag.ANC,
                        nextDueLabel = "ANC Check Due",
                        notes = "Registered during field round"
                    )
                )
            }
            if (hasInfantMember) {
                add(
                    HouseholdMemberEntity(
                        id = "M-$newId-3",
                        householdId = newId,
                        fullName = "Infant ($newId)",
                        ageYears = 0,
                        ageMonths = 2,
                        gender = MemberGender.FEMALE,
                        relationshipToHead = "Child",
                        clinicalTag = ClinicalTag.INFANT_IMMUNISATION,
                        nextDueLabel = "Immunisation Check",
                        notes = "Registered during field round"
                    )
                )
            }
        }
        database.householdDao().insertMembers(members)

        database.activityLogDao().insertActivityLog(
            ActivityLogEntity(
                id = "ACT-${UUID.randomUUID().toString().take(8)}",
                householdId = newId,
                title = "Synthetic household registered",
                subtitle = "$newId · ${headName.trim()} (${hamletOrWard.trim().ifBlank { "Ward 4" }})",
                timestampLabel = formatTimeLabel(now),
                activityType = ActivityType.HOUSEHOLD_ADDED,
                createdAtEpochMillis = now
            )
        )
        newId
    }

    override suspend fun updateHousehold(
        householdId: String,
        headName: String,
        hamletOrWard: String,
        landmark: String,
        riskLevel: RiskLevel,
        hasPregnantMember: Boolean,
        hasInfantMember: Boolean,
        notes: String
    ) = withContext(Dispatchers.IO) {
        val existing = database.householdDao().getHouseholdById(householdId) ?: return@withContext
        val updated = existing.copy(
            headName = headName.trim(),
            hamletOrWard = hamletOrWard.trim().ifBlank { existing.hamletOrWard },
            landmark = landmark.trim(),
            riskLevel = riskLevel,
            hasPregnantMember = hasPregnantMember,
            hasInfantMember = hasInfantMember,
            notes = notes.trim()
        )
        database.householdDao().updateHousehold(updated)
    }

    override suspend fun upsertMember(member: HouseholdMember): String = withContext(Dispatchers.IO) {
        val finalId = member.id.ifBlank {
            "M-${member.householdId}-${UUID.randomUUID().toString().take(4).uppercase(Locale.ENGLISH)}"
        }
        val entity = HouseholdMemberEntity(
            id = finalId,
            householdId = member.householdId,
            fullName = member.fullName.trim(),
            ageYears = member.ageYears.coerceAtLeast(0),
            ageMonths = member.ageMonths.coerceIn(0, 11),
            gender = member.gender,
            relationshipToHead = member.relationshipToHead.trim().ifBlank { "Member" },
            clinicalTag = member.clinicalTag,
            nextDueLabel = member.nextDueLabel.trim().ifBlank { "—" },
            notes = member.notes.trim(),
            bloodGroup = member.bloodGroup.trim(),
            chronicConditions = member.chronicConditions.trim(),
            allergies = member.allergies.trim(),
            maternalGestationalInfo = member.maternalGestationalInfo.trim(),
            immunisationHistory = member.immunisationHistory.trim(),
            lastVitalsSummary = member.lastVitalsSummary.trim()
        )
        database.householdDao().upsertMember(entity)
        syncHouseholdMemberSummary(member.householdId)
        finalId
    }

    override suspend fun deleteMember(memberId: String, householdId: String) = withContext(Dispatchers.IO) {
        database.householdDao().deleteMemberById(memberId)
        syncHouseholdMemberSummary(householdId)
    }

    private suspend fun syncHouseholdMemberSummary(householdId: String) {
        val relation = database.householdDao().observeHouseholdWithMembers(householdId).firstOrNull() ?: return
        val members = relation.members
        val updated = relation.household.copy(
            totalMembers = members.size.coerceAtLeast(1),
            hasPregnantMember = members.any {
                it.clinicalTag == ClinicalTag.ANC || it.clinicalTag == ClinicalTag.HIGH_RISK_ANC
            },
            hasInfantMember = members.any {
                it.clinicalTag == ClinicalTag.NEWBORN ||
                    it.clinicalTag == ClinicalTag.INFANT_IMMUNISATION ||
                    it.ageYears < 5
            }
        )
        database.householdDao().updateHousehold(updated)
    }

    override suspend fun createCareAppointment(
        householdId: String,
        beneficiaryName: String,
        category: AppointmentCategory,
        title: String,
        dueDateLabel: String,
        dueTimeLabel: String,
        locationLabel: String,
        notes: String
    ) = withContext(Dispatchers.IO) {
        val entity = AppointmentEntity(
            id = "APT-${UUID.randomUUID().toString().take(6).uppercase(Locale.ENGLISH)}",
            householdId = householdId,
            beneficiaryName = beneficiaryName.trim(),
            category = category,
            title = title.trim(),
            dueDateLabel = dueDateLabel.trim().ifBlank { "Scheduled" },
            dueTimeLabel = dueTimeLabel.trim().ifBlank { "10:00 AM" },
            locationLabel = locationLabel.trim().ifBlank { "Sub-Centre Ward 4" },
            isDueToday = dueDateLabel.equals("Today", ignoreCase = true),
            isCompleted = false,
            notes = notes.trim()
        )
        database.appointmentDao().upsertAppointment(entity)
    }

    override suspend fun toggleAppointmentCompleted(appointmentId: String) = withContext(Dispatchers.IO) {
        val existing = database.appointmentDao().getAppointmentById(appointmentId) ?: return@withContext
        val nextCompleted = !existing.isCompleted
        database.appointmentDao().upsertAppointment(existing.copy(isCompleted = nextCompleted))
        if (nextCompleted) {
            val now = System.currentTimeMillis()
            database.activityLogDao().insertActivityLog(
                ActivityLogEntity(
                    id = "ACT-${UUID.randomUUID().toString().take(8)}",
                    householdId = existing.householdId,
                    title = "${existing.category.name}: ${existing.title} completed",
                    subtitle = "${existing.householdId} · ${existing.beneficiaryName}",
                    timestampLabel = formatTimeLabel(now),
                    activityType = ActivityType.VISIT_COMPLETED,
                    createdAtEpochMillis = now
                )
            )
        }
    }

    override suspend fun logEmergencyReferral(
        householdId: String,
        patientName: String,
        reason: String,
        destinationFacility: String,
        transportType: String,
        notes: String,
        recipientNumber: String,
        recipientLabel: String
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val referralId = "REF-${UUID.randomUUID().toString().take(6).uppercase(Locale.ENGLISH)}"
        val referral = EmergencyReferralEntity(
            id = referralId,
            householdId = householdId,
            patientName = patientName.trim(),
            reason = reason.trim(),
            destinationFacility = destinationFacility.trim(),
            transportType = transportType.trim(),
            notes = notes.trim(),
            createdAtEpochMillis = now
        )
        database.emergencyReferralDao().insertReferral(referral)

        val workerCode = database.workerProfileDao().observeWorkerProfile().firstOrNull()?.workerCode ?: "ASHA"
        val smsBody = buildString {
            append("HC05 REFERRAL [$referralId] ")
            // Household ID only: SMS is unencrypted, so names stay on the phone.
            append("Household: ${householdId.ifBlank { "not listed" }} | ")
            append("Alert: ${reason.trim()} | ")
            append("To: ${destinationFacility.trim()} | ")
            append("By: $workerCode")
        }
        database.pendingSmsDao().insertSms(
            PendingSmsEntity(
                id = "SMS-${UUID.randomUUID().toString().take(6).uppercase(Locale.ENGLISH)}",
                referralId = referralId,
                householdId = householdId,
                recipientNumber = recipientNumber.trim(),
                recipientLabel = recipientLabel.trim(),
                messageBody = smsBody,
                status = SmsDispatchStatus.QUEUED,
                createdAtEpochMillis = now,
                updatedAtEpochMillis = now
            )
        )

        database.activityLogDao().insertActivityLog(
            ActivityLogEntity(
                id = "ACT-${UUID.randomUUID().toString().take(8)}",
                householdId = householdId.ifBlank { "EMERGENCY" },
                title = "Emergency referral & SMS queued: ${patientName.trim()}",
                subtitle = "${reason.trim()} -> ${destinationFacility.trim()} ($transportType)",
                timestampLabel = formatTimeLabel(now),
                activityType = ActivityType.REFERRAL_LOGGED,
                createdAtEpochMillis = now
            )
        )
    }

    override suspend fun updateSmsStatus(smsId: String, status: SmsDispatchStatus) = withContext(Dispatchers.IO) {
        database.pendingSmsDao().updateSmsStatus(smsId, status, System.currentTimeMillis())
    }

    override suspend fun deleteSms(smsId: String) = withContext(Dispatchers.IO) {
        database.pendingSmsDao().deleteSmsById(smsId)
    }

    override suspend fun importProtocolDocument(
        title: String,
        category: ProtocolCategory,
        sourceFileName: String,
        contentBody: String
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val protocol = ImportedProtocolEntity(
            id = "IMP-${UUID.randomUUID().toString().take(8)}",
            code = "DOC-${(10..99).random()}",
            title = title.trim().ifBlank { sourceFileName },
            category = category,
            sourceFileName = sourceFileName.trim(),
            contentBody = contentBody.trim(),
            importedAtEpochMillis = now
        )
        database.importedProtocolDao().insertProtocol(protocol)
        val chunks = buildChunkEntities(protocol, isVerifiedOfficial = false)
        database.protocolChunkDao().replaceChunksForProtocol(protocol.id, chunks)
    }

    override suspend fun deleteImportedProtocol(protocolId: String) = withContext(Dispatchers.IO) {
        database.importedProtocolDao().deleteProtocolById(protocolId)
        database.protocolChunkDao().deleteChunksForProtocol(protocolId)
    }

    private fun buildChunkEntities(
        protocol: ImportedProtocolEntity,
        isVerifiedOfficial: Boolean
    ): List<ProtocolChunkEntity> {
        val indexed = SectionAwareProtocolChunker.chunkDocument(
            doc = RawProtocolDocument(
                protocolId = protocol.id,
                protocolCode = protocol.code,
                documentTitle = protocol.title,
                sourceLabel = protocol.sourceFileName,
                rawContent = protocol.contentBody
            ),
            isVerifiedOfficial = isVerifiedOfficial
        )
        return indexed.mapIndexed { order, chunk ->
            ProtocolChunkEntity(
                chunkId = "${protocol.id}-C$order",
                protocolId = protocol.id,
                protocolCode = chunk.citation.protocolCode,
                documentTitle = chunk.citation.documentTitle,
                sectionId = chunk.sectionId,
                sectionTitle = chunk.citation.sectionTitle,
                pageReference = chunk.citation.pageReference,
                excerpt = chunk.citation.excerpt,
                sourceLabel = chunk.citation.sourceLabel,
                chunkOrder = order,
                normalizedTokensCsv = chunk.tokens.joinToString(","),
                int8Scale = chunk.int8Scale,
                int8Vector = chunk.int8Vector,
                isVerifiedOfficial = isVerifiedOfficial
            )
        }
    }

    private fun formatTimeLabel(epochMillis: Long): String {
        val time = SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(Date(epochMillis))
        return "Today · $time"
    }
}
