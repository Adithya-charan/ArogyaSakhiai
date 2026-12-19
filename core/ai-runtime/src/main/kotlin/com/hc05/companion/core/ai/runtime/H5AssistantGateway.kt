package com.hc05.companion.core.ai.runtime

import com.hc05.companion.core.ai.AssistantEngineStatus
import com.hc05.companion.core.ai.AssistantGateway
import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.AssistantResponse
import com.hc05.companion.core.ai.ClinicalSafetyEngine
import com.hc05.companion.core.ai.DangerSignMatch
import com.hc05.companion.core.ai.ProtocolCitation
import com.hc05.companion.core.ai.RefusalCategory
import com.hc05.companion.core.ai.SafetyPreCheckResult
import com.hc05.companion.core.h5.DangerEngine
import com.hc05.companion.core.h5.EngineData
import com.hc05.companion.core.h5.H5Engine
import com.hc05.companion.core.h5.H5Result
import kotlinx.coroutines.Dispatchers
import com.hc05.companion.core.ai.ModelAvailability
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * H5 protocol-book assistant.
 *
 * Order of work for every question:
 *  1. danger signs, from the H5 rules AND the older safety engine - if either finds one the answer is "refer immediately";
 *  2. scope (H5 refusal list, or the older engine's out-of-scope) - refuse and send to the doctor;
 *  3. a grounded answer copied from the protocol book, with at most two leaf-section citations;
 *  4. if the H5 book has nothing, the worker is told so and sent to the doctor or ANM.
 * No other corpus and no language model is consulted for a question; [delegate] only supplies the engine status.
 */
class H5AssistantGateway(
    private val engineProvider: () -> H5Engine,
    private val legacySafety: ClinicalSafetyEngine,
    val delegate: AssistantGateway,
    /** The danger rules on their own, for when the full engine cannot be built. */
    private val dangerRulesProvider: () -> DangerEngine = { DangerEngine(EngineData.loadBundled()) },
) : AssistantGateway {

    /**
     * The protocol book works without any model, so the status says so: safety and retrieval are connected, and when
     * no model is ready the identifier is [BOOK_ID] (the screen shows "protocol book, works offline" for it).
     */
    override val engineStatus: Flow<AssistantEngineStatus> get() = delegate.engineStatus.map { st ->
        if (st.modelAvailability == ModelAvailability.READY) st.copy(safetyEngineConnected = true, retrieverConnected = true)
        else st.copy(safetyEngineConnected = true, retrieverConnected = true, modelIdentifier = BOOK_ID)
    }

    private val engine: H5Engine by lazy(engineProvider)

    override suspend fun processQuery(query: AssistantQuery): AssistantResponse = withContext(Dispatchers.Default) {
        val book = try {
            engine
        } catch (e: Exception) {
            // An emergency must not depend on the protocol book loading. Anything else is reported as unavailable.
            return@withContext emergencyWithoutBook(query) ?: throw e
        }
        val h5 = book.answer(query.rawText)
        val legacy = legacySafety.evaluatePreInference(query)

        if (h5.escalate) return@withContext emergency(h5)
        val telugu = TeluguDangerSigns.check(query.rawText)
        if (telugu.isNotEmpty()) return@withContext teluguEmergency(query.rawText, telugu)
        if (legacy is SafetyPreCheckResult.EmergencyEscalation) return@withContext emergency(legacy)

        AppQuestions.classify(query.rawText)?.let { kind ->
            val inEnglish = TeluguSearchWords.english(query.rawText)?.let { book.answer(it) }
            if (inEnglish?.escalate == true) return@withContext emergency(inEnglish)
            return@withContext appQuestion(kind)
        }
        if (h5.refused) {
            if (h5.ruleIds.firstOrNull() == "medicine_dose") {
                VaccineTimingQuestion.withoutInjectionWord(query.rawText)?.let { plain ->
                    val again = book.answer(plain)
                    if (again.escalate) return@withContext emergency(again)
                    if (again.stage == "retrieval" && again.citedSectionIds.any { it.startsWith("IMM-") }) return@withContext answer(again, query.rawText)
                }
            }
            return@withContext refusal(h5)
        }
        if (TeluguSearchWords.asksToChangeMedicine(query.rawText)) {
            return@withContext AssistantResponse.OutOfScopeRefusal(
                reason = "This is outside the protocol book.",
                guidance = "Please ask the Medical Officer at the PHC (or your ANM). If any danger sign is present, refer immediately.",
                suggestedProtocolId = "SCP-1.2",
                category = RefusalCategory.MEDICINE,
            )
        }
        if (VagueQuestion.isVague(query.rawText)) return@withContext VagueQuestion.ask(query, query.languageCode)
        // The book is in English. A Telugu question is searched again with English words; the same danger and scope rules run on those.
        TeluguSearchWords.english(query.rawText)?.let { words ->
            val t = engine.answer(words)
            if (t.escalate) return@withContext emergency(t)
            if (t.refused) return@withContext refusal(t)
            if (t.stage == "retrieval") return@withContext answer(t, query.rawText)
        }
        if (h5.stage == "retrieval") return@withContext answer(h5, query.rawText)
        // Nothing in the protocol book supports an answer. No other corpus and no model is asked.
        when (legacy) {
            is SafetyPreCheckResult.OutOfScope -> AssistantResponse.OutOfScopeRefusal(
                reason = legacy.reason,
                guidance = legacy.guidance ?: NOT_FOUND_GUIDANCE,
                suggestedProtocolId = "SCP-1.2",
                category = legacy.category,
            )
            is SafetyPreCheckResult.ClarificationNeeded -> AssistantResponse.Clarification(legacy.prompt, legacy.suggestedOptions)
            else -> AssistantResponse.OutOfScopeRefusal(
                reason = "I could not find this in the protocol book.",
                guidance = NOT_FOUND_GUIDANCE,
                suggestedProtocolId = "SCP-1.2",
                category = RefusalCategory.NOT_IN_BOOK,
            )
        }
    }

    private fun appQuestion(kind: AppQuestions.Kind) = when (kind) {
        AppQuestions.Kind.APP_PRIVACY -> AssistantResponse.OutOfScopeRefusal(
            reason = "This is a question about the app, not about health.",
            guidance = "Privacy and data, in the Device tab, shows what this app stores and what can leave this phone.",
            category = RefusalCategory.APP_PRIVACY,
        )
        AppQuestions.Kind.HOUSEHOLD_RECORD -> AssistantResponse.OutOfScopeRefusal(
            reason = "This is about a family's own records.",
            guidance = "The protocol book does not contain anyone's records. Look the family up in Families.",
            category = RefusalCategory.HOUSEHOLD_RECORD,
        )
    }

    private fun emergency(legacy: SafetyPreCheckResult.EmergencyEscalation) = AssistantResponse.EmergencyReferral(
        headline = "REFER IMMEDIATELY",
        dangerSigns = legacy.dangerSigns,
        immediateInstruction = legacy.immediateActionInstruction,
        citations = legacy.citations,
        suggestedProtocolId = legacy.matchedProtocolId,
    )

    /** Danger-sign checks that need nothing from retrieval: the H5 rules on their own, the Telugu rules, the older rules. */
    private suspend fun emergencyWithoutBook(query: AssistantQuery): AssistantResponse.EmergencyReferral? {
        val found = runCatching { dangerRulesProvider().check(query.rawText).hits.map { it.ruleId to it.section } }.getOrDefault(emptyList())
            .ifEmpty { TeluguDangerSigns.check(query.rawText).map { it.ruleId to it.section } }
        if (found.isNotEmpty()) {
            val sections = found.map { it.second }.distinct()
            return AssistantResponse.EmergencyReferral(
                headline = "REFER IMMEDIATELY (call 108)",
                dangerSigns = found.take(4).map { (id, section) ->
                    DangerSignMatch(id, id.replaceFirst(Regex("^[0-9.]+-"), "").replace('-', ' '), "EMERGENCY", section)
                },
                immediateInstruction = "REFER IMMEDIATELY. Call 108 (102 for pregnant women and sick infants). (ESC-1.1)",
                citations = sections.take(2).map { ProtocolCitation("h5-ESC", "ESC", "", "", "H5 protocol book (simplified, synthetic)", "", it) },
                suggestedProtocolId = sections.first(),
            )
        }
        val legacy = runCatching { legacySafety.evaluatePreInference(query) }.getOrNull()
        return (legacy as? SafetyPreCheckResult.EmergencyEscalation)?.let { emergency(it) }
    }

    private fun refusal(r: H5Result) = AssistantResponse.OutOfScopeRefusal(
        reason = "This is outside the protocol book.",
        guidance = "Please ask the Medical Officer at the PHC (or your ANM). If any danger sign is present, refer immediately.",
        suggestedProtocolId = "SCP-1.2",
        category = categoryOf(r.ruleIds.firstOrNull()),
    )

    private fun teluguEmergency(question: String, hits: List<TeluguDangerSigns.Hit>): AssistantResponse.EmergencyReferral {
        val answer = engine.composer.forEscalation(question, hits.map { it.section }.distinct(), emptyList())
        return AssistantResponse.EmergencyReferral(
            headline = "REFER IMMEDIATELY (call 108)",
            dangerSigns = hits.take(4).map { DangerSignMatch(it.ruleId, it.ruleId.replace('-', ' '), "EMERGENCY", it.section) },
            immediateInstruction = "వెంటనే ఆసుపత్రికి పంపండి. 108 కు కాల్ చేయండి (గర్భిణికి, పసిబిడ్డకు 102 కూడా).\n" + answer.text,
            citations = answer.cited.map(::citation),
            suggestedProtocolId = answer.cited.firstOrNull(),
        )
    }

    private fun categoryOf(scopeCategory: String?) = when (scopeCategory) {
        "medicine_dose", "medicine_generic" -> RefusalCategory.MEDICINE
        "uncovered_disease", "lab_or_imaging" -> RefusalCategory.DIAGNOSIS
        else -> RefusalCategory.NOT_IN_BOOK
    }

    private fun citation(id: String): ProtocolCitation {
        val s = engine.section(id)
        val code = id.substringBefore('-')
        return ProtocolCitation(
            protocolId = "h5-$code",
            protocolCode = code,
            sectionTitle = s?.title.orEmpty(),
            excerpt = s?.clean.orEmpty().take(280),
            sourceLabel = "H5 protocol book (simplified, synthetic)",
            documentTitle = s?.groupTitle.orEmpty(),
            sectionId = id,
        )
    }

    private fun emergency(r: H5Result) = AssistantResponse.EmergencyReferral(
        headline = "REFER IMMEDIATELY (call 108)",
        dangerSigns = r.ruleIds.take(4).map { id ->
            val section = r.citedSectionIds.firstOrNull { c -> c.removePrefix("ESC-") == id.substringBefore('-') } ?: r.citedSectionIds.first()
            DangerSignMatch(ruleId = id, label = id.substringAfter('-').replace('-', ' '), severity = "EMERGENCY", recommendedProtocolId = section)
        },
        immediateInstruction = r.answerText,
        citations = r.citedSectionIds.map(::citation),
        suggestedProtocolId = r.citedSectionIds.firstOrNull(),
    )

    private fun answer(r: H5Result, question: String): AssistantResponse.ProtocolAnswer {
        // Last gate before the worker sees text: it must be supported by the sections it cites.
        val ok = engine.verify(r).verified
        val (text, cited) = if (ok) r.answerText to r.citedSectionIds else engine.safeFallback(r)
        return protocolAnswer(ProtocolTableRows.addTo(question, text, cited.mapNotNull(engine::section)), cited)
    }

    private fun protocolAnswer(text: String, cited: List<String>) = AssistantResponse.ProtocolAnswer(
        answerText = text,
        citations = cited.map(::citation),
        clinicalNotice = "Copied from the protocol book. Simplified synthetic material - a health worker decides and refers.",
        fromProtocolTextOnly = true,
        mentionsDangerSign = false,
    )

    companion object {
        const val BOOK_ID = "h5-protocol-book"
        const val NOT_FOUND_GUIDANCE = "Please ask the Medical Officer at the PHC (or your ANM). If any danger sign is present, refer immediately."
    }
}
