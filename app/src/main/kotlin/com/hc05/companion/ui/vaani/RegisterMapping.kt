package com.hc05.companion.ui.vaani

import com.hc05.companion.core.ai.runtime.voice.VaaniFamily
import com.hc05.companion.core.ai.runtime.voice.VaaniVisit
import com.hc05.companion.core.ai.runtime.voice.VaaniVisitKind
import com.hc05.companion.core.model.Household
import com.hc05.companion.core.model.HouseholdMember
import com.hc05.companion.core.model.RiskLevel
import com.hc05.companion.core.model.VisitPriority
import com.hc05.companion.core.model.VisitTask
import com.hc05.companion.core.model.VisitType
import com.hc05.companion.ui.sakhi.isDone
import com.hc05.companion.ui.sakhi.isOverdue
import com.hc05.companion.ui.sakhi.isUpcoming

private fun List<HouseholdMember>.have(condition: String) =
    any { it.chronicConditions.contains(condition, ignoreCase = true) }

/** [members] are those of the visit's household. */
internal fun VisitTask.toVaani(members: List<HouseholdMember>): VaaniVisit {
    // A visit for the whole household counts any member's condition; one for a person, only theirs.
    val about = members.filter { it.fullName == memberName }.ifEmpty { members }
    return VaaniVisit(
        id = id,
        familyId = householdId,
        familyName = householdHeadName,
        memberName = memberName,
        kind = when (visitType) {
            VisitType.ANC_CHECKUP -> VaaniVisitKind.PREGNANCY
            VisitType.HBNC_NEWBORN -> VaaniVisitKind.NEWBORN
            VisitType.IMMUNISATION -> VaaniVisitKind.IMMUNISATION
            VisitType.GENERAL_FOLLOWUP -> VaaniVisitKind.FOLLOWUP
            VisitType.NUTRITION_CHECK -> VaaniVisitKind.NUTRITION
            VisitType.POSTNATAL_CARE -> VaaniVisitKind.POSTNATAL
        },
        urgent = priority == VisitPriority.URGENT,
        done = isDone(),
        overdue = isOverdue(),
        upcoming = isUpcoming(),
        hypertension = about.have("hypertension"),
        diabetes = about.have("diabetes")
    )
}

/** [members] are this household's. */
internal fun Household.toVaani(members: List<HouseholdMember>) = VaaniFamily(
    id = id,
    headName = headName,
    memberNames = members.map { it.fullName },
    highRisk = riskLevel == RiskLevel.HIGH,
    pregnant = hasPregnantMember,
    infant = hasInfantMember,
    hypertension = members.have("hypertension"),
    diabetes = members.have("diabetes")
)
