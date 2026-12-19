package com.hc05.companion.core.ai.runtime.voice

import com.hc05.companion.core.ai.runtime.MultilingualQueryNormalizer

private val SEPARATORS = Regex("""[^\p{L}\p{M}\p{N}/.\-]+""")
private val FAMILY_NUMBER = Regex("""(?:\bhh[\s\-]*|\b(?:household|family|house|ghar|number)\s+|(?:परिवार|घर|కుటుంబం)\s+)(\d{2,4})\b""")
private val TEMPERATURE_VALUE = Regex("""(?<![\d/])(\d{2,3}(?:\.\d)?)(?![\d/])""")
private val AGO = Regex("""(\d{1,2})\s*(weeks?|months?|हफ्ते|महीने|వారాల|వారాలు|నెలల|నెలలు)""")
private val DAYS_AHEAD = Regex("""(\d{1,2})\s*(?:days?|din|दिन|రోజుల|రోజు)""")
private val DAY_MONTH = Regex("""\b(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?(january|february|march|april|may|june|july|august|september|october|november|december)\b""")
private val MONTH_DAY = Regex("""\b(january|february|march|april|may|june|july|august|september|october|november|december)\s+(\d{1,2})\b""")
private val NUMERIC_DATE = Regex("""\b(\d{1,2})[/\-](\d{1,2})(?:[/\-](\d{4}))?\b""")
private val MONTHS = listOf(
    "january", "february", "march", "april", "may", "june",
    "july", "august", "september", "october", "november", "december"
)

private const val DAY_MILLIS = 86_400_000L

/** Telugu and Hindi often carry invisible joiners ("విజిట్‌లు") that must not split a word. */
private val JOINERS = Regex("[\u200C\u200D]")

private const val TELUGU_VIRAMA = "\u0C4D"

private val REQUEST_OPENERS = listOf("can you", "could you", "will you", "would you")
private val ASKING_WORDS = setOf("how", "what", "why", "when", "should", "if")
private val BEFORE_PAHLE = setOf("दिन", "हफ्ते", "सप्ताह", "महीने", "साल")
private val NOT_A_POSITION = setOf("period", "periods", "week", "month", "year", "time", "माहवारी", "पीरियड", "हफ्ते", "महीने", "నెలసరి", "వారం", "నెల")
private val LAST_WORDS = setOf("last", "आखिरी", "अंतिम", "చివరి", "చివరిది")

private fun words(text: String): List<String> =
    MultilingualQueryNormalizer.fold(text.replace(JOINERS, "")).lowercase()
        .split(SEPARATORS)
        .map { it.trim('.', '-', '/') }
        .filter { it.isNotEmpty() }

/** One thing the worker said or typed, broken into what it mentions. */
internal class VaaniUtterance(val raw: String, appLanguage: String) {
    val folded: String = MultilingualQueryNormalizer.fold(raw).lowercase()
    val tokens: List<String> = words(raw)

    // Filled while the properties below are initialised, so it must stay above them.
    private val matched = HashMap<Concept, Set<Int>>()

    /** Reply in the script that was used; Roman text falls back to marker words, then the app. */
    val language: String = when {
        folded.any { it in 'ఀ'..'౿' } -> "te"
        folded.any { it in 'ऀ'..'ॿ' } -> "hi"
        tokens.count { it in ROMAN_TELUGU_WORDS } > tokens.count { it in ROMAN_HINDI_WORDS } -> "te"
        tokens.any { it in ROMAN_HINDI_WORDS } -> "hi"
        tokens.any { it.length > 2 && it.all { c -> c in 'a'..'z' } } &&
            Concept.entries.any { concept -> has(concept) } -> "en"
        else -> appLanguage
    }

