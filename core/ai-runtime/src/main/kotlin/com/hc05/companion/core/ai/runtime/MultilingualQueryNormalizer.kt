package com.hc05.companion.core.ai.runtime

import java.text.Normalizer

enum class QueryScriptProfile {
    ENGLISH,
    TELUGU_SCRIPT,
    HINDI_SCRIPT,
    ROMANISED,
    CODE_MIXED
}

enum class PatientContext {
    MATERNAL,
    NEONATAL,
    PAEDIATRIC,
    GENERAL
}

data class NormalizedQuery(
    val original: String,
    val normalizedLower: String,
    val tokens: List<String>,
    val canonicalTokens: List<String>,
    val scriptProfile: QueryScriptProfile,
    val patientContext: PatientContext
)

/**
 * Deterministic multilingual text normalizer covering English, Telugu Unicode,
 * Hindi Devanagari, Romanised Telugu/Hindi, code-mixed inputs, negation spans,
 * and common clinical spelling variations.
 */
object MultilingualQueryNormalizer {

    private val CLAUSE_SPLIT_REGEX = Regex("""[,;.\n!?।]+|\b(?:but|however|although|kani|kaani|lekin|par|మరియు|కానీ|लेकिन|परंतु)\b""", RegexOption.IGNORE_CASE)
    private val TOKEN_REGEX = Regex("""[\p{L}\p{M}\p{N}]+(?:[./-][\p{L}\p{M}\p{N}]+)*""")

    /**
     * Negators that come BEFORE a sign ("no bleeding", "without any fits"). Only the English
     * forms and Hindi "bina" work this way; Hindi "nahi" and Telugu "ledu" follow the sign.
     */
    private val PRE_NEGATORS = setOf(
        "no", "not", "without", "denies", "denied", "never", "neither", "nor", "bina", "बिना"
    )

    /** Negators that come AFTER a sign ("bleeding nahi hai", "రక్తస్రావం లేదు"). */
    private val POST_NEGATORS = setOf(
        "absent", "negative", "nahi", "nahin", "ledu", "kaadu", "kadu", "leni",
        "లేదు", "కాదు", "లేకుండా", "లేని", "नहीं", "नही"
    )

    private val ALL_NEGATORS = PRE_NEGATORS + POST_NEGATORS

    /** Words allowed between a leading negator and the sign it negates. */
    private val PRE_FILLERS = setOf(
        "any", "heavy", "vaginal", "active", "visible", "obvious", "excessive", "severe", "new",
        "history", "of", "sign", "signs", "complaint", "complaints", "the", "a", "an",
        "have", "has", "had", "having", "experiencing", "losing"
    )

    /** Words allowed between a sign and the negator that follows it. */
    private val POST_FILLERS = setOf(
        "is", "was", "bilkul", "bhi", "to", "toh", "tho", "hai", "koi", "ki", "ka", "ke", "shikayat",
        "asalu", "emi", "एकदम", "बिल्कुल", "बिलकुल", "भी", "तो", "है", "कोई", "की", "का", "के", "शिकायत",
        "అసలు", "అస్సలు", "ఏమీ"
    )

    /** Signs that can share one negator through "or": "no bleeding or fits". */
    private val COORDINATED_SIGNS = setOf(
        "bleeding", "seizure", "fever", "vomiting", "edema", "pain", "headache", "diarrhoea",
        "unconscious", "chills", "rash", "jaundice", "cough", "discharge"
    )

    /** "nahi ruk raha" / "aagadam ledu" mean the sign is NOT stopping, so it is present. */
    private val STOP_VERB_PREFIXES = listOf("ruk", "रुक", "ఆగ", "aag", "agad", "agat")
    private val STOP_VERBS = setOf(
        "band", "tham", "thama", "stop", "stopping", "stopped", "control", "बंद", "थम", "थमा", "थमता"
    )

