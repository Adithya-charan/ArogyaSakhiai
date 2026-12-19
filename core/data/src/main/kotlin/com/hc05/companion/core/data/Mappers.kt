package com.hc05.companion.core.data

import com.hc05.companion.core.database.dao.HouseholdWithMembersRelation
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
import com.hc05.companion.core.model.AppointmentItem
import com.hc05.companion.core.model.EmergencyReferral
import com.hc05.companion.core.model.HealthWorker
import com.hc05.companion.core.model.Household
import com.hc05.companion.core.model.HouseholdMember
import com.hc05.companion.core.model.HouseholdWithMembers
import com.hc05.companion.core.model.ImportedProtocol
import com.hc05.companion.core.model.PendingSms
import com.hc05.companion.core.model.PersistedProtocolChunk
import com.hc05.companion.core.model.VisitTask

fun WorkerProfileEntity.toModel(): HealthWorker = HealthWorker(
    id = id,
    name = name,
    role = role,
    workerCode = workerCode,
    villageName = villageName,
    subCentre = subCentre,
    phcName = phcName,
    ward = ward,
    phoneNumber = phoneNumber
)

fun HouseholdEntity.toModel(): Household = Household(
    id = id,
    headName = headName,
    hamletOrWard = hamletOrWard,
    landmark = landmark,
    riskLevel = riskLevel,
    hasPregnantMember = hasPregnantMember,
    hasInfantMember = hasInfantMember,
    totalMembers = totalMembers,
    lastVisitedEpochMillis = lastVisitedEpochMillis,
    notes = notes,
    isSynthetic = isSynthetic
)

fun HouseholdMemberEntity.toModel(): HouseholdMember = HouseholdMember(
    id = id,
    householdId = householdId,
    fullName = fullName,
    ageYears = ageYears,
    ageMonths = ageMonths,
    gender = gender,
    relationshipToHead = relationshipToHead,
    clinicalTag = clinicalTag,
    nextDueLabel = nextDueLabel,
    notes = notes,
    bloodGroup = bloodGroup,
    chronicConditions = chronicConditions,
    allergies = allergies,
    maternalGestationalInfo = maternalGestationalInfo,
    immunisationHistory = immunisationHistory,
    lastVitalsSummary = lastVitalsSummary
)

fun HouseholdWithMembersRelation.toModel(): HouseholdWithMembers = HouseholdWithMembers(
    household = household.toModel(),
    members = members.map { it.toModel() }
)

fun VisitTaskEntity.toModel(): VisitTask = VisitTask(
    id = id,
    householdId = householdId,
    householdHeadName = householdHeadName,
    memberName = memberName,
    visitType = visitType,
    priority = priority,
    status = status,
    scheduledDateLabel = scheduledDateLabel,
    scheduledTimeLabel = scheduledTimeLabel,
    dueOrder = dueOrder,
    reasonSummary = reasonSummary,
    clinicalNotes = clinicalNotes,
    recordedBp = recordedBp,
    recordedTempC = recordedTempC,
    completedAtEpochMillis = completedAtEpochMillis,
    dueEpochDay = dueEpochDay
)

fun AppointmentEntity.toModel(): AppointmentItem = AppointmentItem(
    id = id,
    householdId = householdId,
    beneficiaryName = beneficiaryName,
    category = category,
    title = title,
    dueDateLabel = dueDateLabel,
    dueTimeLabel = dueTimeLabel,
    locationLabel = locationLabel,
    isDueToday = isDueToday,
    isCompleted = isCompleted,
    notes = notes
)

fun ActivityLogEntity.toModel(): ActivityLog = ActivityLog(
    id = id,
    householdId = householdId,
    title = title,
    subtitle = subtitle,
    timestampLabel = timestampLabel,
    activityType = activityType,
    createdAtEpochMillis = createdAtEpochMillis
)

fun EmergencyReferralEntity.toModel(): EmergencyReferral = EmergencyReferral(
    id = id,
    householdId = householdId,
    patientName = patientName,
    reason = reason,
    destinationFacility = destinationFacility,
    transportType = transportType,
    notes = notes,
    createdAtEpochMillis = createdAtEpochMillis
)

fun PendingSmsEntity.toModel(): PendingSms = PendingSms(
    id = id,
    referralId = referralId,
    householdId = householdId,
    recipientNumber = recipientNumber,
    recipientLabel = recipientLabel,
    messageBody = messageBody,
    status = status,
    createdAtEpochMillis = createdAtEpochMillis,
    updatedAtEpochMillis = updatedAtEpochMillis
)

fun ImportedProtocolEntity.toModel(): ImportedProtocol = ImportedProtocol(
    id = id,
    code = code,
    title = title,
    category = category,
    sourceFileName = sourceFileName,
    contentBody = contentBody,
    importedAtEpochMillis = importedAtEpochMillis
)

fun ProtocolChunkEntity.toModel(): PersistedProtocolChunk = PersistedProtocolChunk(
    chunkId = chunkId,
    protocolId = protocolId,
    protocolCode = protocolCode,
    documentTitle = documentTitle,
    sectionId = sectionId,
    sectionTitle = sectionTitle,
    pageReference = pageReference,
    excerpt = excerpt,
    sourceLabel = sourceLabel,
    chunkOrder = chunkOrder,
    normalizedTokens = if (normalizedTokensCsv.isBlank()) emptyList() else normalizedTokensCsv.split(','),
    int8Scale = int8Scale,
    int8Vector = int8Vector,
    isVerifiedOfficial = isVerifiedOfficial
)