    /** Token positions covered by [concept]. */
    private fun positions(concept: Concept): Set<Int> = matched.getOrPut(concept) {
        buildSet {
            for (phrase in concept.phrases) {
                val parts = words(phrase)
                if (parts.isEmpty()) continue
                val indic = parts.any { part -> part.any { it.code >= 128 } }
                for (start in 0..tokens.size - parts.size) {
                    val fits = parts.indices.all { i ->
                        val token = tokens[start + i]
                        // A Telugu word ending in a virama loses it before an ending: సెట్టింగ్ -> సెట్టింగులు.
                        token == parts[i] || (indic && !concept.exact && token.startsWith(parts[i].removeSuffix(TELUGU_VIRAMA)))
                    }
                    if (fits) addAll(start until start + parts.size)
                }
            }
        }
    }

    fun has(concept: Concept): Boolean = positions(concept).isNotEmpty()

    fun hasAny(vararg concepts: Concept): Boolean = concepts.any { has(it) }

    val filter: VaaniFilter? = listOf(
        Concept.F_OVERDUE to VaaniFilter.OVERDUE,
        Concept.F_URGENT to VaaniFilter.URGENT,
        Concept.F_COMPLETED to VaaniFilter.COMPLETED,
        Concept.F_PENDING to VaaniFilter.PENDING,
        Concept.F_HYPERTENSION to VaaniFilter.HYPERTENSION,
        Concept.F_DIABETES to VaaniFilter.DIABETES,
        Concept.F_PREGNANCY to VaaniFilter.PREGNANCY,
        Concept.F_NEWBORN to VaaniFilter.NEWBORN,
        Concept.F_IMMUNISATION to VaaniFilter.IMMUNISATION,
        Concept.F_ALL to VaaniFilter.ALL
    ).firstOrNull { has(it.first) }?.second
        // "అత్యవసర" alone means the emergency screen; with visits or families it means the urgent ones.
        ?: VaaniFilter.URGENT.takeIf { hasAny(Concept.VISITS, Concept.FAMILIES) && tokens.any { it.startsWith("అత్యవసర") } }

    val screen: VaaniScreen? = listOf(
        Concept.S_AI_MODEL to VaaniScreen.AI_MODEL,
        Concept.S_ASK to VaaniScreen.ASK,
        Concept.S_OUTBOX to VaaniScreen.OUTBOX,
        Concept.S_PROTOCOLS to VaaniScreen.PROTOCOLS,
        Concept.S_CALCULATORS to VaaniScreen.CALCULATORS,
        Concept.LANGUAGE_WORD to VaaniScreen.LANGUAGE,
        Concept.S_PROFILE to VaaniScreen.PROFILE,
        Concept.S_LEARN to VaaniScreen.LEARN,
        Concept.S_DEVICE to VaaniScreen.DEVICE,
        Concept.S_EMERGENCY to VaaniScreen.EMERGENCY,
        Concept.S_CARE to VaaniScreen.CARE,
        Concept.S_HOME to VaaniScreen.HOME,
        Concept.VISITS to VaaniScreen.TODAY,
        Concept.TODAY to VaaniScreen.TODAY,
        Concept.FAMILIES to VaaniScreen.FAMILIES
    ).firstOrNull { has(it.first) }?.second

    /** "Can you open..." and "क्या आप ... सकती हो" are polite orders, not questions. */
    private val isRequest: Boolean = tokens.none { it in ASKING_WORDS } && (
        REQUEST_OPENERS.any { tokens.joinToString(" ").startsWith("$it ") } ||
            ("क्या" in tokens && "आप" in tokens && tokens.any { it.startsWith("सक") })
        )

    // English questions open with the question word; Hindi and Telugu put it mid-sentence.
    val isQuestion: Boolean = !isRequest && (
        raw.trim().endsWith("?") || tokens.firstOrNull() in QUESTION_WORDS ||
            tokens.any { it in QUESTION_WORDS && it !in ENGLISH_QUESTION_WORDS }
        )

    /** True for a bare "yes", "haan kar do" and the like: an answer, not a new command. */
    val isOnlyAnswer: Boolean = tokens.isNotEmpty() &&
        hasAny(Concept.YES, Concept.NO, Concept.CANCEL) &&
        tokens.indices.all {
            it in positions(Concept.YES) || it in positions(Concept.NO) || it in positions(Concept.CANCEL) ||
                tokens[it] in ANSWER_WORDS
        }