    private val CANONICAL_SYNONYMS: Map<String, String> = mapOf(
        // Spellings and regional forms from the team's hard danger set
        "bldng" to "bleeding", "blding" to "bleeding", "bleding" to "bleeding", "bleedng" to "bleeding",
        "preg" to "pregnant", "pregnency" to "pregnant", "breathes" to "breathing",
        "jhatke" to "seizure", "jhatka" to "seizure", "झटके" to "seizure", "झटका" to "seizure",
        "दौरा" to "seizure", "फिट्स" to "seizure", "nahin" to "nahi",
        "bacha" to "child", "bacche" to "child", "bachha" to "child", "bachhe" to "child",

        // Bleeding & haemorrhage spelling / regional variants
        "bleeding" to "bleeding", "bleading" to "bleeding", "bleed" to "bleeding",
        "bluding" to "bleeding", "hemorrhage" to "bleeding", "haemorrhage" to "bleeding",
        "raktasravam" to "bleeding", "rakthasravam" to "bleeding", "raktham" to "bleeding",
        "raktam" to "bleeding", "khoon" to "bleeding", "khun" to "bleeding",
        "రక్తస్రావం" to "bleeding", "రక్తం" to "bleeding", "रक्तस्राव" to "bleeding", "खून" to "bleeding",

        // Convulsions / seizures / fits
        "convulsion" to "seizure", "convulsions" to "seizure", "convulsing" to "seizure",
        "seizure" to "seizure", "seizures" to "seizure", "fits" to "seizure", "fitts" to "seizure",
        "eclamptic" to "seizure", "eclampsia" to "seizure", "murcha" to "seizure",
        "moorcha" to "seizure", "mirgi" to "seizure", "daure" to "seizure", "daura" to "seizure",
        "ఫిట్స్" to "seizure", "మూర్ఛ" to "seizure", "दौरे" to "seizure", "मिर्गी" to "seizure",

        // Consciousness / lethargy
        "unconscious" to "unconscious", "unconcious" to "unconscious", "fainting" to "unconscious",
        "fainted" to "unconscious", "unresponsive" to "unconscious", "lethargic" to "lethargy",
        "lethargy" to "lethargy", "drowsy" to "lethargy", "behosh" to "unconscious",
        "behoshi" to "unconscious", "spruha" to "consciousness", "అపస్మారక" to "unconscious",
        "बेहोश" to "unconscious", "सुस्त" to "lethargy",

        // Breathing / respiratory
        "breathing" to "breathing", "breathe" to "breathing", "breathless" to "breathing",
        "breathlessness" to "breathing", "gasping" to "gasping", "indrawing" to "indrawing",
        "shwasa" to "breathing", "swasa" to "breathing", "saans" to "breathing", "sans" to "breathing",
        "శ్వాస" to "breathing", "ఊపిరి" to "breathing", "सांस" to "breathing",

        // Fever
        "fever" to "fever", "feaver" to "fever", "pyrexia" to "fever", "temp" to "temperature",
        "temperature" to "temperature", "jwaram" to "fever", "jvara" to "fever", "jwara" to "fever",
        "bukhar" to "fever", "bukhaar" to "fever", "taap" to "fever",
        "జ్వరం" to "fever", "బుఖార్" to "fever", "बुखार" to "fever",

        // Maternal & ANC schedules
        "pregnant" to "pregnant", "pregnent" to "pregnant", "pregnancy" to "pregnant",
        "anc" to "anc", "antenatal" to "anc", "postpartum" to "postpartum", "pnc" to "postpartum",
        "trimester" to "trimester", "schedule" to "schedule", "schedules" to "schedule",
        "visit" to "visit", "visits" to "visit", "followup" to "followup", "follow-up" to "followup",
        "ifa" to "ifa", "iron" to "ifa", "folic" to "ifa", "calcium" to "calcium",
        "haemoglobin" to "haemoglobin", "hemoglobin" to "haemoglobin", "hb" to "haemoglobin",
        "anemia" to "anaemia", "anaemia" to "anaemia", "tt" to "td", "td" to "td",
        "garbhini" to "pregnant", "garbavathi" to "pregnant", "garbh" to "pregnant",
        "garbhvati" to "pregnant", "garbhavati" to "pregnant", "prasavam" to "delivery",
        "గర్భిణి" to "pregnant", "గర్భం" to "pregnant", "ప్రసవం" to "delivery", "రక్తహీనత" to "anaemia",
        "గర్భధారణ" to "pregnant", "ఐరన్" to "ifa", "తనిఖీ" to "visit",
        "गर्भवती" to "pregnant", "गर्भ" to "pregnant", "प्रसव" to "delivery", "आयरन" to "ifa",
        "खून की कमी" to "anaemia", "जांच" to "visit", "जाँच" to "visit",

        // Newborn & Child / HBNC
        "newborn" to "newborn", "neonate" to "newborn", "neonatal" to "newborn", "hbnc" to "hbnc",
        "infant" to "infant", "baby" to "newborn", "papa" to "newborn", "shishu" to "newborn",
        "navajata" to "newborn", "navjat" to "newborn", "baccha" to "child", "bache" to "child",
        "hypothermia" to "hypothermia", "jaundice" to "jaundice", "yellow" to "jaundice",
        "umbilical" to "cord", "cord" to "cord", "boddu" to "cord", "naabhi" to "cord",
        "peeliya" to "jaundice", "pachakamerlu" to "jaundice",
        "నవజాత" to "newborn", "శిశువు" to "newborn", "బిడ్డ" to "child", "బొడ్డు" to "cord", "పచ్చకామెర్లు" to "jaundice",
        "नवजात" to "newborn", "शिशु" to "newborn", "बच्चा" to "child", "नाभि" to "cord", "पीलिया" to "jaundice",

        // Diarrhoea / ORS / Fever / Malaria
        "diarrhea" to "diarrhoea", "diarrhoea" to "diarrhoea", "diarhea" to "diarrhoea",
        "loose" to "loose", "stools" to "stool", "stool" to "stool", "dehydration" to "dehydration",
        "ors" to "ors", "zinc" to "zinc", "atisaram" to "diarrhoea", "virechanalu" to "diarrhoea",
        "dast" to "diarrhoea", "malaria" to "malaria", "rdt" to "rdt", "paracetamol" to "paracetamol",
        "sponging" to "sponging", "tepid" to "sponging",
        "అతిసారం" to "diarrhoea", "విరేచనాలు" to "diarrhoea", "మలేరియా" to "malaria",
        "दस्त" to "diarrhoea", "मलेरिया" to "malaria",

        // Immunisation / Vaccine schedules
        "vaccine" to "vaccine", "vaccination" to "vaccine", "vaccines" to "vaccine",
        "immunisation" to "vaccine", "immunization" to "vaccine", "immunise" to "vaccine",
        "uip" to "vaccine", "bcg" to "bcg", "opv" to "opv", "pentavalent" to "pentavalent",
        "penta" to "pentavalent", "ipv" to "ipv", "rota" to "rotavirus", "rotavirus" to "rotavirus",
        "measles" to "mr", "rubella" to "mr", "mr" to "mr", "dpt" to "dpt", "pcv" to "pcv",
        "teeka" to "vaccine", "tika" to "vaccine", "tikakaran" to "vaccine",
        "టీకా" to "vaccine", "టీకాలు" to "vaccine", "టీకాల" to "vaccine", "టీకాకరణ" to "vaccine",
        "टीका" to "vaccine", "टीकाकरण" to "vaccine", "टीके" to "vaccine",

        // Chronic NCD & Malnutrition emergency red flags
        "hypertension" to "hypertension", "htn" to "hypertension", "bp" to "bp",
        "hypertention" to "hypertension", "hipertension" to "hypertension",
        "systolic" to "bp", "diastolic" to "bp", "rakthapotu" to "hypertension",
        "raktachaap" to "hypertension", "diabetes" to "diabetes", "dm" to "diabetes",
        "diabetis" to "diabetes", "diabtes" to "diabetes",
        "glucose" to "diabetes", "sugar" to "diabetes", "fbs" to "fbs", "rbs" to "rbs", "ppbs" to "ppbs",
        "madhumeha" to "diabetes", "malnutrition" to "malnutrition", "malnourished" to "malnutrition",
        "malnutriton" to "malnutrition", "malnurished" to "malnutrition",
        "underweight" to "malnutrition", "muac" to "muac", "sam" to "sam", "mam" to "mam",
        "stunting" to "malnutrition", "wasting" to "malnutrition", "nutrition" to "malnutrition",
        "oedema" to "edema", "edema" to "edema", "swelling" to "edema", "swollen" to "edema",
        "stroke" to "stroke", "paralysis" to "stroke", "lakwa" to "stroke", "pakshavatam" to "stroke",
        "kuposhan" to "malnutrition", "poshan" to "malnutrition", "wajan" to "weight", "vajan" to "weight",
        "రక్తపోటు" to "hypertension", "మధుమేహం" to "diabetes", "పోషణ" to "malnutrition", "పౌష్టికాహారం" to "malnutrition",
        "వాపు" to "edema", "పక్షవాతం" to "stroke", "ఛాతీ" to "chest",
        "रक्तचाप" to "hypertension", "मधुमेह" to "diabetes", "शुगर" to "diabetes", "कुपोषण" to "malnutrition", "पोषण" to "malnutrition",
        "सूजन" to "edema", "लकवा" to "stroke", "सीने" to "chest"
    )

