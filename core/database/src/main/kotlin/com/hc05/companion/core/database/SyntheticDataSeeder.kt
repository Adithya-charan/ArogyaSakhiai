package com.hc05.companion.core.database

import androidx.room.withTransaction
import com.hc05.companion.core.database.entity.ActivityLogEntity
import com.hc05.companion.core.database.entity.AppointmentEntity
import com.hc05.companion.core.database.entity.HouseholdEntity
import com.hc05.companion.core.database.entity.HouseholdMemberEntity
import com.hc05.companion.core.database.entity.VisitTaskEntity
import com.hc05.companion.core.database.entity.WorkerProfileEntity
import com.hc05.companion.core.model.ActivityType
import com.hc05.companion.core.model.AppointmentCategory
import com.hc05.companion.core.model.ClinicalTag
import com.hc05.companion.core.model.MemberGender
import com.hc05.companion.core.model.RiskLevel
import com.hc05.companion.core.model.VisitPriority
import com.hc05.companion.core.model.VisitStatus
import com.hc05.companion.core.model.VisitType
import com.hc05.companion.core.model.WorkerRole

/**
 * Seeds clearly labelled synthetic household, visit, and immunisation data
 * into local Room SQLite storage for offline field development and training.
 */
class SyntheticDataSeeder(
    private val database: HcDatabase
) {
    suspend fun ensureSeeded() {
        if (database.householdDao().countHouseholds() == 0) {
            seedAll(clearExisting = false)
        }
    }

    suspend fun resetSyntheticData() {
        seedAll(clearExisting = true)
    }

    private suspend fun seedAll(clearExisting: Boolean) {
        val now = System.currentTimeMillis()
        val hour = 3_600_000L
        val day = 86_400_000L

        database.withTransaction {
            if (clearExisting) {
                database.pendingSmsDao().clearAllSms()
                database.importedProtocolDao().clearImportedProtocols()
                database.emergencyReferralDao().clearAllReferrals()
                database.activityLogDao().clearAllActivity()
                database.appointmentDao().clearAllAppointments()
                database.visitTaskDao().clearAllVisits()
                database.householdDao().clearAllHouseholds()
            }

            database.workerProfileDao().insertWorkerProfile(
                WorkerProfileEntity(
                    id = "ASHA-TG-042",
                    name = "Sunita Devi",
                    role = WorkerRole.ASHA,
                    workerCode = "ASHA-TG-042",
                    villageName = "Rampur Sector B",
                    subCentre = "Sub-Centre Ward 4",
                    phcName = "Rampur PHC",
                    ward = "Ward 4",
                    phoneNumber = "+91 98480 00142"
                )
            )

            val households = listOf(
                HouseholdEntity(
                    id = "HH-101",
                    headName = "Ramesh Yadav",
                    hamletOrWard = "Ward 4 · East Lane",
                    landmark = "Near Anganwadi Centre 2",
                    riskLevel = RiskLevel.HIGH,
                    hasPregnantMember = true,
                    hasInfantMember = false,
                    totalMembers = 4,
                    lastVisitedEpochMillis = now - 2 * day,
                    notes = "[Synthetic] High-risk 3rd trimester ANC follow-up (Hb 8.4 g/dL, mild pedal oedema).",
                    isSynthetic = true
                ),
                HouseholdEntity(
                    id = "HH-102",
                    headName = "Suresh Reddy",
                    hamletOrWard = "Ward 4 · Tank Bund",
                    landmark = "Opposite Primary School",
                    riskLevel = RiskLevel.HIGH,
                    hasPregnantMember = false,
                    hasInfantMember = true,
                    totalMembers = 5,
                    lastVisitedEpochMillis = now - day,
                    notes = "[Synthetic] HBNC Day 3 newborn visit (low birth weight 2.3 kg, thermal care check).",
                    isSynthetic = true
                ),
                HouseholdEntity(
                    id = "HH-103",
                    headName = "Lakshmi Narayana",
                    hamletOrWard = "Ward 4 · Main Road",
                    landmark = "Beside Panchayat Office",
                    riskLevel = RiskLevel.MODERATE,
                    hasPregnantMember = false,
                    hasInfantMember = true,
                    totalMembers = 4,
                    lastVisitedEpochMillis = now - 4 * day,
                    notes = "[Synthetic] Infant due for Pentavalent-2 & OPV-2 at Sub-Centre session.",
                    isSynthetic = true
                ),
                HouseholdEntity(
                    id = "HH-104",
                    headName = "Venkatesh Goud",
                    hamletOrWard = "Ward 4 · Potter Colony",
                    landmark = "Near Handpump 3",
                    riskLevel = RiskLevel.MODERATE,
                    hasPregnantMember = true,
                    hasInfantMember = false,
                    totalMembers = 3,
                    lastVisitedEpochMillis = now - 5 * day,
                    notes = "[Synthetic] 2nd trimester ANC check & IFA tablet adherence verification.",
                    isSynthetic = true
                ),
                HouseholdEntity(
                    id = "HH-105",
                    headName = "Imran Ali",
                    hamletOrWard = "Ward 4 · North Hamlet",
                    landmark = "Behind Cooperative Dairy",
                    riskLevel = RiskLevel.LOW,
                    hasPregnantMember = false,
                    hasInfantMember = true,
                    totalMembers = 6,
                    lastVisitedEpochMillis = now - 3 * day,
                    notes = "[Synthetic] 9-month infant scheduled for MR-1 & Vitamin A dose.",
                    isSynthetic = true
                ),
                HouseholdEntity(
                    id = "HH-106",
                    headName = "Maheshwari Bai",
                    hamletOrWard = "Ward 4 · West Lane",
                    landmark = "Near Borewell 1",
                    riskLevel = RiskLevel.LOW,
                    hasPregnantMember = false,
                    hasInfantMember = false,
                    totalMembers = 3,
                    lastVisitedEpochMillis = now - 7 * day,
                    notes = "[Synthetic] Elderly hypertension follow-up & medication check.",
                    isSynthetic = true
                ),
                HouseholdEntity(
                    id = "HH-107",
                    headName = "Prakash Rao",
                    hamletOrWard = "Ward 4 · Canal View",
                    landmark = "Near Temple Courtyard",
                    riskLevel = RiskLevel.LOW,
                    hasPregnantMember = false,
                    hasInfantMember = false,
                    totalMembers = 4,
                    lastVisitedEpochMillis = now - 6 * day,
                    notes = "[Synthetic] Post-diarrhoea ORS & Zinc follow-up for 3-year-old.",
                    isSynthetic = true
                ),
                HouseholdEntity(
                    id = "HH-108",
                    headName = "Narasimha Chary",
                    hamletOrWard = "Ward 4 · South End",
                    landmark = "Near Grain Mill",
                    riskLevel = RiskLevel.MODERATE,
                    hasPregnantMember = true,
                    hasInfantMember = false,
                    totalMembers = 4,
                    lastVisitedEpochMillis = now - 1 * day,
                    notes = "[Synthetic] Postnatal Day 14 check and breastfeeding counselling.",
                    isSynthetic = true
                )
            ) + generateAdditionalHouseholds(startIndex = 109, endIndex = 600, now = now, day = day)
            database.householdDao().insertHouseholds(households)

            val members = listOf(
                HouseholdMemberEntity("M-101-1", "HH-101", "Ramesh Yadav", 31, 0, MemberGender.MALE, "Head", ClinicalTag.NONE, "—", "Daily wage farmer"),
                HouseholdMemberEntity(
                    id = "M-101-2",
                    householdId = "HH-101",
                    fullName = "Kavitha Yadav",
                    ageYears = 26,
                    ageMonths = 0,
                    gender = MemberGender.FEMALE,
                    relationshipToHead = "Spouse",
                    clinicalTag = ClinicalTag.HIGH_RISK_ANC,
                    nextDueLabel = "ANC Visit Today",
                    notes = "32 weeks GA · Hb 8.4 g/dL · BP check due",
                    bloodGroup = "B+",
                    chronicConditions = "Moderate-Severe Anaemia (Hb 8.4 g/dL)",
                    allergies = "No known drug allergies",
                    maternalGestationalInfo = "G2P1L1 · 32 weeks · EDD 26 Jan · TT-1 & TT-2 given",
                    immunisationHistory = "TT-1, TT-2 completed",
                    lastVitalsSummary = "BP 134/86 mmHg · Temp 36.8°C · Weight 54 kg"
                ),
                HouseholdMemberEntity("M-101-3", "HH-101", "Aarav Yadav", 4, 0, MemberGender.MALE, "Son", ClinicalTag.NONE, "Growth check next month", "Weight 15.2 kg"),

                HouseholdMemberEntity("M-102-1", "HH-102", "Suresh Reddy", 29, 0, MemberGender.MALE, "Head", ClinicalTag.NONE, "—", "—"),
                HouseholdMemberEntity("M-102-2", "HH-102", "Anitha Reddy", 24, 0, MemberGender.FEMALE, "Spouse", ClinicalTag.NONE, "Postnatal Day 3", "Institutional delivery at Rampur PHC"),
                HouseholdMemberEntity(
                    id = "M-102-3",
                    householdId = "HH-102",
                    fullName = "Baby of Anitha",
                    ageYears = 0,
                    ageMonths = 0,
                    gender = MemberGender.FEMALE,
                    relationshipToHead = "Daughter",
                    clinicalTag = ClinicalTag.NEWBORN,
                    nextDueLabel = "HBNC Day 3 Today",
                    notes = "Birth weight 2.3 kg · KMC advised",
                    bloodGroup = "O+",
                    chronicConditions = "Low Birth Weight (2.3 kg)",
                    allergies = "None recorded",
                    maternalGestationalInfo = "Born at 37 wks, Rampur PHC",
                    immunisationHistory = "BCG, OPV-0, Hep-B birth dose given",
                    lastVitalsSummary = "Temp 36.6°C · Resp 44/min · Weight 2.3 kg"
                ),

                HouseholdMemberEntity("M-103-1", "HH-103", "Lakshmi Narayana", 33, 0, MemberGender.MALE, "Head", ClinicalTag.NONE, "—", "—"),
                HouseholdMemberEntity("M-103-2", "HH-103", "Padma Kumari", 27, 0, MemberGender.FEMALE, "Spouse", ClinicalTag.NONE, "—", "—"),
                HouseholdMemberEntity("M-103-3", "HH-103", "Diya Kumari", 0, 2, MemberGender.FEMALE, "Daughter", ClinicalTag.INFANT_IMMUNISATION, "10-week Penta-2", "Due Thursday 10:00 AM"),

                HouseholdMemberEntity("M-104-1", "HH-104", "Venkatesh Goud", 28, 0, MemberGender.MALE, "Head", ClinicalTag.NONE, "—", "—"),
                HouseholdMemberEntity("M-104-2", "HH-104", "Swathi Goud", 23, 0, MemberGender.FEMALE, "Spouse", ClinicalTag.ANC, "ANC-2 Friday", "18 weeks GA · IFA 180 tablets issued"),

                HouseholdMemberEntity("M-105-1", "HH-105", "Imran Ali", 35, 0, MemberGender.MALE, "Head", ClinicalTag.NONE, "—", "—"),
                HouseholdMemberEntity("M-105-2", "HH-105", "Meena Begum", 29, 0, MemberGender.FEMALE, "Spouse", ClinicalTag.NONE, "—", "—"),
                HouseholdMemberEntity("M-105-3", "HH-105", "Zoya Begum", 0, 9, MemberGender.FEMALE, "Daughter", ClinicalTag.INFANT_IMMUNISATION, "MR-1 & Vit A", "Due Saturday VHND session"),

                HouseholdMemberEntity(
                    id = "M-106-1",
                    householdId = "HH-106",
                    fullName = "Maheshwari Bai",
                    ageYears = 64,
                    ageMonths = 0,
                    gender = MemberGender.FEMALE,
                    relationshipToHead = "Head",
                    clinicalTag = ClinicalTag.ELDERLY,
                    nextDueLabel = "BP Checkup",
                    notes = "On Amlodipine 5mg OD",
                    bloodGroup = "A+",
                    chronicConditions = "Primary Hypertension (Stage 1)",
                    allergies = "Sulfa drugs",
                    maternalGestationalInfo = "N/A",
                    immunisationHistory = "Adult Td booster",
                    lastVitalsSummary = "BP 128/80 mmHg · Temp 36.7°C"
                ),
                HouseholdMemberEntity(
                    id = "M-106-2",
                    householdId = "HH-106",
                    fullName = "Shankar Rao",
                    ageYears = 68,
                    ageMonths = 0,
                    gender = MemberGender.MALE,
                    relationshipToHead = "Spouse",
                    clinicalTag = ClinicalTag.CHRONIC_CARE,
                    nextDueLabel = "Monthly screen",
                    notes = "Controlled blood sugar",
                    bloodGroup = "O+",
                    chronicConditions = "Type 2 Diabetes Mellitus (Metformin 500mg)",
                    allergies = "None",
                    maternalGestationalInfo = "N/A",
                    immunisationHistory = "N/A",
                    lastVitalsSummary = "FBS 118 mg/dL · BP 124/78 mmHg"
                ),

                HouseholdMemberEntity("M-107-1", "HH-107", "Prakash Rao", 32, 0, MemberGender.MALE, "Head", ClinicalTag.NONE, "—", "—"),
                HouseholdMemberEntity("M-107-2", "HH-107", "Rohan Rao", 3, 0, MemberGender.MALE, "Son", ClinicalTag.NONE, "Zinc Day 7 check", "Recovering well after ORS"),

                HouseholdMemberEntity("M-108-1", "HH-108", "Narasimha Chary", 30, 0, MemberGender.MALE, "Head", ClinicalTag.NONE, "—", "—"),
                HouseholdMemberEntity("M-108-2", "HH-108", "Divya Chary", 25, 0, MemberGender.FEMALE, "Spouse", ClinicalTag.ANC, "Postnatal Day 14", "Exclusive breastfeeding check")
            ) + generateAdditionalMembers(startIndex = 109, endIndex = 600)
            database.householdDao().insertMembers(members)

            val visits = listOf(
                VisitTaskEntity(
                    id = "V-201",
                    householdId = "HH-101",
                    householdHeadName = "Ramesh Yadav",
                    memberName = "Kavitha Yadav",
                    visitType = VisitType.ANC_CHECKUP,
                    priority = VisitPriority.URGENT,
                    status = VisitStatus.PENDING,
                    scheduledDateLabel = "Today",
                    scheduledTimeLabel = "09:30 AM",
                    dueOrder = 1,
                    reasonSummary = "High-risk ANC BP & pedal oedema recheck (32 wks)",
                    clinicalNotes = "",
                    recordedBp = "",
                    recordedTempC = "",
                    completedAtEpochMillis = null
                ),
                VisitTaskEntity(
                    id = "V-202",
                    householdId = "HH-102",
                    householdHeadName = "Suresh Reddy",
                    memberName = "Baby of Anitha",
                    visitType = VisitType.HBNC_NEWBORN,
                    priority = VisitPriority.URGENT,
                    status = VisitStatus.PENDING,
                    scheduledDateLabel = "Today",
                    scheduledTimeLabel = "10:15 AM",
                    dueOrder = 2,
                    reasonSummary = "HBNC Day 3 weight, temperature & feeding check (2.3 kg)",
                    clinicalNotes = "",
                    recordedBp = "",
                    recordedTempC = "",
                    completedAtEpochMillis = null
                ),
                VisitTaskEntity(
                    id = "V-203",
                    householdId = "HH-104",
                    householdHeadName = "Venkatesh Goud",
                    memberName = "Swathi Goud",
                    visitType = VisitType.ANC_CHECKUP,
                    priority = VisitPriority.SCHEDULED,
                    status = VisitStatus.PENDING,
                    scheduledDateLabel = "Today",
                    scheduledTimeLabel = "11:30 AM",
                    dueOrder = 3,
                    reasonSummary = "IFA compliance & second-trimester counselling",
                    clinicalNotes = "",
                    recordedBp = "",
                    recordedTempC = "",
                    completedAtEpochMillis = null
                ),
                VisitTaskEntity(
                    id = "V-204",
                    householdId = "HH-103",
                    householdHeadName = "Lakshmi Narayana",
                    memberName = "Diya Kumari",
                    visitType = VisitType.IMMUNISATION,
                    priority = VisitPriority.SCHEDULED,
                    status = VisitStatus.PENDING,
                    scheduledDateLabel = "Today",
                    scheduledTimeLabel = "02:30 PM",
                    dueOrder = 4,
                    reasonSummary = "Remind family for Thursday Pentavalent-2 session",
                    clinicalNotes = "",
                    recordedBp = "",
                    recordedTempC = "",
                    completedAtEpochMillis = null
                ),
                VisitTaskEntity(
                    id = "V-205",
                    householdId = "HH-107",
                    householdHeadName = "Prakash Rao",
                    memberName = "Rohan Rao",
                    visitType = VisitType.GENERAL_FOLLOWUP,
                    priority = VisitPriority.ROUTINE,
                    status = VisitStatus.PENDING,
                    scheduledDateLabel = "Today",
                    scheduledTimeLabel = "04:00 PM",
                    dueOrder = 5,
                    reasonSummary = "Diarrhoea recovery & Zinc Day 7 adherence check",
                    clinicalNotes = "",
                    recordedBp = "",
                    recordedTempC = "",
                    completedAtEpochMillis = null
                ),
                VisitTaskEntity(
                    id = "V-206",
                    householdId = "HH-108",
                    householdHeadName = "Narasimha Chary",
                    memberName = "Divya Chary",
                    visitType = VisitType.POSTNATAL_CARE,
                    priority = VisitPriority.SCHEDULED,
                    status = VisitStatus.COMPLETED,
                    scheduledDateLabel = "Today",
                    scheduledTimeLabel = "08:45 AM",
                    dueOrder = 6,
                    reasonSummary = "Postnatal Day 14 check & breastfeeding support",
                    clinicalNotes = "Mother afebrile, lochia normal, exclusive breastfeeding established.",
                    recordedBp = "114/76",
                    recordedTempC = "36.8",
                    completedAtEpochMillis = now - 3 * hour
                ),
                VisitTaskEntity(
                    id = "V-207",
                    householdId = "HH-106",
                    householdHeadName = "Maheshwari Bai",
                    memberName = "Maheshwari Bai",
                    visitType = VisitType.GENERAL_FOLLOWUP,
                    priority = VisitPriority.ROUTINE,
                    status = VisitStatus.COMPLETED,
                    scheduledDateLabel = "Today",
                    scheduledTimeLabel = "08:00 AM",
                    dueOrder = 7,
                    reasonSummary = "Elderly hypertension BP screening",
                    clinicalNotes = "BP within target, taking prescribed medication daily.",
                    recordedBp = "128/80",
                    recordedTempC = "36.7",
                    completedAtEpochMillis = now - 4 * hour
                ),
                VisitTaskEntity(
                    id = "V-208",
                    householdId = "HH-105",
                    householdHeadName = "Imran Ali",
                    memberName = "Zoya Begum",
                    visitType = VisitType.NUTRITION_CHECK,
                    priority = VisitPriority.ROUTINE,
                    status = VisitStatus.COMPLETED,
                    scheduledDateLabel = "Today",
                    scheduledTimeLabel = "07:30 AM",
                    dueOrder = 8,
                    reasonSummary = "9-month MUAC & complementary feeding check",
                    clinicalNotes = "MUAC 13.4 cm (normal green zone). Mother counselled on diverse meals.",
                    recordedBp = "",
                    recordedTempC = "36.8",
                    completedAtEpochMillis = now - 5 * hour
                ),
                VisitTaskEntity(
                    id = "V-209",
                    householdId = "HH-102",
                    householdHeadName = "Suresh Reddy",
                    memberName = "Anitha Reddy",
                    visitType = VisitType.POSTNATAL_CARE,
                    priority = VisitPriority.SCHEDULED,
                    status = VisitStatus.COMPLETED,
                    scheduledDateLabel = "Today",
                    scheduledTimeLabel = "07:00 AM",
                    dueOrder = 9,
                    reasonSummary = "Postpartum IFA & danger sign counselling",
                    clinicalNotes = "No fever or excessive bleeding. IFA stock verified.",
                    recordedBp = "112/74",
                    recordedTempC = "36.9",
                    completedAtEpochMillis = now - 6 * hour
                )
            )
            database.visitTaskDao().insertVisits(visits + generateRegisterVisits(households))

            val appointments = listOf(
                AppointmentEntity(
                    id = "APT-1",
                    householdId = "HH-101",
                    beneficiaryName = "Kavitha Yadav",
                    category = AppointmentCategory.ANC,
                    title = "ANC-3 Doctor Review & Hb Lab",
                    dueDateLabel = "Tomorrow",
                    dueTimeLabel = "09:30 AM",
                    locationLabel = "Rampur PHC",
                    isDueToday = true
                ),
                AppointmentEntity(
                    id = "APT-2",
                    householdId = "HH-103",
                    beneficiaryName = "Diya Kumari (10 wks)",
                    category = AppointmentCategory.IMMUNISATION,
                    title = "Pentavalent-2 · OPV-2 · Rota-2",
                    dueDateLabel = "Thu, 03 Dec",
                    dueTimeLabel = "10:00 AM",
                    locationLabel = "Sub-Centre Ward 4",
                    isDueToday = false
                ),
                AppointmentEntity(
                    id = "APT-3",
                    householdId = "HH-105",
                    beneficiaryName = "Zoya Begum (9 mos)",
                    category = AppointmentCategory.IMMUNISATION,
                    title = "MR-1 · PCV Booster · Vitamin A",
                    dueDateLabel = "Sat, 05 Dec",
                    dueTimeLabel = "10:30 AM",
                    locationLabel = "Anganwadi VHND",
                    isDueToday = false
                ),
                AppointmentEntity(
                    id = "APT-4",
                    householdId = "HH-104",
                    beneficiaryName = "Swathi Goud",
                    category = AppointmentCategory.ANC,
                    title = "ANC-2 Ultrasound & TT-2",
                    dueDateLabel = "Mon, 07 Dec",
                    dueTimeLabel = "11:00 AM",
                    locationLabel = "Rampur PHC",
                    isDueToday = false
                ),
                AppointmentEntity(
                    id = "APT-5",
                    householdId = "HH-106",
                    beneficiaryName = "Shankar Rao",
                    category = AppointmentCategory.CHRONIC_CARE,
                    title = "NCD Monthly Blood Glucose & BP Check",
                    dueDateLabel = "Wed, 09 Dec",
                    dueTimeLabel = "09:00 AM",
                    locationLabel = "Sub-Centre Ward 4",
                    isDueToday = false
                )
            )
            database.appointmentDao().insertAppointments(appointments)

            val logs = listOf(
                ActivityLogEntity(
                    id = "ACT-1",
                    householdId = "HH-108",
                    title = "Postnatal Day 14 check completed",
                    subtitle = "HH-108 · Divya Chary (BP 114/76)",
                    timestampLabel = "Today · 08:45 AM",
                    activityType = ActivityType.VISIT_COMPLETED,
                    createdAtEpochMillis = now - 3 * hour
                ),
                ActivityLogEntity(
                    id = "ACT-2",
                    householdId = "HH-106",
                    title = "Hypertension screening logged",
                    subtitle = "HH-106 · Maheshwari Bai (BP 128/80)",
                    timestampLabel = "Today · 08:00 AM",
                    activityType = ActivityType.VITALS_RECORDED,
                    createdAtEpochMillis = now - 4 * hour
                ),
                ActivityLogEntity(
                    id = "ACT-3",
                    householdId = "HH-105",
                    title = "MUAC nutrition check recorded",
                    subtitle = "HH-105 · Zoya Begum (13.4 cm normal)",
                    timestampLabel = "Today · 07:30 AM",
                    activityType = ActivityType.VISIT_COMPLETED,
                    createdAtEpochMillis = now - 5 * hour
                ),
                ActivityLogEntity(
                    id = "ACT-4",
                    householdId = "HH-102",
                    title = "Postpartum check completed",
                    subtitle = "HH-102 · Anitha Reddy (Ward 4)",
                    timestampLabel = "Today · 07:00 AM",
                    activityType = ActivityType.VISIT_COMPLETED,
                    createdAtEpochMillis = now - 6 * hour
                )
            )
            database.activityLogDao().insertActivityLogs(logs)
        }
    }

    /**
     * Today's work drawn from the generated register: overdue ANC and vaccine visits and some blood
     * pressure and sugar checks, matching the members built by [generateAdditionalMembers].
     */
    private fun generateRegisterVisits(households: List<HouseholdEntity>): List<VisitTaskEntity> {
        val heads = households.associate { it.id to it.headName }
        var order = 20
        return (109..190).mapNotNull { idx ->
            val householdId = "HH-$idx"
            val (member, type, reason) = when {
                idx % 10 == 0 -> Triple("ANC Mother ($householdId)", VisitType.ANC_CHECKUP, "ANC check and IFA follow-up")
                idx % 8 == 0 -> Triple("Infant ($householdId)", VisitType.IMMUNISATION, "Vaccine dose due")
                idx % 6 == 0 && idx <= 156 ->
                    Triple("Head ($householdId)", VisitType.GENERAL_FOLLOWUP, "Blood pressure and sugar check")
                else -> return@mapNotNull null
            }
            val overdue = idx % 10 == 0 || idx % 8 == 0
            VisitTaskEntity(
                id = "V-R$idx",
                householdId = householdId,
                householdHeadName = heads[householdId].orEmpty(),
                memberName = member,
                visitType = type,
                priority = VisitPriority.SCHEDULED,
                status = VisitStatus.PENDING,
                scheduledDateLabel = if (overdue) "Overdue" else "Today",
                scheduledTimeLabel = "",
                dueOrder = order++,
                reasonSummary = "[Synthetic] $reason",
                clinicalNotes = "",
                recordedBp = "",
                recordedTempC = "",
                completedAtEpochMillis = null
            )
        }
    }

    private fun generateAdditionalHouseholds(
        startIndex: Int,
        endIndex: Int,
        now: Long,
        day: Long
    ): List<HouseholdEntity> {
        val firstNames = listOf(
            "Raju", "Srinivas", "Kiran", "Mohan", "Naveen", "Satish", "Prasad", "harish",
            "Gopal", "Shiva", "Ravi", "deepak", "Karthik", "Vijay", "Manoj", "Ashok"
        )
        val lastNames = listOf(
            "Reddy", "Goud", "Yadav", "Rao", "Sharma", "Verma", "Naidu", "Chary",
            "Patel", "Kumar", "Das", "Begum", "Babu", "Murthy"
        )
        val landmarks = listOf(
            "Near Anganwadi Centre", "Opposite Primary School", "Beside Panchayat Office",
            "Near Handpump", "Behind Dairy", "Near Borewell", "Near Temple", "Near Grain Mill"
        )
        return (startIndex..endIndex).map { idx ->
            val offset = idx - startIndex
            val head = "${firstNames[offset % firstNames.size].replaceFirstChar { it.uppercase() }} ${lastNames[(offset / 3) % lastNames.size]}"
            val ward = "Ward ${(offset % 8) + 1} · Sector ${((offset / 8) % 4) + 1}"
            val risk = when {
                idx % 7 == 0 -> RiskLevel.HIGH
                idx % 3 == 0 -> RiskLevel.MODERATE
                else -> RiskLevel.LOW
            }
            val hasPregnant = idx % 5 == 0
            val hasInfant = idx % 4 == 0
            val membersCount = 2 + (if (hasPregnant) 1 else 0) + (if (hasInfant) 1 else 0)
            HouseholdEntity(
                id = "HH-$idx",
                headName = head,
                hamletOrWard = ward,
                landmark = "${landmarks[offset % landmarks.size]} ${(offset % 5) + 1}",
                riskLevel = risk,
                hasPregnantMember = hasPregnant,
                hasInfantMember = hasInfant,
                totalMembers = membersCount,
                lastVisitedEpochMillis = now - ((offset % 14) + 1) * day,
                notes = "[Synthetic] Registered rural household #$idx for offline field tracking.",
                isSynthetic = true
            )
        }
    }

    private fun generateAdditionalMembers(
        startIndex: Int,
        endIndex: Int
    ): List<HouseholdMemberEntity> {
        val list = ArrayList<HouseholdMemberEntity>((endIndex - startIndex + 1) * 3)
        for (idx in startIndex..endIndex) {
            val hhId = "HH-$idx"
            list += HouseholdMemberEntity(
                id = "M-$idx-1",
                householdId = hhId,
                fullName = "Head ($hhId)",
                ageYears = 30 + (idx % 25),
                ageMonths = 0,
                gender = MemberGender.MALE,
                relationshipToHead = "Head",
                clinicalTag = if (idx % 6 == 0) ClinicalTag.CHRONIC_CARE else ClinicalTag.NONE,
                nextDueLabel = if (idx % 6 == 0) "BP & Sugar Check" else "—",
                notes = if (idx % 6 == 0) "Hypertension/Diabetes follow-up" else "Primary contact",
                chronicConditions = if (idx % 6 == 0) "Hypertension / Type 2 Diabetes" else ""
            )
            if (idx % 5 == 0) {
                list += HouseholdMemberEntity(
                    id = "M-$idx-2",
                    householdId = hhId,
                    fullName = "ANC Mother ($hhId)",
                    ageYears = 22 + (idx % 10),
                    ageMonths = 0,
                    gender = MemberGender.FEMALE,
                    relationshipToHead = "Spouse",
                    clinicalTag = if (idx % 7 == 0) ClinicalTag.HIGH_RISK_ANC else ClinicalTag.ANC,
                    nextDueLabel = if (idx % 10 == 0) "Overdue ANC" else "ANC Follow-up",
                    notes = "Trimester ANC & IFA check",
                    maternalGestationalInfo = "G2P1 · ${(16 + (idx % 20))} weeks"
                )
            }
            if (idx % 4 == 0) {
                list += HouseholdMemberEntity(
                    id = "M-$idx-3",
                    householdId = hhId,
                    fullName = "Infant ($hhId)",
                    ageYears = 0,
                    ageMonths = (idx % 11) + 1,
                    gender = if (idx % 2 == 0) MemberGender.FEMALE else MemberGender.MALE,
                    relationshipToHead = "Child",
                    clinicalTag = ClinicalTag.INFANT_IMMUNISATION,
                    nextDueLabel = if (idx % 8 == 0) "Overdue Vaccine" else "UIP Due",
                    notes = "Immunisation & growth check"
                )
            }
        }
        return list
    }
}
