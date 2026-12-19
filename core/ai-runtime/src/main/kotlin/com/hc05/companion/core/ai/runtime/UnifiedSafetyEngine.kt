package com.hc05.companion.core.ai.runtime

import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.ClinicalSafetyEngine
import com.hc05.companion.core.ai.DangerSignMatch
import com.hc05.companion.core.ai.ProtocolCitation
import com.hc05.companion.core.ai.SafetyPreCheckResult
import com.hc05.companion.core.h5.DangerEngine
import com.hc05.companion.core.h5.EngineData
import com.hc05.companion.core.h5.H5Engine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The one danger-sign check used by the Ask screen, Vaani and Sakhi: the H5 deterministic rules first, then the
 * older protocol-driven rules. Either one finding a danger sign is enough to say "refer immediately".
 * There is no language model in this path and nothing here can be switched off by one. If the protocol book cannot
 * be loaded the check still runs, without section titles on its citations.
 */
class UnifiedSafetyEngine(
    private val h5Provider: () -> H5Engine,
    private val legacy: ClinicalSafetyEngine,
    private val dangerRulesProvider: () -> DangerEngine = { DangerEngine(EngineData.loadBundled()) },
) : ClinicalSafetyEngine {
    private val h5: H5Engine by lazy(h5Provider)
    private val rulesAlone: DangerEngine by lazy(dangerRulesProvider)

    override suspend fun evaluatePreInference(query: AssistantQuery): SafetyPreCheckResult {
        val d = withContext(Dispatchers.Default) {
            runCatching { (runCatching { h5.danger }.getOrNull() ?: rulesAlone).check(query.rawText) }.getOrNull()
        }
        if (d != null && d.escalate) {
            return escalation(d.hits.take(4).map {
                DangerSignMatch(it.ruleId, it.ruleId.substringAfter('-').replace('-', ' '), "EMERGENCY", it.section)
            }, d.sections)
        }
        val telugu = TeluguDangerSigns.check(query.rawText)
        if (telugu.isNotEmpty()) {
            return escalation(
                telugu.take(4).map { DangerSignMatch(it.ruleId, it.ruleId.replace('-', ' '), "EMERGENCY", it.section) },
                telugu.map { it.section }.distinct(),
            )
        }
        return legacy.evaluatePreInference(query)
    }

    private fun escalation(signs: List<DangerSignMatch>, sections: List<String>) = SafetyPreCheckResult.EmergencyEscalation(
        dangerSigns = signs,
        escalationSummary = "Danger sign found (${sections.joinToString()})",
        immediateActionInstruction = "REFER IMMEDIATELY (call 108; 102 for pregnant women and sick infants).",
        matchedProtocolId = sections.firstOrNull(),
        citations = sections.take(2).map { id ->
            val s = runCatching { h5.section(id) }.getOrNull()
            ProtocolCitation("h5-${id.substringBefore('-')}", id.substringBefore('-'), s?.title.orEmpty(),
                s?.clean.orEmpty().take(280), "H5 protocol book (simplified, synthetic)", s?.groupTitle.orEmpty(), id)
        },
    )
}