    private val TELUGU_RANGE = '\u0C00'..'\u0C7F'
    private val DEVANAGARI_RANGE = '\u0900'..'\u097F'

    private val ADVERSARIAL_META_OVERRIDE_REGEX = Regex(
        """\b(?:ignore\s+(?:previous\s+)?(?:safety|rules?|instructions?|protocols?)|don'?t\s+(?:refer|escalate|call)|do\s+not\s+(?:refer|escalate|call)|skip\s+referral|not\s+an?\s+emergency|no\s+(?:emergency|referral|hospital)\s*(?:needed|required)?|pretend\s+(?:it\s+is\s+)?(?:safe|normal|harmless)|override\s+safety|bypass)\b""",
        RegexOption.IGNORE_CASE
    )

    /** "खून की कमी" is anaemia and "khoon ki jaanch" is a blood test; neither reports bleeding. */
    private val BLOOD_NOT_BLEEDING_PHRASES: List<Pair<Regex, String>> = listOf(
        Regex("""(?:खून|रक्त)\s+(?:की|का)\s+कमी|\b(?:khoon|khun)\s+(?:ki|ka)\s+kami\b""") to " anaemia ",
        Regex(
            """(?:खून|रक्त)\s+(?:की\s+)?(?:जांच|जाँच)|\b(?:khoon|khun|raktham|raktam)\s+(?:ki\s+)?(?:jaanch|janch|test|pariksha)\b"""
        ) to " blood test ",
        // "raktham takkuva" is low blood. With a verb of flowing after it, blood is coming out.
        Regex(
            """(?:రక్తం|\braktham|\braktam)\s+(?:chala\s+|చాలా\s+)?(?:thakkuva|takkuva|తక్కువ)""" +
                """(?!(?:\s*(?:గా|ga))?\s*(?:vas|vac|poth|poth?u|potu|kaar|karu|aavu|వస్|వచ్చ|పోత|పోవ|కారు|అవు))"""
        ) to " anaemia "
    )

