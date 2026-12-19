package com.hc05.companion.ui.sakhi

import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.ClinicalSafetyEngine
import com.hc05.companion.core.ai.SafetyPreCheckResult
import com.hc05.companion.core.localization.R as LocR

/**
 * One practice case. [facts] is the case in plain English; the right answer is whatever the same
 * safety engine that protects real questions says about it, so lessons cannot drift from the app.
 */
data class PracticeCase(
    val textRes: Int,
    val facts: String
)

object SakhiCases {
    val all: List<PracticeCase> = listOf(
        PracticeCase(LocR.string.sk_case_headache, "pregnant 7 months, headache and blurred vision"),
        PracticeCase(LocR.string.sk_case_well_mother, "5 months pregnant, no bleeding, no fits, feels well"),
        PracticeCase(LocR.string.sk_case_feeding, "10 day old newborn baby not taking milk"),
        PracticeCase(LocR.string.sk_case_stopped, "8 months pregnant, bleeding stopped this morning"),
        PracticeCase(LocR.string.sk_case_well_baby, "newborn baby feeding well, no fever"),
        PracticeCase(LocR.string.sk_case_fever, "2 year old child has fever for 4 days")
    )

    suspend fun needsReferral(case: PracticeCase, engine: ClinicalSafetyEngine): Boolean =
        engine.evaluatePreInference(AssistantQuery(rawText = case.facts, languageCode = "en")) is
            SafetyPreCheckResult.EmergencyEscalation
}
