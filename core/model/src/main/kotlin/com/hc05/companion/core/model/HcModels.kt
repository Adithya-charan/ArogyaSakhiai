package com.hc05.companion.core.model

enum class WorkerRole {
    ASHA,
    ANM
}

data class HealthWorker(
    val id: String,
    val name: String,
    val role: WorkerRole,
    val workerCode: String,
    val villageName: String,
    val subCentre: String,
    val phcName: String,
    val ward: String,
    val phoneNumber: String
)

enum class RiskLevel {
    LOW,
    MODERATE,
    HIGH
}

enum class ClinicalTag {
    NONE,
    ANC,
    HIGH_RISK_ANC,
    NEWBORN,
    INFANT_IMMUNISATION,
    CHRONIC_CARE,
    ELDERLY
}

enum class MemberGender {
    FEMALE,
    MALE,
    OTHER
}

data class Household(
    val id: String,
    val headName: String,
    val hamletOrWard: String,
    val landmark: String,
    val riskLevel: RiskLevel,
    val hasPregnantMember: Boolean,
    val hasInfantMember: Boolean,
    val totalMembers: Int,
    val lastVisitedEpochMillis: Long,
    val notes: String,
    val isSynthetic: Boolean = true
)

data class HouseholdMember(
    val id: String,
    val householdId: String,
    val fullName: String,
    val ageYears: Int,
    val ageMonths: Int,
    val gender: MemberGender,
    val relationshipToHead: String,
    val clinicalTag: ClinicalTag,
    val nextDueLabel: String,
    val notes: String,
    val bloodGroup: String = "",
    val chronicConditions: String = "",
    val allergies: String = "",
    val maternalGestationalInfo: String = "",
    val immunisationHistory: String = "",
    val lastVitalsSummary: String = ""
)

data class HouseholdWithMembers(
    val household: Household,
    val members: List<HouseholdMember>
)

enum class VisitType {
    ANC_CHECKUP,
    HBNC_NEWBORN,
    IMMUNISATION,
    GENERAL_FOLLOWUP,
    NUTRITION_CHECK,
    POSTNATAL_CARE
}

enum class VisitPriority {
    URGENT,
    SCHEDULED,
    ROUTINE
}

enum class VisitStatus {
    PENDING,
    COMPLETED,
    REFERRED,
    RESCHEDULED
}

data class VisitTask(
    val id: String,
    val householdId: String,
    val householdHeadName: String,
    val memberName: String,
    val visitType: VisitType,
    val priority: VisitPriority,
    val status: VisitStatus,
    val scheduledDateLabel: String,
    val scheduledTimeLabel: String,
    val dueOrder: Int,
    val reasonSummary: String,
    val clinicalNotes: String,
    val recordedBp: String,
    val recordedTempC: String,
    val completedAtEpochMillis: Long?,
    val dueEpochDay: Long? = null
)

/** The phone's calendar day as a day number, for due dates. */
fun localEpochDay(millis: Long = System.currentTimeMillis()): Long =
    Math.floorDiv(millis + java.util.TimeZone.getDefault().getOffset(millis), 86_400_000L)

enum class AppointmentCategory {
    IMMUNISATION,
    ANC,
    CHRONIC_CARE
}

enum class AppointmentDueStatus {
    OVERDUE,
    DUE_TODAY,
    UPCOMING,
    COMPLETED
}

data class AppointmentItem(
    val id: String,
    val householdId: String,
    val beneficiaryName: String,
    val category: AppointmentCategory,
    val title: String,
    val dueDateLabel: String,
    val dueTimeLabel: String,
    val locationLabel: String,
    val isDueToday: Boolean,
    val isCompleted: Boolean = false,
    val notes: String = ""
) {
    fun dueStatus(): AppointmentDueStatus = when {
        isCompleted -> AppointmentDueStatus.COMPLETED
        dueDateLabel.contains("overdue", ignoreCase = true) ||
            dueDateLabel.contains("yesterday", ignoreCase = true) -> AppointmentDueStatus.OVERDUE
        isDueToday || dueDateLabel.contains("today", ignoreCase = true) -> AppointmentDueStatus.DUE_TODAY
        else -> AppointmentDueStatus.UPCOMING
    }
}