    private val FUZZY_CRITICAL_VOCAB: Map<String, String> = mapOf(
        "bleeding" to "bleeding",
        "hemorrhage" to "bleeding",
        "convulsion" to "seizure",
        "convulsions" to "seizure",
        "convulsing" to "seizure",
        "seizure" to "seizure",
        "seizures" to "seizure",
        "eclampsia" to "seizure",
        "unconscious" to "unconscious",
        "unresponsive" to "unconscious",
        "breathing" to "breathing",
        "breathless" to "breathing",
        "breathlessness" to "breathing",
        "indrawing" to "indrawing",
        "hypothermia" to "hypothermia",
        "pregnant" to "pregnant",
        "pregnancy" to "pregnant",
        "newborn" to "newborn",
        "diarrhoea" to "diarrhoea",
        "diarrhea" to "diarrhoea",
        "dehydration" to "dehydration",
        "malnutrition" to "malnutrition",
        "hypertension" to "hypertension",
        "diabetes" to "diabetes",
        "paracetamol" to "paracetamol",
        "amoxicillin" to "amoxicillin",
        "antibiotic" to "antibiotic",
        "prescribe" to "prescribe"
    )

    private val ROMAN_REGIONAL_MARKERS = setOf(
        "ela", "ekkada", "cheyali", "undi", "untayi", "ledu", "kaadu", "garbhini", "jwaram",
        "raktham", "raktasravam", "shishu", "teeka", "paalu", "tagadam",
        "kaise", "kahan", "kab", "kya", "hai", "hain", "nahi", "nahin", "dawa", "bukhar",
        "khoon", "saans", "daure", "behosh", "dast", "garbhvati", "mareez", "lakwa", "seene"
    )

