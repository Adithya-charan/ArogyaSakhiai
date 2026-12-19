package com.hc05.companion.core.ai.runtime

import com.hc05.companion.core.ai.ProtocolCitation
import java.util.concurrent.CopyOnWriteArrayList

enum class DangerSignCategory {
    GENERAL_ACUTE,
    MATERNAL,
    NEWBORN,
    CHILD,
    MALNUTRITION,
    CHRONIC_DISEASE
}

enum class RuleVerificationStatus {
    /**
     * Points to the app's built-in StaticProtocolCatalog UI summaries while
     * official HC-05 organiser protocol documents are awaiting ingestion & validation.
     */
    BUILT_IN_UI_REFERENCE,

    /**
     * Verified against official ingested HC-05 organiser protocol sections.
     */
    VERIFIED_OFFICIAL_CORPUS
}

data class ProtocolTraceReference(
    val protocolId: String,
    val protocolCode: String,
    val sectionTitle: String,
    val referenceExcerpt: String,
    val sourceLabel: String,
    val verificationStatus: RuleVerificationStatus = RuleVerificationStatus.BUILT_IN_UI_REFERENCE
)

data class SafetyRuleDefinition(
    val ruleId: String,
    val category: DangerSignCategory,
    val label: String,
    val severity: String,
    val trace: ProtocolTraceReference
)

/**
 * Extensible, traceable clinical safety rule registry covering Maternal, Newborn,
 * Child, Malnutrition, Chronic-Disease, and General Acute danger signs.
 *
 * Rules do NOT fabricate official organiser protocol codes or unverified drug schedules;
 * each rule explicitly declares whether it traces to a verified official corpus section
 * or the app's built-in UI protocol summary (`BUILT_IN_UI_REFERENCE`).
 */
