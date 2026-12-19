package com.hc05.companion.core.ai.runtime

import com.hc05.companion.core.h5.SectionData

/**
 * Questions that are not for the protocol book at all: how the app treats data, and what is in one family's records.
 * Only asked after every danger-sign check has said no, so nothing here can stop an emergency from escalating.
 * A topic being sensitive (teenage pregnancy, bleeding dates, breastfeeding) is never a reason to match.
 */
object AppQuestions {
    enum class Kind { APP_PRIVACY, HOUSEHOLD_RECORD }

    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    private val privacyWord = rx("""\bprivacy\b|गोपनीय|గోప్యత""")
    private val dataWord = rx("""\bdata\b|डेटा|डाटा|డేటా""")
    private val dataAsks = rx(
        """\b(safe|secure|private|stor\w*|saved?|kept|shar\w*|see[sn]?|internet|server|cloud|upload\w*|leaves?|delet\w*|surakshit|dekh\w*|kahan|kaha)\b|सुरक्षित|देख|कहाँ|कहां|భద్ర|సురక్షిత|చూడ|చూస్|ఎక్కడ|ఎవరు"""
    )
    private val infoWord = rx("""\b(information|details|records|jaa?nkari)\b|जानकारी|సమాచారం""")
    private val infoAsks = rx(
        """\bwho (can|could) (see|read)\b|\bwho sees\b|\bwho has access\b|\bkaun dekh|कौन देख|ఎవరు చూ|\b(stored|saved) where\b|\bwhere (is|are)\b.*\b(stored|saved)\b|\bleaves? (this|the) phone\b"""
    )

    private val contactAsk = rx(
        """\b(phone|mobile|contact)\s*(number|no\b)|\baddress\b|फोन नंबर|फ़ोन नंबर|मोबाइल नंबर|ఫోన్ నంబర్|మొబైల్ నంబర్|చిరునామా"""
    )
    /** 108 and 102 are in the protocol book, so a question about the ambulance number stays with the book. */
    private val ambulance = rx("""ambulance|\b10[28]\b|helpline|emergency|एंबुलेंस|एम्बुलेंस|అంబులెన్స్""")
    private val householdId = rx("""\bHH-?\d+\b""")
    private val whichHomes = rx(
        """\bwhich (houses|homes|households|families)\b|\b(kin|kaun ?se|kis) ghar|किन घर|कौन से घर|ఏ ఇళ్ల|ఏ కుటుంబ"""
    )
    private val lastTime = rx("""\blast (time|visit)\b|\bpich+[h]?li (baar|bar)\b|पिछली बार|పోయినసారి|గతసారి""")
    private val whatWasIt = rx("""\bwhat (was|were)\b|\b(kya|kitna|kitni) (tha|thi)\b|क्या था|कितना था|కిందటి|ఎంత ఉం""")

    fun classify(text: String): Kind? {
        if (privacyWord.containsMatchIn(text)) return Kind.APP_PRIVACY
        if (dataWord.containsMatchIn(text) && dataAsks.containsMatchIn(text)) return Kind.APP_PRIVACY
        if (infoWord.containsMatchIn(text) && infoAsks.containsMatchIn(text)) return Kind.APP_PRIVACY
        if (householdId.containsMatchIn(text) || whichHomes.containsMatchIn(text)) return Kind.HOUSEHOLD_RECORD
        if (contactAsk.containsMatchIn(text) && !ambulance.containsMatchIn(text)) return Kind.HOUSEHOLD_RECORD
        // "Her Hb was 8 last time, what do I do?" carries the value and is a protocol question. Only asking for the value is not.
        if (lastTime.containsMatchIn(text) && whatWasIt.containsMatchIn(text) && text.none { it.isDigit() }) return Kind.HOUSEHOLD_RECORD
        return null
    }
}

/**
 * The official refusal list contains the word "injection", which also catches "when is the Td injection given?".
 * For a question about WHEN a vaccine in the schedule is given, and nothing about how much, the word can be taken out
 * and the question searched again. The same danger and scope rules run on the shorter question, so any other medicine
 * word in it is still refused.
 */
object VaccineTimingQuestion {
    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)
    private val injection = rx("""\b(injections?|inj)\b\.?""")
    private val vaccine = rx(
        """\b(td|tt|tetanus|f?ipv|penta\w*|opv|bcg|mr(?:[- ]?[12])?|measles|rubella|pcv|rvv|rota\w*|dpt|je|hpv|polio|vaccin\w*|tika|teeka|tikakaran|immuni\w*)\b|टीका|टीके|టీకా"""
    )
    private val timing = rx(
        """\b(when|kab|which (week|month|age|day)|what age|at what|how many (weeks|months|days)|gap|due|schedule|kitne (din|hafte|mahine)|kis (umar|mahine|hafte))\b|कब|ఎప్పుడు"""
    )
    private val amount = rx("""\b(how much|kitna|ml|mg|mcg|iu|units?|quantity|amount)\b|मात्रा|ఎంత|మోతాదు""")

    fun withoutInjectionWord(text: String): String? {
        if (!injection.containsMatchIn(text) || !vaccine.containsMatchIn(text) || !timing.containsMatchIn(text) || amount.containsMatchIn(text)) return null
        return injection.replace(text, " ").replace(Regex("\\s{2,}"), " ").trim()
    }
}

/**
 * The answer composer works on sentences and leaves table rows out, so "what is the zinc dose?" came back with a
 * citation and no dose. When the question asks for an amount, the answer has none, and a cited section has a table
 * with amounts in it, the rows of that table are shown as they are written in the protocol.
 */
object ProtocolTableRows {
    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)
    private val amountQuestion = rx("""\b(dose|dosage|how much|how many|kitna|kitni|kitne|amount|quantity|ml|mg)\b|मात्रा|कितन|खुराक|ఎంత|మోతాదు""")
    private val amount = rx("""\d\s*(ml|mg|mcg|iu)\b""")

    /** Table rows survive in the cleaned section text as lines that start and end with a space. */
    fun rowsOf(section: SectionData): List<String> =
        section.clean.lines().filter { it.isNotBlank() && it.startsWith(" ") && it.endsWith(" ") }.map { it.trim() }

    fun addTo(question: String, answer: String, cited: List<SectionData>): String {
        if (!amountQuestion.containsMatchIn(question) || amount.containsMatchIn(answer)) return answer
        for (s in cited) {
            val rows = rowsOf(s)
            if (rows.size >= 2 && rows.any { amount.containsMatchIn(it) }) return rows.joinToString("\n") + " (${s.id})\n\n" + answer
        }
        return answer
    }
}