enum class ActivityType {
    VISIT_COMPLETED,
    REFERRAL_LOGGED,
    HOUSEHOLD_ADDED,
    VITALS_RECORDED
}

data class ActivityLog(
    val id: String,
    val householdId: String,
    val title: String,
    val subtitle: String,
    val timestampLabel: String,
    val activityType: ActivityType,
    val createdAtEpochMillis: Long
)

data class EmergencyReferral(
    val id: String,
    val householdId: String,
    val patientName: String,
    val reason: String,
    val destinationFacility: String,
    val transportType: String,
    val notes: String,
    val createdAtEpochMillis: Long
)

data class LocalStorageStatus(
    val isOfflineMode: Boolean = true,
    val databaseReady: Boolean = true,
    val pendingLocalRecords: Int = 0,
    val totalHouseholds: Int = 0,
    val totalVisits: Int = 0,
    val lastUpdatedLabel: String = "Local SQLite"
)

enum class AppLanguage(
    val code: String,
    val englishName: String,
    val nativeName: String
) {
    ENGLISH("en", "English", "English"),
    TELUGU("te", "Telugu", "తెలుగు"),
    HINDI("hi", "Hindi", "हिन्दी");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code == code } ?: ENGLISH
    }
}

enum class AssistantMessageRole {
    USER,
    SYSTEM_NOTICE
}

data class AssistantMessage(
    val id: String,
    val role: AssistantMessageRole,
    val text: String,
    val timestampLabel: String,
    val suggestedProtocolId: String? = null
)

data class ProtocolGuide(
    val id: String,
    val categoryKey: String,
    val titleResKey: String,
    val subtitleResKey: String,
    val urgencyLevel: RiskLevel
)

enum class ThemePreference(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): ThemePreference =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

enum class ConnectivityState {
    OFFLINE,
    LIMITED,
    ONLINE_LOCAL_FIRST
}

enum class SmsDispatchStatus {
    QUEUED,
    DISPATCHED_TO_APP,
    CONFIRMED_SENT
}

data class PendingSms(
    val id: String,
    val referralId: String,
    val householdId: String,
    val recipientNumber: String,
    val recipientLabel: String,
    val messageBody: String,
    val status: SmsDispatchStatus,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long
)

data class ImportedProtocol(
    val id: String,
    val code: String,
    val title: String,
    val category: ProtocolCategory,
    val sourceFileName: String,
    val contentBody: String,
    val importedAtEpochMillis: Long
)

data class PersistedProtocolChunk(
    val chunkId: String,
    val protocolId: String,
    val protocolCode: String,
    val documentTitle: String,
    val sectionId: String,
    val sectionTitle: String,
    val pageReference: String?,
    val excerpt: String,
    val sourceLabel: String,
    val chunkOrder: Int,
    val normalizedTokens: List<String>,
    val int8Scale: Float = 0f,
    val int8Vector: ByteArray? = null,
    val isVerifiedOfficial: Boolean = false
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PersistedProtocolChunk) return false
        return chunkId == other.chunkId &&
            protocolId == other.protocolId &&
            protocolCode == other.protocolCode &&
            documentTitle == other.documentTitle &&
            sectionId == other.sectionId &&
            sectionTitle == other.sectionTitle &&
            pageReference == other.pageReference &&
            excerpt == other.excerpt &&
            sourceLabel == other.sourceLabel &&
            chunkOrder == other.chunkOrder &&
            normalizedTokens == other.normalizedTokens &&
            int8Scale == other.int8Scale &&
            (int8Vector contentEquals other.int8Vector) &&
            isVerifiedOfficial == other.isVerifiedOfficial
    }

    override fun hashCode(): Int {
        var result = chunkId.hashCode()
        result = 31 * result + protocolId.hashCode()
        result = 31 * result + chunkOrder
        result = 31 * result + (int8Vector?.contentHashCode() ?: 0)
        return result
    }
}

enum class ProtocolCategory {
    ALL,
    MATERNAL,
    NEWBORN_CHILD,
    FEVER_TRIAGE
}

