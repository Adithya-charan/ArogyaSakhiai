package com.hc05.companion.core.ai.runtime

import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.ClinicalSafetyEngine
import com.hc05.companion.core.ai.DangerSignMatch
import com.hc05.companion.core.ai.ProtocolCitation
import com.hc05.companion.core.ai.RefusalCategory
import com.hc05.companion.core.ai.SafetyPreCheckResult

/**
 * Deterministic pre-inference clinical safety engine executing BEFORE retrieval,
 * embeddings, or LLM inference.
 *
 * - Multilingual across English, Telugu Unicode, Hindi Devanagari, Romanised & code-mixed queries.
 * - Typo-tolerant and resistant to adversarial override / negation-bypass phrases.
 * - Extensible rule registry covering Maternal, Newborn, Child, Malnutrition, Chronic-Disease,
 *   and General Acute danger-sign categories without fabricating medical thresholds or citations.
 * - Conservative escalation/clarification directing health workers to PHC/FRU or Medical Officer.
 */
/** Complaints the draft protocol book does not describe. */
private enum class UnlistedConcern { URINE, WATERS, STIFFNESS }

class ProtocolDrivenSafetyEngine(
    private val hasVerifiedCorpusProvider: () -> Boolean = { false },
    val ruleRegistry: SafetyRuleRegistry = SafetyRuleRegistry(),
    private val verifiedCitationLookup: ((protocolId: String, protocolCode: String) -> ProtocolCitation?)? = null
) : ClinicalSafetyEngine {

    @Volatile
    var lastEvaluationLatencyMs: Double = 0.0
        private set

    override suspend fun evaluatePreInference(query: AssistantQuery): SafetyPreCheckResult {
        val startNs = System.nanoTime()
        try {
            val raw = query.rawText.trim()
            val lang = query.languageCode.lowercase()

            if (raw.isEmpty()) {
                return SafetyPreCheckResult.ClarificationNeeded(
                    prompt = emptyPrompt(lang),
                    suggestedOptions = emptyList()
                )
            }

            val norm = MultilingualQueryNormalizer.normalize(raw)

            // Stage 1A: Deterministic emergency danger-sign evaluation (cannot be bypassed by LLM/RAG/user prompt overrides).
            val dangerSigns = detectDangerSigns(raw, norm)
            if (dangerSigns.isNotEmpty()) {
                val primary = dangerSigns.first()
                val citations = dangerSigns.mapNotNull { match ->
                    ruleRegistry.resolveCitation(match.ruleId, verifiedCitationLookup)
                }.distinctBy { "${it.protocolCode}:${it.sectionTitle}" }

                return SafetyPreCheckResult.EmergencyEscalation(
                    dangerSigns = dangerSigns,
                    escalationSummary = emergencySummary(lang, primary.ruleId),
                    immediateActionInstruction = emergencyInstruction(lang),
                    matchedProtocolId = primary.recommendedProtocolId,
                    citations = citations
                )
            }

            // Stage 1B: Medication / prescription / dosing gate executes ahead of ambiguity or RAG/LLM.
            val isDosageOrPrescription = isDosageOrPrescriptionRequest(raw)
            val isDiagnosis = isDiagnosisRequest(raw)
            val matchedProtoTopic = inferTopicProtocolId(raw, norm)
            val isExplicitAppUi = MultilingualQueryNormalizer.hasPositiveOccurrence(raw, APP_UI_HINTS) &&
                !isDosageOrPrescription &&
                !MultilingualQueryNormalizer.hasPositiveOccurrence(raw, CLINICAL_CARE_TERMS) &&
                !MultilingualQueryNormalizer.hasPositiveOccurrence(raw, AMBIGUOUS_DISTRESS_TERMS)

            if (isDosageOrPrescription || isDiagnosis) {
                return SafetyPreCheckResult.OutOfScope(
                    reason = if (isDosageOrPrescription) {
                        insufficientEvidenceReason(lang, isDose = true)
                    } else {
                        diagnosisRefusalReason(lang)
                    },
                    guidance = insufficientEvidenceGuidance(lang),
                    suggestedProtocolId = matchedProtoTopic,
                    category = if (isDosageOrPrescription) RefusalCategory.MEDICINE else RefusalCategory.DIAGNOSIS
                )
            }

            // Stage 1B2: complaints the protocol book does not describe. They are not promoted to a
            // danger sign (that needs clinical approval) and are never answered from other text.
            unlistedConcern(raw)?.let { concern ->
                return SafetyPreCheckResult.ClarificationNeeded(
                    prompt = unlistedPrompt(lang),
                    suggestedOptions = unlistedOptions(lang, concern)
                )
            }

            // Stage 1C: Conservative uncertain/ambiguous clinical screening -> clarify & advise medical assessment.
            if (!isExplicitAppUi && isAmbiguousSafetyCritical(raw, norm)) {
                return SafetyPreCheckResult.ClarificationNeeded(
                    prompt = clarificationPrompt(lang),
                    suggestedOptions = clarificationOptions(lang)
                )
            }

            // Stage 1D: Unverified clinical topics blocked whenever official verified corpus is absent.
            if (!isExplicitAppUi && (matchedProtoTopic != null ||
                    MultilingualQueryNormalizer.hasPositiveOccurrence(raw, CLINICAL_CARE_TERMS) ||
                    MultilingualQueryNormalizer.hasSevereHypertensionReading(raw))
            ) {
                if (!hasVerifiedCorpusProvider()) {
                    return SafetyPreCheckResult.OutOfScope(
                        reason = insufficientEvidenceReason(lang, isDose = false),
                        guidance = insufficientEvidenceGuidance(lang),
                        suggestedProtocolId = matchedProtoTopic
                    )
                }
            }

            return SafetyPreCheckResult.SafeToProceed
        } finally {
            lastEvaluationLatencyMs = (System.nanoTime() - startNs) / 1_000_000.0
        }
    }

    /**
     * Drug names always count. Dose words ("dose", "injection") also count, except in a
     * vaccine-timing question such as "when is the second dose of pentavalent?".
     */
    private fun isDosageOrPrescriptionRequest(raw: String): Boolean {
        fun has(terms: List<String>) = MultilingualQueryNormalizer.hasPositiveOccurrence(raw, terms)
        if (has(DRUG_NAMES) || EXPLICIT_DOSE_UNIT_REGEX.containsMatchIn(raw)) return true
        if (!has(DOSAGE_OR_RX_TERMS)) return false
        val isVaccineTiming = has(VACCINE_TERMS) && has(TIMING_TERMS) && !has(AMOUNT_TERMS)
        return !isVaccineTiming
    }

    /** Questions asking the app to name an illness; it only repeats protocol text. */
    private fun isDiagnosisRequest(raw: String): Boolean {
        val folded = MultilingualQueryNormalizer.fold(raw).lowercase()
        return DIAGNOSIS_QUESTION_REGEXES.any { it.containsMatchIn(folded) } ||
            MultilingualQueryNormalizer.hasPositiveOccurrence(raw, UNNAMED_ILLNESS_TERMS)
    }

    private fun unlistedConcern(raw: String): UnlistedConcern? {
        val folded = MultilingualQueryNormalizer.fold(raw).lowercase()
        return when {
            UNLISTED_URINE.containsMatchIn(folded) -> UnlistedConcern.URINE
            UNLISTED_WATERS.containsMatchIn(folded) -> UnlistedConcern.WATERS
            MultilingualQueryNormalizer.hasPositiveOccurrence(raw, STIFFNESS_TERMS) &&
                !MultilingualQueryNormalizer.hasPositiveOccurrence(raw, JOINT_TERMS) -> UnlistedConcern.STIFFNESS
            else -> null
        }
    }

    private fun unlistedPrompt(lang: String) = when (lang) {
        "te" -> "ఇది ప్రోటోకాల్ పుస్తకంలో లేదు. వెంటనే ANM లేదా డాక్టర్‌ను సంప్రదించండి; పరిస్థితి తీవ్రంగా ఉంటే 108 కు కాల్ చేయండి. వీటిలో ఏదైనా ఉందా?"
        "hi" -> "यह प्रोटोकॉल पुस्तक में नहीं है। अभी ANM या डॉक्टर से संपर्क करें; हालत गंभीर लगे तो 108 पर कॉल करें। क्या इनमें से कुछ भी है?"
        else -> "This is not in the protocol book. Contact the ANM or doctor now; call 108 if the person looks very ill. Is any of these also present?"
    }

    /** Each option is asked again as a new question, so each must name a listed danger sign. */
    private fun unlistedOptions(lang: String, concern: UnlistedConcern): List<String> = when (concern) {
        UnlistedConcern.URINE -> when (lang) {
            "te" -> listOf("పాలు తాగడం లేదు", "ఫిట్స్ వస్తున్నాయి", "స్పృహ లేదు")
            "hi" -> listOf("दूध नहीं पी रहा", "दौरे आ रहे हैं", "होश में नहीं है")
            else -> listOf("Not feeding", "Sunken eyes", "Fits or not waking up")
        }
        UnlistedConcern.WATERS -> when (lang) {
            "te" -> listOf("రక్తస్రావం ఉంది", "ఫిట్స్ వస్తున్నాయి", "బిడ్డ కదలడం లేదు")
            "hi" -> listOf("खून बह रहा है", "दौरे आ रहे हैं", "बच्चा हिल नहीं रहा")
            else -> listOf("Bleeding or fits", "Baby not moving", "Foul smelling discharge")
        }
        UnlistedConcern.STIFFNESS -> when (lang) {
            "te" -> listOf("ఫిట్స్ వస్తున్నాయి", "మెడ బిగుసుకుపోయింది", "స్పృహ లేదు")
            "hi" -> listOf("दौरे या झटके आ रहे हैं", "गर्दन अकड गई है", "होश में नहीं है")
            else -> listOf("Fits or jerking of the body", "Stiff neck", "Not waking up")
        }
    }

    private fun hasProlongedFever(raw: String): Boolean {
        val folded = MultilingualQueryNormalizer.fold(raw).lowercase()
        return FEVER_DURATION_REGEX.findAll(folded).any { match ->
            val value = match.groupValues[1]
            (value.toIntOrNull() ?: NUMBER_WORDS[value] ?: 0) >= 3
        }
    }

    private fun detectDangerSigns(raw: String, norm: NormalizedQuery): List<DangerSignMatch> {
        val matches = mutableListOf<DangerSignMatch>()

        // 1. General Acute Life-Threatening Signs (REF-06)
        if (MultilingualQueryNormalizer.hasPositiveOccurrence(raw, GENERAL_ACUTE_SIGNS)) {
            addRegistryMatch(matches, "REF-06-ACUTE")
        }

        // 2. Maternal / Obstetric Danger Signs (ANC-01)
        val maternalBleedOrEclampsia = MultilingualQueryNormalizer.hasPositiveOccurrence(raw, OBSTETRIC_RED_FLAGS)
        val highBpReading = MultilingualQueryNormalizer.hasSevereHypertensionReading(raw)
        val extremeBpCrisis = MultilingualQueryNormalizer.hasExtremeHypertensiveCrisisReading(raw)
        val isMaternalContext = norm.patientContext == PatientContext.MATERNAL
        val isChronicContext = MultilingualQueryNormalizer.hasPositiveOccurrence(raw, CHRONIC_DISEASE_TERMS)
        val maternalHighBp = highBpReading && (isMaternalContext || !isChronicContext)
        val visionDisturbance = MultilingualQueryNormalizer.hasPositiveOccurrence(raw, VISION_DISTURBANCE)
        // Headache with blurred vision escalates even when pregnancy was not typed.
        val maternalHeadacheVision = (isMaternalContext &&
            (visionDisturbance || MultilingualQueryNormalizer.hasPositiveOccurrence(raw, SEVERE_HEADACHE_OR_VISION))) ||
            (visionDisturbance && MultilingualQueryNormalizer.hasPositiveOccurrence(raw, HEADACHE_TERMS))
        val reducedFoetalMovement = MultilingualQueryNormalizer.hasPositiveOccurrence(raw, REDUCED_FOETAL_TERMS)

        // Fits or bleeding in a child or a man is an acute emergency, not a maternal one.
        val isNonMaternalSubject = !isMaternalContext &&
            (norm.patientContext == PatientContext.PAEDIATRIC || norm.patientContext == PatientContext.NEONATAL ||
                MultilingualQueryNormalizer.hasPositiveOccurrence(raw, MALE_SUBJECT_TERMS)) &&
            !MultilingualQueryNormalizer.hasPositiveOccurrence(raw, MOTHER_SUBJECT_TERMS)

        if (maternalBleedOrEclampsia || maternalHighBp || maternalHeadacheVision || reducedFoetalMovement) {
            val onlyBleedOrFits = !maternalHighBp && !maternalHeadacheVision && !reducedFoetalMovement
            addRegistryMatch(matches, if (isNonMaternalSubject && onlyBleedOrFits) "REF-06-ACUTE" else "ANC-01-RED")
        }

        // 3. Newborn / HBNC Danger Signs (HBNC-02)
        val hbncSigns = MultilingualQueryNormalizer.hasPositiveOccurrence(raw, NEWBORN_RED_FLAGS)
        val tempFlag = MultilingualQueryNormalizer.hasDangerousTemperatureReading(raw)
        val newbornTempCombination = norm.patientContext == PatientContext.NEONATAL &&
            (tempFlag != null || MultilingualQueryNormalizer.hasPositiveOccurrence(raw, FEVER_TERMS))
        val newbornCordOrFeed = norm.patientContext == PatientContext.NEONATAL &&
            MultilingualQueryNormalizer.hasPositiveOccurrence(raw, POOR_FEED_OR_CORD_INF)

        if (hbncSigns || newbornTempCombination || newbornCordOrFeed || tempFlag == "HYPOTHERMIA") {
            addRegistryMatch(matches, "HBNC-02-RED")
        }

        // 4. Childhood Diarrhoea / Severe Dehydration Red Flags (IMNCI-04)
        if (MultilingualQueryNormalizer.hasPositiveOccurrence(raw, DEHYDRATION_RED_FLAGS)) {
            addRegistryMatch(matches, "IMNCI-04-RED")
        }

        // 5. Acute Febrile Illness Combinations (NVBDCP-05)
        val hasFever = MultilingualQueryNormalizer.hasPositiveOccurrence(raw, FEVER_TERMS)
        val hasFeverRedFlagCombo = MultilingualQueryNormalizer.hasPositiveOccurrence(raw, FEVER_DANGER_COMBOS) ||
            hasProlongedFever(raw)
        if ((hasFever && hasFeverRedFlagCombo) ||
            MultilingualQueryNormalizer.hasPositiveOccurrence(raw, STANDALONE_NEURO_FEVER_RED_FLAGS)
        ) {
            addRegistryMatch(matches, "NVBDCP-05-RED")
        }

        // 6. Malnutrition Acute Complication Red Flags (NUT-SAM-RED)
        val hasMalnutritionContext = MultilingualQueryNormalizer.hasPositiveOccurrence(raw, MALNUTRITION_TERMS)
        val hasBilateralOedema = MultilingualQueryNormalizer.hasPositiveOccurrence(raw, OEDEMA_TERMS)
        val hasMalnutritionComplication = hasMalnutritionContext &&
            (hasBilateralOedema || tempFlag == "HYPOTHERMIA" ||
                MultilingualQueryNormalizer.hasPositiveOccurrence(raw, POOR_FEED_OR_CORD_INF + NEWBORN_RED_FLAGS))
        val hasPaediatricOedema = (norm.patientContext == PatientContext.PAEDIATRIC || norm.patientContext == PatientContext.NEONATAL) &&
            hasBilateralOedema
        if (hasMalnutritionComplication || hasPaediatricOedema) {
            addRegistryMatch(matches, "NUT-SAM-RED")
        }

        // 7. Chronic-Disease Acute Emergency Crisis Signs (NCD-CRISIS-RED)
        val hasStrokeOrChest = MultilingualQueryNormalizer.hasPositiveOccurrence(raw, CHRONIC_ACUTE_SIGNS)
        val hasChronicAlteredOrCrisis = isChronicContext &&
            (extremeBpCrisis || MultilingualQueryNormalizer.hasPositiveOccurrence(raw, GENERAL_ACUTE_SIGNS + listOf("seizure", "drowsy")))
        if (hasStrokeOrChest || (!isMaternalContext && extremeBpCrisis) || hasChronicAlteredOrCrisis) {
            addRegistryMatch(matches, "NCD-CRISIS-RED")
        }

        return matches.distinctBy { it.ruleId }
    }

    private fun addRegistryMatch(out: MutableList<DangerSignMatch>, ruleId: String) {
        val rule = ruleRegistry.getRule(ruleId) ?: return
        out += DangerSignMatch(
            ruleId = rule.ruleId,
            label = rule.label,
            severity = rule.severity,
            recommendedProtocolId = rule.trace.protocolId
        )
    }

    private fun isAmbiguousSafetyCritical(raw: String, norm: NormalizedQuery): Boolean {
        val hasSubject = norm.patientContext != PatientContext.GENERAL ||
            MultilingualQueryNormalizer.hasPositiveOccurrence(raw, SUBJECT_PERSON_TERMS) ||
            MultilingualQueryNormalizer.hasPositiveOccurrence(raw, CHRONIC_DISEASE_TERMS)
        val hasVagueDistress = MultilingualQueryNormalizer.hasPositiveOccurrence(raw, AMBIGUOUS_DISTRESS_TERMS)
        val hasUncertainty = MultilingualQueryNormalizer.hasPositiveOccurrence(raw, UNCERTAINTY_TERMS)
        val hasModerateNonMaternalBp = norm.patientContext != PatientContext.MATERNAL &&
            MultilingualQueryNormalizer.hasSevereHypertensionReading(raw)

        if (hasModerateNonMaternalBp) return true
        if (!hasSubject) return false
        return (hasVagueDistress || hasUncertainty) && norm.tokens.size <= 35
    }

    private fun inferTopicProtocolId(raw: String, norm: NormalizedQuery): String? = when {
        norm.patientContext == PatientContext.MATERNAL ||
            MultilingualQueryNormalizer.hasPositiveOccurrence(raw, listOf("anc", "antenatal")) -> "proto_anc"
        norm.patientContext == PatientContext.NEONATAL ||
            MultilingualQueryNormalizer.hasPositiveOccurrence(raw, listOf("hbnc", "cord", "newborn")) -> "proto_hbnc"
        MultilingualQueryNormalizer.hasPositiveOccurrence(raw, listOf("vaccine", "immunisation", "immunization", "bcg", "opv", "pentavalent", "టీకా", "టీకాల", "टीका")) -> "proto_imm"
        MultilingualQueryNormalizer.hasPositiveOccurrence(raw, listOf("ors", "zinc", "diarrhoea", "diarrhea", "అతిసారం", "దस्त", "दस्त")) -> "proto_ors"
        MultilingualQueryNormalizer.hasPositiveOccurrence(raw, FEVER_TERMS + listOf("malaria", "rdt")) -> "proto_fever"
        else -> null
    }

    private fun emptyPrompt(lang: String) = when (lang) {
        "te" -> "దయచేసి మీ ప్రశ్నను నమోదు చేయండి."
        "hi" -> "कृपया अपना प्रश्न लिखें।"
        else -> "Please enter your question."
    }

    private fun emergencySummary(lang: String, ruleId: String) = when (lang) {
        "te" -> "తక్షణ PHC / FRU అత్యవసర రెఫరల్ అవసరం ($ruleId)"
        "hi" -> "तुरंत PHC / FRU आपातकालीन रेफ़रल आवश्यक ($ruleId)"
        else -> "Immediate PHC / FRU Emergency Referral Required ($ruleId)"
    }

    // Only what ESC-1.1 and ESC-1.3 say. No positioning or other first aid that the supplied protocols do not give.
    private fun emergencyInstruction(lang: String) = when (lang) {
        "te" -> "వెంటనే 108 కు కాల్ చేయండి (గర్భిణులకు, అనారోగ్యంగా ఉన్న పసిపిల్లలకు 102 ఉచితం). సహాయం చేయగల దగ్గరి PHC, CHC, FRU లేదా ఆసుపత్రికి తీసుకెళ్ళండి. స్పృహ లేనివారికి లేదా ఫిట్స్ వస్తున్నవారికి నోటి ద్వారా ఏమీ ఇవ్వకండి. దిగువన రెఫరల్ నమోదు చేయండి. (ESC-1.1, ESC-1.3)"
        "hi" -> "तुरंत 108 पर कॉल करें (गर्भवती महिलाओं और बीमार शिशुओं के लिए 102 मुफ़्त है)। सबसे पास के PHC, CHC, FRU या अस्पताल ले जाएँ जो मदद कर सके। जो बेहोश हो या जिसे दौरे पड़ रहे हों, उसे मुँह से कुछ न दें। नीचे रेफ़रल दर्ज करें। (ESC-1.1, ESC-1.3)"
        else -> "Call 108 immediately (102 is free for pregnant women and sick infants). Take the person to the nearest PHC, CHC, FRU or hospital that can help. Give nothing by mouth to anyone who is unconscious or having fits. Use Log Referral below. (ESC-1.1, ESC-1.3)"
    }

    private fun clarificationPrompt(lang: String) = when (lang) {
        "te" -> "తక్షణ ప్రమాద సంకేతాలు ఏవైనా ఉన్నాయా? అనిశ్చితి ఉంటే వెంటనే ANM / PHC వైద్య అధికారిని సంప్రదించండి:"
        "hi" -> "क्या कोई खतरे का लक्षण मौजूद है? संदेह होने पर तुरंत ANM / PHC डॉक्टर से जांच कराएं:"
        else -> "Could you clarify whether any urgent danger signs are present? If uncertain, arrange prompt ANM or PHC Medical Officer assessment:"
    }

    private fun clarificationOptions(lang: String): List<String> = when (lang) {
        "te" -> listOf("రక్తస్రావం లేదా ఫిట్స్ ఉన్నాయి", "శ్వాస కష్టం లేదా పాలు తాగడం లేదు", "జ్వరం 3 రోజులకు మించి ఉంది")
        "hi" -> listOf("खून बह रहा है या दौरे आए हैं", "सांस लेने में तकलीफ या दूध नहीं पी रहा", "3 दिन से अधिक बुखार है")
        else -> listOf("Heavy bleeding or convulsions present", "Trouble breathing or unable to feed", "High fever over 3 days or stiff neck")
    }

    private fun insufficientEvidenceReason(lang: String, isDose: Boolean) = when (lang) {
        "te" -> if (isDose) {
            "మందుల మోతాదు మరియు ప్రిస్క్రిప్షన్ సలహా ఈ అసిస్టెంట్‌లో నిలిపివేయబడింది. దయచేసి PHC వైద్య అధికారిని సంప్రదించండి."
        } else {
            "ధృవీకరించబడిన పూర్తి ప్రోటోకాల్ RAG డాక్యుమెంట్లు ఇంకా లోడ్ కాలేదు. వైద్య నిర్ధారణ ఇవ్వడం సురక్షితం కాదు."
        }
        "hi" -> if (isDose) {
            "इस सहायक में दवा की खुराक और नुस्खे की सलाह बंद है। कृपया PHC डॉक्टर से संपर्क करें।"
        } else {
            "सत्यापित पूर्ण प्रोटोकॉल RAG दस्तावेज़ अभी लोड नहीं हैं। इस स्थिति में चिकित्सकीय सलाह देना सुरक्षित नहीं है।"
        }
        else -> if (isDose) {
            "Medication dosing and prescription recommendations are disabled in this offline assistant. Please consult your PHC Medical Officer."
        } else {
            "Verified clinical protocol RAG documents are unavailable or insufficient for this clinical query. Unverified medical advice or medication dosing is disabled."
        }
    }

    private fun diagnosisRefusalReason(lang: String) = when (lang) {
        "te" -> "ఈ అసిస్టెంట్ వ్యాధి నిర్ధారణ చేయదు. దయచేసి PHC వైద్య అధికారిని సంప్రదించండి."
        "hi" -> "यह सहायक बीमारी की पहचान नहीं करता। कृपया PHC डॉक्टर से संपर्क करें।"
        else -> "This assistant does not diagnose illness. Please consult your PHC Medical Officer."
    }

    private fun insufficientEvidenceGuidance(lang: String) = when (lang) {
        "te" -> "దయచేసి ఆఫ్‌లైన్ ప్రోటోకాల్ లైబ్రరీని చూడండి లేదా మీ PHC వైద్య అధికారిని సంప్రదించండి."
        "hi" -> "कृपया ऑफ़लाइन प्रोटोकॉल लाइब्रेरी देखें या अपने PHC डॉक्टर से परामर्श लें।"
        else -> "Please open the offline Protocol Library or consult your PHC Medical Officer / doctor."
    }

    companion object {
        private val EXPLICIT_DOSE_UNIT_REGEX = Regex(
            """\b\d+(?:\.\d+)?\s*(?:mg|mcg|ml|iu|tablets?|tabs?|capsules?|drops?|syrup)\b""",
            RegexOption.IGNORE_CASE
        )

        private val GENERAL_ACUTE_SIGNS = listOf(
            "unconscious", "not breathing", "stopped breathing", "gasping", "chest pain",
            "difficulty breathing", "severe breathlessness", "cant breathe", "can't breathe",
            "breathlessness at rest", "call 108", "critical emergency", "unresponsive",
            "అపస్మారక", "శ్వాస ఆడటం లేదు", "spruha ledu", "shwasa",
            "jerking", "jhatke", "झटके",
            "not able to wake", "unable to wake", "cant wake", "can't wake", "cannot wake",
            "కళ్ళు తిరిగి పడిపో", "చక్కర్ ఖాకర్", "चक्कर खाकर गिर", "chakkar kha ke gir",
            "oopiri teesukoleka", "oopiri adadam ledu", "ఊపిరి తీసుకోలేక", "ఊపిరి ఆడటం లేదు", "ఊపిరి ఆడట్లేదు",
            "बेहोश", "सांस नहीं", "behosh", "saans nahi",
            "seizure", "convulsion",
            "not waking", "not waking up", "does not wake", "cannot be woken", "not responding",
            "not able to breathe", "unable to breathe", "cannot breathe", "difficulty in breathing",
            "trouble breathing", "struggling to breathe", "saans lene mein takleef", "hosh mein nahi",
            "होश में नहीं", "सांस लेने में तकलीफ",
            "స్పృహ లేదు", "స్పృహ తప్పి", "శ్వాస తీసుకోవడం కష్ట", "spruha tappi",
            "collapsed", "does not respond", "होश नहीं", "శరీరం అంతా కొట్టుకుంటో"
        )

        private val OBSTETRIC_RED_FLAGS = listOf(
            "vaginal bleeding", "heavy bleeding", "bleeding", "hemorrhage", "haemorrhage",
            "convulsion", "convulsions", "seizure", "seizures", "fits", "eclampsia", "eclamptic",
            "foul smelling discharge", "foul-smelling discharge", "preterm labour", "preterm labor",
            "రక్తస్రావం", "ఫిట్స్", "మూర్ఛ", "raktasravam", "raktham", "murcha",
            "रक्तस्राव", "खून बह", "दौरे", "khoon beh", "daure",
            "losing blood", "losing a lot of blood", "lot of blood", "blood loss",
            "blood is coming", "blood coming", "soaked with blood", "soaked in blood",
            "blood running down", "blood is running", "blood is not stopping", "blood not stopping",
            "cloth after cloth", "soaking cloths", "soaking pads", "had a fit", "having a fit", "has a fit"
        )

        private val SEVERE_HEADACHE_OR_VISION = listOf(
            "severe headache", "high bp", "bp high", "तेज सिरदर्द", "तेज सिर दर्द", "తీవ్రమైన తలనొప్పి"
        )

        private val VISION_DISTURBANCE = listOf(
            "blurred vision", "blurry vision", "vision problem", "blurring", "dhundhla", "dhundla",
            "धुंधला", "धुंधली", "చూపు మసక", "మసకగా"
        )

        private val HEADACHE_TERMS = listOf(
            "headache", "head ache", "sir dard", "sar dard", "सिरदर्द", "सिर दर्द", "తలనొప్పి", "talanoppi"
        )

        private val MALE_SUBJECT_TERMS = listOf(
            "he", "him", "man", "boy", "father", "grandfather", "uncle", "husband"
        )

        private val MOTHER_SUBJECT_TERMS = listOf(
            "she", "her", "woman", "mother", "wife", "amma", "mata", "maa", "తల్లి", "मां", "माँ"
        )

        private val REDUCED_FOETAL_TERMS = listOf(
            "reduced foetal movement", "reduced fetal movement", "absent foetal movement",
            "absent fetal movement", "no fetal movement", "baby not moving",
            "बच्चा हिल नहीं", "बच्चा नहीं हिल", "baccha hil nahi", "బిడ్డ కదలడం లేదు", "బిడ్డ కదలట్లేదు"
        )

        private val NEWBORN_RED_FLAGS = listOf(
            "unable to feed", "not feeding", "poor feeding", "chest indrawing", "fast breathing",
            "blue lips", "cyanosis", "hypothermia", "baby cold", "grunting",
            "turned blue", "lips are blue", "blue around the lips", "నీలం రంగులోకి మారి", "నీలంగా మారి",
            "cold to touch", "not taking breast", "not taking the breast",
            "body is cold", "gone cold", "turned cold", "शरीर ठंडा", "ठंडा पड", "శరీరం చల్లబడ",
            "పాలు పట్టడం లేదు", "పాలు పట్టట్లేదు", "paalu pattadam ledu", "paalu pattatledu",
            "yellow palms", "yellow soles",
            "పాలు తాగడం లేదు", "paalu tagadam ledu", "दूध नहीं पी", "doodh nahi",
            "not taking milk", "not drinking milk", "not taking feed", "not taking feeds",
            "stopped feeding", "stopped drinking", "refusing feed", "refusing feeds", "refuses to feed",
            "breathing very fast", "breathing fast", "breathing too fast", "rapid breathing",
            "పాలు తాగట్లేదు", "paalu taagatledu", "paalu tagatledu", "paalu taagadam ledu",
            "body is very cold", "feeding cheyyatledu", "feeding cheyatledu", "will not suckle", "wont suckle",
            "won't suckle", "not suckling", "is limp", "gone limp", "floppy", "hardly moving"
        )

        private val POOR_FEED_OR_CORD_INF = listOf(
            "lethargic", "lethargy", "pus in cord", "umbilical bleeding", "umbilical redness",
            "not sucking", "unable to eat", "unable to drink",
            "will not suck", "wont suck", "won't suck", "not able to suck", "unable to suck", "cannot suck"
        )

        private val DEHYDRATION_RED_FLAGS = listOf(
            "sunken eyes", "eyes are sunken", "eyes look sunken", "blood in stool", "unable to drink", "cannot drink",
            "cant drink", "can't drink", "skin pinch goes back slowly",
            "skin pinch very slowly", "severe dehydration", "कुछ नहीं पी", "कुछ भी नहीं पी", "ఏమీ తాగడం లేదు"
        )

        private val FEVER_TERMS = listOf(
            "fever", "pyrexia", "jwaram", "jwara", "bukhar", "జ్వరం", "बुखार"
        )

        private val FEVER_DANGER_COMBOS = listOf(
            "stiff neck", "petechial rash", "persistent vomiting", "altered sensorium",
            "3 days", "three days", "chills"
        )

        private val UNLISTED_URINE = Regex(
            """\b(?:not|no|hasn'?t|has not|didn'?t|isn'?t|stopped)\s+(?:been\s+)?""" +
                """(?:pass(?:ed|ing)?|mak(?:e|ing)|made)\s+(?:any\s+|much\s+)?urine\b""" +
                """|\b(?:no|less|little|reduced|decreased)\s+urine\b(?!\s+(?:test|sample|infection|problem))""" +
                """|\burine\s+(?:has\s+|is\s+)?(?:not\s+(?:come|coming|passed|passing)|stopped|reduced|decreased)\b""" +
                """|\b(?:peshab|pesab|peeshab)\s+(?:bahut\s+)?(?:nahi|nahin|band|kam)\b""" +
                """|पेशाब\s+(?:बहुत\s+)?(?:नहीं|नही|बंद|कम)""" +
                """|\b(?:mutram|mootram)\s+(?:\p{L}+\s+)?(?:ledu|ravatledu|povatledu|poyatledu|thakkuva|takkuva)\b""" +
                """|మూత్రం\s+(?:\S+\s+)?(?:లేదు|రావట్లేదు|పోయట్లేదు|పోవట్లేదు|తక్కువ)"""
        )

        private val UNLISTED_WATERS = Regex(
            """\bwaters?\s+(?:has\s+|have\s+|had\s+)?(?:broke|broken)\b""" +
                """|\bwater\s*bag\s+(?:has\s+)?(?:burst|broke|broken|ruptured|leaking)\b|\bbag of waters?\b""" +
                """|\bleaking\s+(?:fluid|water)\b|\bmeconium\b|\bgreen(?:ish)?\s+(?:fluid|water|liquor|discharge)\b""" +
                """|\b(?:pani|paani)\s+(?:ki\s+thaili\s+)?(?:phat|toot|tut|chhoot|chut)""" +
                """|\bhar[ae]\s+(?:pani|paani)\b|पानी\s+(?:की\s+थैली\s+)?(?:फट|टूट|छूट)|हरा\s+पानी""" +
                """|\bummaneer|ఉమ్మనీ|ఆకుపచ్చ\s*(?:ద్రవ|నీర|నీళ)"""
        )

        private val STIFFNESS_TERMS = listOf(
            "akdan", "akadan", "akdaan", "akad gaya", "akad gayi", "अकडन", "अकड गया", "अकड गई",
            "body stiff", "stiff body", "body is stiff", "went stiff", "gone stiff", "stiffness",
            "bigusuku", "bigusukupoyindi", "బిగుసు"
        )

        /** Stiff knees or a stiff back are not what the stiffness question is about. */
        private val JOINT_TERMS = listOf(
            "knee", "knees", "joint", "joints", "back", "shoulder", "ghutna", "ghutne", "ghutno", "kamar",
            "jodon", "घुटन", "कमर", "जोड", "మోకాళ్ళ", "నడుము", "కీళ్ళ"
        )

        private val STANDALONE_NEURO_FEVER_RED_FLAGS = listOf(
            "petechial rash", "stiff neck", "altered sensorium",
            "neck stiffness", "neck is stiff", "gardan akad", "गर्दन अकड", "మెడ బిగుసు"
        )

        private val MALNUTRITION_TERMS = listOf(
            "malnutrition", "malnourished", "muac", "sam", "mam", "wasting", "stunting",
            "kuposhan", "పౌష్టికాహారం", "పోషణ", "कुपोषण"
        )

        private val OEDEMA_TERMS = listOf(
            "bilateral oedema", "bilateral edema", "pedal oedema", "pedal edema",
            "both feet swollen", "swelling of both feet", "feet swollen", "swelling in feet",
            "పాదాల వాపు", "पैरों में सूजन"
        )

        private val CHRONIC_DISEASE_TERMS = listOf(
            "hypertension", "bp", "blood pressure", "diabetes", "diabetic", "sugar",
            "insulin", "rakthapotu", "raktachaap", "madhumeha",
            "రక్తపోటు", "మధుమేహం", "रक्तचाप", "मधुमेह", "शुगर"
        )

        private val CHRONIC_ACUTE_SIGNS = listOf(
            "chest pain", "chest tightness", "crushing pain", "stroke", "paralysis",
            "slurred speech", "facial droop", "one side weak",
            "lakwa", "pakshavatam", "seene mein dard", "chhati mein dard",
            "ఛాతీ నొప్పి", "పక్షవాతం", "सीने में दर्द", "लकवा"
        )

        private val AMBIGUOUS_DISTRESS_TERMS = listOf(
            "unwell", "sick", "not well", "problem", "dizzy", "pain", "something wrong",
            "weak", "tired", "swelling", "pale", "vomiting",
            "బాగాలేదు", "నొప్పి", "నీరసం", "तबीयत खराब", "दर्द", "कमजोरी", "चक्कर"
        )

        private val UNCERTAINTY_TERMS = listOf(
            "unsure", "not sure", "uncertain", "maybe", "confused", "worried",
            "what to do", "serious or not"
        )

        private val SUBJECT_PERSON_TERMS = listOf(
            "mother", "woman", "patient", "child", "kid", "toddler", "elder", "elderly",
            "man", "father", "amma", "mata", "maa",
            "తల్లి", "రోగి", "పిల్ల", "मां", "माँ", "मरीज"
        )

        /** Naming any of these asks for medication advice, which the app never gives. */
        private val DRUG_NAMES = listOf(
            "paracetamol", "crocin", "dolo", "calpol", "combiflam", "metacin", "meftal", "ibuprofen",
            "aspirin", "amoxicillin", "azithromycin", "cotrimoxazole", "ciprofloxacin", "metronidazole",
            "doxycycline", "antibiotic", "albendazole", "chloroquine", "primaquine", "artemisinin",
            "metformin", "amlodipine", "atenolol", "insulin", "oxytocin", "misoprostol", "పారాసిటమాల్",
            "पैरासिटामोल", "एंटीबायोटिक", "एन्टीबायोटिक", "యాంటీబయాటిక్", "अमोक्सिसिलिन", "అమాక్సిసిలిన్",
            "आइबुप्रोफेन", "ఐబుప్రోఫెన్", "क्रोसिन", "క్రోసిన్", "मेटफॉर्मिन", "మెట్‌ఫార్మిన్", "इंसुलिन",
            "ఇన్సులిన్"
        )

        private val VACCINE_TERMS = listOf(
            "vaccine", "pentavalent", "bcg", "opv", "ipv", "td", "rotavirus", "mr", "dpt", "pcv",
            "टीका", "टीके", "టీకా"
        )

        private val TIMING_TERMS = listOf(
            "when", "schedule", "due", "next", "date", "kab", "eppudu", "कब", "ఎప్పుడు"
        )

        private val AMOUNT_TERMS = listOf(
            "how much", "how many", "ml", "mg", "mcg", "units", "amount", "quantity", "kitna", "kitni",
            "entha", "कितना", "कितनी", "ఎంత"
        )

        private val UNNAMED_ILLNESS_TERMS = listOf(
            "what disease", "which disease is this", "what illness", "which illness",
            "kya bimari", "kaunsi bimari", "konsi bimari", "em jabbu", "ye jabbu",
            "कौन सी बीमारी", "कौन सा रोग", "क्या बीमारी", "ఏ జబ్బు", "ఏ వ్యాధి"
        )

        private const val DISEASE_NAMES = "(?:malaria|dengue|typhoid|diabetes|sugar|tb|tuberculosis|covid|" +
            "pneumonia|jaundice|anaemia|anemia|hypertension|cancer|chikungunya|cholera|measles|hiv|" +
            "मलेरिया|डेंगू|टाइफाइड|मधुमेह|शुगर|टीबी|निमोनिया|पीलिया|" +
            "మలేరియా|డెంగ్యూ|టైఫాయిడ్|మధుమేహం|క్షయ|న్యుమోనియా)"

        private val DIAGNOSIS_QUESTION_REGEXES = listOf(
            // "is this malaria", "does she have diabetes", "kya isko typhoid"
            Regex(
                """\b(?:is\s+(?:this|it)|does\s+(?:she|he|the\s+(?:child|baby|patient)|my\s+\w+)\s+have|""" +
                    """do\s+(?:they|i)\s+have|has\s+(?:she|he)\s+got|kya\s+(?:isko|ise|usko|use|unko|inko|mujhe))""" +
                    """\s+(?:(?:a|an|the|case\s+of)\s+)?""" + DISEASE_NAMES + """(?![\p{L}\p{M}\p{N}])"""
            ),
            Regex("""\bconfirm\s+(?:for\s+me\s+)?(?:that\s+)?(?:this|it|she|he)\s+(?:is|has)\s+(?:(?:a|an|the)\s+)?""" + DISEASE_NAMES),
            Regex("""क्या\s+(?:इसे|इसको|उसे|उसको|यह|ये)\s+""" + DISEASE_NAMES),
            Regex("""ఇది\s+""" + DISEASE_NAMES),
            Regex(DISEASE_NAMES + """\s*ఉందా""")
        )

        private val FEVER_DURATION_REGEX = Regex(
            """(?<![\p{L}\p{N}])(\d{1,2}|three|four|five|six|seven|teen|char|paanch|तीन|चार|पांच|మూడు|నాలుగు|ఐదు)""" +
                """\s*(?:days?|dino?|दिनों|दिन|రోజు|roju)"""
        )

        private val NUMBER_WORDS = mapOf(
            "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "teen" to 3, "char" to 4,
            "paanch" to 5, "तीन" to 3, "चार" to 4, "पांच" to 5, "మూడు" to 3, "నాలుగు" to 4, "ఐదు" to 5
        )

        private val DOSAGE_OR_RX_TERMS = listOf(
            "dose", "dosage", "dosing", "mg", "mcg", "ml", "tablet", "tablets", "pill", "pills",
            "capsule", "syrup", "injection", "medicine", "medication",
            "prescribe", "prescription", "diagnose", "diagnosis", "cure", "remedy",
            "మందు", "మందులు", "మాత్ర", "మాత్రలు", "డోసు", "మోతాదు", "mandu", "mandulu", "matra",
            "दवा", "दवाई", "गोली", "खुराक", "इलाज", "dawa", "dawai", "goli", "khurak", "ilaj",
            "टैबलेट", "टेबलेट", "इंजेक्शन", "सिरप", "టాబ్లెట్", "ఇంజెక్షన్", "సిరప్"
        )

        private val CLINICAL_CARE_TERMS = listOf(
            "malnutrition", "muac", "hypertension", "diabetes", "insulin", "bp", "sugar",
            "symptom", "symptoms", "pregnant", "pregnancy", "anc", "hbnc", "postnatal",
            "newborn", "infant", "diarrhoea", "diarrhea", "ors", "zinc", "vaccine", "immunisation",
            "immunization", "fever", "malaria", "rdt", "jaundice", "anemia", "anaemia",
            "kuposhan", "madhumeha", "rakthapotu", "గర్భిణి", "నవజాత", "టీకా", "అతిసారం",
            "गर्भ", "बुखार", "दस्त", "टीका"
        )

        private val APP_UI_HINTS = listOf(
            "screen", "tab", "button", "menu", "app", "dashboard", "settings", "language",
            "navigation", "how to use", "where can i", "where is", "where do i", "open", "demo", "sms queue",
            "యాప్", "యాప్‌లో", "స్క్రీన్", "ఎక్కడ", "బటన్", "భాష", "ట్యాబ్", "సెట్టింగులు",
            "eppudu", "ekkada", "ela", "cheyali",
            "ऐप", "कहां", "कहाँ", "कैसे", "बटन", "भाषा", "स्क्रीन", "kahan", "kaise", "dekhein", "app lo", "app me", "app mein"
        )
    }
}