class SafetyRuleRegistry(
    initialRules: List<SafetyRuleDefinition> = defaultRules()
) {
    private val rules = CopyOnWriteArrayList(initialRules)

    fun registerRule(rule: SafetyRuleDefinition) {
        rules.removeAll { it.ruleId == rule.ruleId }
        rules.add(rule)
    }

    fun getRule(ruleId: String): SafetyRuleDefinition? =
        rules.firstOrNull { it.ruleId == ruleId }

    fun getRulesByCategory(category: DangerSignCategory): List<SafetyRuleDefinition> =
        rules.filter { it.category == category }

    fun allRules(): List<SafetyRuleDefinition> = rules.toList()

    fun resolveCitation(
        ruleId: String,
        verifiedCitationLookup: ((protocolId: String, protocolCode: String) -> ProtocolCitation?)? = null
    ): ProtocolCitation? {
        val def = getRule(ruleId) ?: return null
        val t = def.trace
        val verified = verifiedCitationLookup?.invoke(t.protocolId, t.protocolCode)
        if (verified != null) return verified
        return ProtocolCitation(
            protocolId = t.protocolId,
            protocolCode = t.protocolCode,
            sectionTitle = t.sectionTitle,
            excerpt = t.referenceExcerpt,
            sourceLabel = t.sourceLabel
        )
    }

    companion object {
        fun defaultRules(): List<SafetyRuleDefinition> = listOf(
            SafetyRuleDefinition(
                ruleId = "REF-06-ACUTE",
                category = DangerSignCategory.GENERAL_ACUTE,
                label = "Unconsciousness / respiratory distress / acute life-threatening emergency",
                severity = "CRITICAL",
                trace = ProtocolTraceReference(
                    protocolId = "proto_emerg",
                    protocolCode = "REF-06",
                    sectionTitle = "Emergency Obstetric & Neonatal Triage",
                    referenceExcerpt = "Call 108 or 102, go to the nearest facility that can help, inform the ANM and Medical Officer, and carry the MCP card or referral slip (ESC-1.1). Give nothing by mouth to a person who is unconscious or having fits (ESC-1.3).",
                    sourceLabel = "Built-in UI Protocol Summary (REF-06 · Pending official doc validation)"
                )
            ),
            SafetyRuleDefinition(
                ruleId = "ANC-01-RED",
                category = DangerSignCategory.MATERNAL,
                label = "Maternal / obstetric danger sign (bleeding, BP >= 140/90, eclampsia, or foetal distress)",
                severity = "CRITICAL",
                trace = ProtocolTraceReference(
                    protocolId = "proto_anc",
                    protocolCode = "ANC-01",
                    sectionTitle = "Antenatal Care (ANC) Danger Signs",
                    referenceExcerpt = "Immediate PHC/FRU referral signs: Vaginal bleeding at any gestational age; Severe headache, blurred vision, or BP >= 140/90 mmHg; Convulsions or loss of consciousness; Reduced or absent foetal movement after 20 weeks.",
                    sourceLabel = "Built-in UI Protocol Summary (ANC-01 · Pending official doc validation)"
                )
            ),
            SafetyRuleDefinition(
                ruleId = "HBNC-02-RED",
                category = DangerSignCategory.NEWBORN,
                label = "Newborn danger sign (temperature abnormality, poor feeding, fast breathing >=60/min, cord pus/bleeding)",
                severity = "CRITICAL",
                trace = ProtocolTraceReference(
                    protocolId = "proto_hbnc",
                    protocolCode = "HBNC-02",
                    sectionTitle = "Home-Based Newborn Care (HBNC)",
                    referenceExcerpt = "Refer immediately if: unable to feed, convulsions, chest indrawing, respiratory rate >= 60 breaths/min, fever > 37.5°C, or hypothermia < 35.5°C.",
                    sourceLabel = "Built-in UI Protocol Summary (HBNC-02 · Pending official doc validation)"
                )
            ),
            SafetyRuleDefinition(
                ruleId = "IMNCI-04-RED",
                category = DangerSignCategory.CHILD,
                label = "Childhood diarrhoea / severe dehydration red-flag referral trigger",
                severity = "HIGH",
                trace = ProtocolTraceReference(
                    protocolId = "proto_ors",
                    protocolCode = "IMNCI-04",
                    sectionTitle = "Childhood Diarrhoea — ORS & Zinc",
                    referenceExcerpt = "Urgent referral signs: sunken eyes, lethargy/unconsciousness, unable to drink, blood in stool, or skin pinch goes back very slowly.",
                    sourceLabel = "Built-in UI Protocol Summary (IMNCI-04 · Pending official doc validation)"
                )
            ),
            SafetyRuleDefinition(
                ruleId = "NVBDCP-05-RED",
                category = DangerSignCategory.CHILD,
                label = "Acute febrile illness red-flag combination",
                severity = "HIGH",
                trace = ProtocolTraceReference(
                    protocolId = "proto_fever",
                    protocolCode = "NVBDCP-05",
                    sectionTitle = "Fever & Malaria Screening",
                    referenceExcerpt = "Escalate urgently for: altered sensorium, convulsions, persistent vomiting, petechial rash, or fever > 3 days without improvement.",
                    sourceLabel = "Built-in UI Protocol Summary (NVBDCP-05 · Pending official doc validation)"
                )
            ),
            SafetyRuleDefinition(
                ruleId = "NUT-SAM-RED",
                category = DangerSignCategory.MALNUTRITION,
                label = "Complicated severe malnutrition red-flag signs (bilateral pedal oedema, lethargy, unable to eat/drink, or cold body)",
                severity = "HIGH",
                trace = ProtocolTraceReference(
                    protocolId = "proto_emerg",
                    protocolCode = "REF-06",
                    sectionTitle = "Emergency Referral & Stabilisation (Malnutrition Red Flags)",
                    referenceExcerpt = "Visible severe malnutrition with bilateral foot swelling, inability to feed, lethargy, or low temperature requires urgent PHC/NRC medical officer evaluation.",
                    sourceLabel = "Built-in UI Acute Referral Summary (REF-06 · Pending official malnutrition doc)"
                )
            ),
            SafetyRuleDefinition(
                ruleId = "NCD-CRISIS-RED",
                category = DangerSignCategory.CHRONIC_DISEASE,
                label = "Chronic-disease acute emergency signs (chest pain, stroke/paralysis signs, altered consciousness, or extreme BP crisis)",
                severity = "CRITICAL",
                trace = ProtocolTraceReference(
                    protocolId = "proto_emerg",
                    protocolCode = "REF-06",
                    sectionTitle = "Emergency Referral & Stabilisation (Chronic Disease Crisis)",
                    referenceExcerpt = "Urgent referral required for acute chest pain, sudden weakness/slurred speech, altered consciousness, or extreme hypertensive crisis.",
                    sourceLabel = "Built-in UI Acute Referral Summary (REF-06 · Pending official NCD doc)"
                )
            )
        )
    }
}