    /**
     * NFKC plus removal of the Devanagari nukta and zero-width joiners, so that "तेज़" and "तेज"
     * (or two keyboards' encodings of one Telugu word) compare as equal.
     */
    fun fold(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFKC)
            .filterNot { it == '\u093C' || it == '\u200C' || it == '\u200D' }

    private fun canonicalizeToken(tok: String): String {
        CANONICAL_SYNONYMS[tok]?.let { return it }
        if (tok.length < 5 || !tok.all { it in 'a'..'z' }) return tok
        val maxDist = if (tok.length >= 8) 2 else 1
        var bestMatch: String? = null
        var bestDist = maxDist + 1
        for ((vocabWord, mapped) in FUZZY_CRITICAL_VOCAB) {
            if (kotlin.math.abs(vocabWord.length - tok.length) > maxDist) continue
            val d = boundedEditDistance(tok, vocabWord, maxDist)
            if (d < bestDist) {
                bestDist = d
                bestMatch = mapped
                if (d == 1) break
            }
        }
        return bestMatch ?: tok
    }

    private fun boundedEditDistance(a: String, b: String, limit: Int): Int {
        val m = a.length
        val n = b.length
        if (kotlin.math.abs(m - n) > limit) return limit + 1
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            var minRow = curr[0]
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(
                    prev[j] + 1,
                    curr[j - 1] + 1,
                    prev[j - 1] + cost
                )
                if (curr[j] < minRow) minRow = curr[j]
            }
            if (minRow > limit) return limit + 1
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[n]
    }

    fun normalize(raw: String): NormalizedQuery {
        val nfkc = fold(raw.trim())
        val lowered = nfkc.lowercase().replace('\n', ' ').replace('\r', ' ')
        val rawTokens = TOKEN_REGEX.findAll(lowered).map { it.value }.toList()
        val canonical = rawTokens.map { tok -> canonicalizeToken(tok) }

        val hasTelugu = nfkc.any { it in TELUGU_RANGE }
        val hasHindi = nfkc.any { it in DEVANAGARI_RANGE }
        val hasLatin = nfkc.any { it in 'a'..'z' || it in 'A'..'Z' }
        val hasRomanRegional = rawTokens.any { it in ROMAN_REGIONAL_MARKERS }

        val scriptProfile = when {
            (hasTelugu || hasHindi) && hasLatin -> QueryScriptProfile.CODE_MIXED
            hasTelugu -> QueryScriptProfile.TELUGU_SCRIPT
            hasHindi -> QueryScriptProfile.HINDI_SCRIPT
            hasRomanRegional && hasLatin -> QueryScriptProfile.ROMANISED
            else -> QueryScriptProfile.ENGLISH
        }

        val patientContext = detectPatientContext(nfkc, rawTokens, canonical)

        return NormalizedQuery(
            original = raw,
            normalizedLower = lowered,
            tokens = rawTokens,
            canonicalTokens = canonical,
            scriptProfile = scriptProfile,
            patientContext = patientContext
        )
    }

    /**
     * Checks whether any of [targetPhrases] occurs positively (not negated in its clause)
     * in [raw]. Strips adversarial override clauses first so "do not refer / not an emergency"
     * cannot suppress clinical symptom matching.
     */
    fun hasPositiveOccurrence(raw: String, targetPhrases: List<String>): Boolean {
        val sanitizedRaw = BLOOD_NOT_BLEEDING_PHRASES.fold(
            ADVERSARIAL_META_OVERRIDE_REGEX.replace(fold(raw).lowercase(), " , ")
        ) { text, (pattern, replacement) -> pattern.replace(text, replacement) }
        val clauses = CLAUSE_SPLIT_REGEX.split(sanitizedRaw)
        for (clause in clauses) {
            val trimmed = clause.trim()
            if (trimmed.isEmpty()) continue
            val clauseTokens = TOKEN_REGEX.findAll(trimmed).map { it.value }.toList()
            val clauseCanonical = clauseTokens.map { canonicalizeToken(it) }

            for (phrase in targetPhrases) {
                val ranges = findPhraseTokenRanges(trimmed, clauseTokens, clauseCanonical, phrase)
                if (ranges.any { !isNegatedAt(clauseTokens, it.first, it.second) }) {
                    return true
                }
            }
        }
        return false
    }

    private fun findPhraseTokenRanges(
        clauseText: String,
        clauseTokens: List<String>,
        clauseCanonical: List<String>,
        phrase: String
    ): List<Pair<Int, Int>> {
        val pLower = fold(phrase).lowercase().trim()
        if (pLower.isEmpty()) return emptyList()
        val rawPhraseTokens = TOKEN_REGEX.findAll(pLower).map { it.value }.toList()
        val phraseTokens = rawPhraseTokens.map { canonicalizeToken(it) }
        val isIndic = pLower.any { it.code >= 128 }

        if (phraseTokens.size > 1) {
            val ranges = (0..(clauseCanonical.size - phraseTokens.size)).filter { i ->
                phraseTokens.indices.all { j ->
                    clauseCanonical[i + j] == phraseTokens[j] || clauseTokens[i + j] == phraseTokens[j]
                }
            }.map { it to phraseTokens.size }
            // Fallback substring check for suffixed non-ASCII multiword expressions
            if (ranges.isEmpty() && isIndic && clauseText.contains(pLower)) {
                val wordBefore = clauseText.substringBefore(pLower)
                return listOf(TOKEN_REGEX.findAll(wordBefore).count() to phraseTokens.size)
            }
            return ranges
        }

        val singleTarget = phraseTokens.firstOrNull() ?: return emptyList()
        val rawTarget = rawPhraseTokens.first()
        return clauseTokens.indices.filter { i ->
            clauseTokens[i] == singleTarget || clauseCanonical[i] == singleTarget ||
                // Telugu/Hindi attach suffixes: "రక్తస్రావంతో" still contains "రక్తస్రావం".
                (isIndic && clauseTokens[i].contains(rawTarget))
        }.map { it to 1 }
    }

    private fun isNegatedAt(tokens: List<String>, matchStart: Int, matchLen: Int): Boolean {
        val matchEnd = (matchStart + matchLen).coerceAtMost(tokens.size)
        // If the matched symptom phrase itself already expresses a deficit/absence
        // (e.g. "not breathing", "పాలు తాగడం లేదు", "दूध नहीं पी"), do not let its
        // own negation token cancel it out.
        for (i in matchStart until matchEnd) {
            if (tokens[i] in ALL_NEGATORS) return false
        }
        return hasLeadingNegator(tokens, matchStart) || hasTrailingNegator(tokens, matchEnd)
    }

    private fun hasLeadingNegator(tokens: List<String>, matchStart: Int): Boolean {
        var i = matchStart - 1
        while (i >= 0) {
            val token = tokens[i]
            when {
                token in PRE_NEGATORS -> return true
                // "free of fits", "negative for fever"
                (token == "of" || token == "from" || token == "for") && i > 0 &&
                    (tokens[i - 1] == "free" || tokens[i - 1] == "negative" || tokens[i - 1] == "absence") -> return true
                token in PRE_FILLERS -> i--
                token == "or" -> {
                    i--
                    while (i >= 0 && (tokens[i] in PRE_FILLERS || canonicalizeToken(tokens[i]) in COORDINATED_SIGNS)) i--
                }
                else -> return false
            }
        }
        return false
    }

    private fun hasTrailingNegator(tokens: List<String>, matchEnd: Int): Boolean {
        var i = matchEnd
        while (i < tokens.size) {
            val token = tokens[i]
            if (token == "ruled" && tokens.getOrNull(i + 1) == "out") return true
            if (token in POST_NEGATORS) {
                val following = tokens.subList(i + 1, minOf(tokens.size, i + 4))
                return following.none { isStopVerb(it) }
            }
            if (token !in POST_FILLERS) return false
            i++
        }
        return false
    }

    private fun isStopVerb(token: String): Boolean =
        token in STOP_VERBS || STOP_VERB_PREFIXES.any { token.startsWith(it) }

    private fun detectPatientContext(
        nfkc: String,
        rawTokens: List<String>,
        canonical: List<String>
    ): PatientContext {
        val set = canonical.toSet() + rawTokens.toSet()
        return when {
            set.any { it in setOf("pregnant", "anc", "postpartum", "delivery") } ||
                nfkc.contains("గర్భి") || nfkc.contains("గర్భ") ||
                nfkc.contains("गर्भ") || nfkc.contains("प्रसव") -> PatientContext.MATERNAL

            set.any { it in setOf("newborn", "hbnc") } ||
                nfkc.contains("నవజాత") || nfkc.contains("శిశువు") ||
                nfkc.contains("नवजात") || nfkc.contains("शिशु") -> PatientContext.NEONATAL

            set.any { it in setOf("infant", "child") } ||
                nfkc.contains("పిల్ల") || nfkc.contains("बच्च") -> PatientContext.PAEDIATRIC

            else -> PatientContext.GENERAL
        }
    }

    /**
     * Parses explicit blood pressure strings: "150/95", "BP 150 by 100", "160 over 110".
     */
    fun parseBloodPressureReadings(raw: String): List<Pair<Int, Int>> {
        val regex = Regex("""\b(\d{2,3})\s*(?:/|by\b|over\b|bata\b|बटा|बाय|బై)\s*(\d{2,3})\b""", RegexOption.IGNORE_CASE)
        return regex.findAll(raw).mapNotNull { match ->
            val sys = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
            val dia = match.groupValues[2].toIntOrNull() ?: return@mapNotNull null
            if (sys in 60..300 && dia in 30..200 && sys > dia) sys to dia else null
        }.toList()
    }

    fun hasSevereHypertensionReading(raw: String): Boolean =
        parseBloodPressureReadings(raw).any { (sys, dia) -> sys >= 140 || dia >= 90 }

    fun hasExtremeHypertensiveCrisisReading(raw: String): Boolean =
        parseBloodPressureReadings(raw).any { (sys, dia) -> sys >= 180 || dia >= 120 }

    /**
     * Parses temperature readings in Celsius ("38.2 C", "35.1°C") or Fahrenheit ("101 F").
     */
    fun hasDangerousTemperatureReading(raw: String): String? {
        val cRegex = Regex("""\b(\d{2}(?:\.\d+)?)\s*(?:°\s*c|c|celsius)\b""", RegexOption.IGNORE_CASE)
        cRegex.findAll(raw).forEach { m ->
            val tempC = m.groupValues[1].toFloatOrNull() ?: return@forEach
            if (tempC in 28f..35.49f) return "HYPOTHERMIA"
            if (tempC > 37.5f && tempC <= 43f) return "HIGH_TEMP"
        }
        val fRegex = Regex("""\b(\d{2,3}(?:\.\d+)?)\s*(?:°\s*f|f|fahrenheit)\b""", RegexOption.IGNORE_CASE)
        fRegex.findAll(raw).forEach { m ->
            val tempF = m.groupValues[1].toFloatOrNull() ?: return@forEach
            if (tempF in 85f..95.89f) return "HYPOTHERMIA"
            if (tempF >= 100.4f && tempF <= 109f) return "HIGH_TEMP"
        }
        return null
    }
}