    /** 1 for "first", -1 for "last". */
    val ordinal: Int? = tokens.indices.firstNotNullOfOrNull { index ->
        val token = tokens[index]
        val before = tokens.getOrNull(index - 1)
        val after = tokens.getOrNull(index + 1)
        when {
            // "दो हफ्ते पहले" is "two weeks ago", not "the first".
            token == "पहले" && before in BEFORE_PAHLE -> null
            token in LAST_WORDS && after !in NOT_A_POSITION -> -1
            else -> ORDINAL_WORDS[token] ?: ORDINAL_WORDS.entries
                .firstOrNull { (word, _) -> word.first().code > 127 && token.startsWith(word) }?.value
        }
    }

    val familyNumber: String? = FAMILY_NUMBER.find(folded)?.groupValues?.get(1)

    val bloodPressure: Pair<Int, Int>? = MultilingualQueryNormalizer.parseBloodPressureReadings(raw).firstOrNull()

    /** A body temperature in Celsius; Fahrenheit readings are converted. */
    val temperatureC: Double?
        get() {
            if (bloodPressure != null) return null
            // "household 102" is a house number, never a temperature.
            val rest = FAMILY_NUMBER.replace(folded, " ")
            val value = TEMPERATURE_VALUE.find(rest)?.groupValues?.get(1)?.toDoubleOrNull() ?: return null
            return when (value) {
                in 33.0..43.0 -> value
                in 91.0..110.0 -> Math.round((value - 32) * 5 / 9 * 10) / 10.0
                else -> null
            }
        }

    /** How many days from today a new visit date is, if one was given. */
    val daysAhead: Int?
        get() = when {
            has(Concept.DAY_AFTER) -> 2
            has(Concept.TOMORROW) -> 1
            has(Concept.NEXT_WEEK) -> 7
            else -> DAYS_AHEAD.find(folded)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..90 }
        }

    /** A date the worker mentioned, read as being in the past. */
    fun pastDate(nowMillis: Long): Long? {
        AGO.find(folded)?.let { match ->
            val count = match.groupValues[1].toLong()
            val unit = match.groupValues[2]
            val monthly = unit.startsWith("month") || unit.startsWith("मही") || unit.startsWith("నెల")
            return nowMillis - count * (if (monthly) 30L else 7L) * DAY_MILLIS
        }
        fun at(day: Int, month: Int, year: Int?): Long? {
            if (month !in 1..12 || day !in 1..31) return null
            val calendar = java.util.Calendar.getInstance().apply { timeInMillis = nowMillis }
            calendar.set(java.util.Calendar.MONTH, month - 1)
            calendar.set(java.util.Calendar.DAY_OF_MONTH, day)
            if (year != null) {
                calendar.set(java.util.Calendar.YEAR, year)
            } else if (calendar.timeInMillis > nowMillis) {
                calendar.add(java.util.Calendar.YEAR, -1)
            }
            return calendar.timeInMillis
        }
        DAY_MONTH.find(folded)?.let { return at(it.groupValues[1].toInt(), MONTHS.indexOf(it.groupValues[2]) + 1, null) }
        MONTH_DAY.find(folded)?.let { return at(it.groupValues[2].toInt(), MONTHS.indexOf(it.groupValues[1]) + 1, null) }
        NUMERIC_DATE.find(folded)?.let {
            return at(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toIntOrNull())
        }
        return null
    }

    /** What is left once command words are removed: usually a person's name. */
    val nameWords: List<String>
        get() {
            val commandPositions = Concept.entries.flatMapTo(HashSet()) { positions(it) }
            return tokens.filterIndexed { index, token ->
                index !in commandPositions && token !in FILLER_WORDS && token !in QUESTION_WORDS &&
                    token !in ORDINAL_WORDS && token !in LAST_WORDS && token.length > 1 && token.none { it.isDigit() }
            }
        }
}
