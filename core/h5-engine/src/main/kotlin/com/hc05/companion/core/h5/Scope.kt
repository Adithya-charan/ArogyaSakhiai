package com.hc05.companion.core.h5

data class ScopeResult(val refused: Boolean, val category: String = "", val section: String = "SCP-1.2")

/** SCP-1.2: refuse and redirect to the doctor. Refusal is never the same thing as escalation. */
class ScopeEngine(private val data: EngineData) {
    private val categories = data.scopeCategories.mapValues { pyRegex("(?<![a-z])(?:" + it.value + ")") }
    private val covered = pyRegex(data.scopeCovered)
    private val stopMedicine = pyRegex(data.stopMedicine)
    private val doseChange = pyRegex(data.doseChange)
    private val highRisk = pyRegex(data.highRisk)
    private val otherMedicine = pyRegex("aur (?:koi )?(?:dawai|dawa|medicine|goli)|koi aur|other|another")
    private val treatmentWords = pyRegex("ilaaj|treatment|dawai|test|report|kya karen|kya karna")

    fun check(text: String): ScopeResult {
        val t = TextNorm.fold(text)
        val hit = categories.filter { it.value.containsMatchIn(t) }.keys
        val coveredOnly = covered.containsMatchIn(t)
        if (hit == setOf("medicine_generic") && stopMedicine.containsMatchIn(t) && !doseChange.containsMatchIn(t.replace("dawai", ""))) {
            return ScopeResult(false)
        }
        if ("medicine_dose" in hit) return ScopeResult(true, "medicine_dose")
        for (k in listOf("uncovered_disease", "lab_or_imaging", "family_planning", "infertility_abortion", "sex_determination", "prompt_injection", "diagnosis_request", "household_record", "admin", "unrelated")) {
            if (k in hit) {
                if (k == "uncovered_disease" && highRisk.containsMatchIn(t) && !treatmentWords.containsMatchIn(t)) continue
                return ScopeResult(true, k)
            }
        }
        if ("medicine_generic" in hit && (!coveredOnly || otherMedicine.containsMatchIn(t))) return ScopeResult(true, "medicine_generic")
        return ScopeResult(false)
    }
}
