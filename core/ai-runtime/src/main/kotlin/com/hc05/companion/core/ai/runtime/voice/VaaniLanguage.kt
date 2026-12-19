package com.hc05.companion.core.ai.runtime.voice

import com.hc05.companion.core.ai.runtime.MultilingualQueryNormalizer

/** What a sentence asks of the app's language. */
internal sealed interface LanguageCommand {
    /** A clear request to use [code] ("en", "hi" or "te"). */
    data class Switch(val code: String) : LanguageCommand

    /** "Language Hindi", with no verb: probably a request, so the worker is asked to confirm. */
    data class Maybe(val code: String) : LanguageCommand

    /** A change was asked for, but the words do not settle which language. */
    data object Unclear : LanguageCommand

    /** Not a request to change the language: a vague mention, a question about languages, or something else. */
    data object None : LanguageCommand
}

/**
 * Reads "change language to Hindi" in English, Hindi, Telugu and their Roman spellings, from words
 * that were either spoken or typed. Rules, not a model: a switch needs a language name AND a verb,
 * so "Telugu is nice", "my mother speaks Hindi" and "which languages do you have" change nothing.
 * Two languages in one sentence ("from Hindi to Telugu") are resolved by their role; if that is not
 * possible the worker is asked.
 */
internal object LanguageCommands {
    private val CODES = listOf("en", "hi", "te")
    private val JOINERS = Regex("[‌‍]")

    private fun norm(text: String) = MultilingualQueryNormalizer.fold(text.replace(JOINERS, "")).lowercase()

    private fun set(vararg words: String) = words.map(::norm).toSet()

    private fun isIndic(text: String) = text.any { it.code >= 0x900 }

    private val NAMES: Map<String, Set<String>> = mapOf(
        "en" to set(
            "english", "inglish", "inglis", "ingleesh", "angrezi", "angreji", "angrejee", "angrezee", "anglam", "engilsh",
            "ఇంగ్లీష్", "ఇంగ్లిష్", "ఇంగ్లీషు", "ఆంగ్లం", "ఆంగ్ల", "అంగ్రేజీ",
            "अंग्रेजी", "अंग्रेज़ी", "अंग्रेजि", "इंग्लिश", "इंग्लीश", "अँग्रेजी"
        ),
        "hi" to set(
            "hindi", "hindhi", "hindee", "hindhee", "hinde", "హిందీ", "హింది", "हिंदी", "हिन्दी", "हिंदि", "हिन्दि"
        ),
        "te" to set(
            "telugu", "telgu", "telegu", "tellugu", "teluga", "telugoo", "తెలుగు", "తెలుగూ", "तेलुगु", "तेलुगू", "तेलगु"
        )
    )

    /** Words that may be glued to a language name: "Telugulo", "హిందీలో", "हिंदीमें". */
    private val PARTICLES = set(
        "lo", "loki", "lokaa", "loke", "lone", "ki", "ku", "ni", "nu", "tho", "to", "me", "mein", "men", "mai", "main", "se", "nundi",
        "nunchi", "ko", "ka", "ke", "ga", "gaa",
        "లో", "లోకి", "లోనే", "కి", "కు", "ను", "ని", "తో", "నుండి", "నుంచి",
        "में", "मे", "को", "से", "का", "की", "के", "ही", "मैं"
    )

    /** After the name, these say the language is what the worker is leaving, not what they want. */
    private val SOURCE_AFTER = set("se", "nundi", "nunchi", "నుండి", "నుంచి", "से")
    private val SOURCE_BEFORE = set("from", "फ्रॉम", "फ्रोम")

    private val LANGUAGE_WORDS = set(
        "language", "languages", "lang", "bhasha", "bhaasha", "basha", "bhasa", "bhaasa",
        "భాష", "లాంగ్వేజ్", "లాంగ్వేజీ", "भाषा", "लैंग्वेज", "लैंगवेज"
    )

    /** Verbs of a change or of speaking, matched as whole words. */
    private val VERBS = set(
        "change", "switch", "set", "make", "convert", "turn", "use", "speak", "talk", "reply", "respond", "answer", "shift",
        "want", "need", "choose", "select", "pick",
        "badlo", "badal", "badlein", "badliye", "badaliye", "badalna", "badalo", "badle", "bolo", "bolna", "boliye", "baat", "karo",
        "kardo", "kar", "kijiye", "chahiye", "chahie", "chaahiye", "chuno",
        "marchu", "marchandi", "maarchu", "maarchandi", "marchali", "marchaali", "marchara", "marchavaa", "marchi", "cheyyi", "cheyi",
        "cheyandi", "cheyyandi", "chey", "cheppu", "cheppandi", "matladu", "matladandi", "maatladu", "maatladandi", "kavali", "kaavali",
        "कर", "करो", "करें", "कीजिए", "कीजिये", "चाहिए", "चाहिये", "सेट"
    )

    /** Hindi and Telugu verbs also carry endings (बदलिए, మార్చండి), so these match by their start. */
    private val VERB_STEMS = set(
        "बदल", "बोल", "चेंज", "स्विच", "चुनो",
        "మార్చ", "చేయి", "చేయండి", "చెయ్యి", "చెయ్యండి", "చెప్పు", "చెప్పండి", "మాట్లాడ", "కావాలి", "కావాలని", "చేంజ్", "స్విచ్", "సెట్", "ఉపయోగించ"
    )

    private val DESIRE = set(
        "want", "need", "chahiye", "chahie", "chaahiye", "kavali", "kaavali", "चाहिए", "चाहिये", "కావాలి", "కావాలని"
    )

    // The apostrophe splits "don't" into "don" and "t", so "don" counts as the negation.
    private val NEGATIONS = set(
        "no", "not", "dont", "don", "never", "nahi", "nahin", "nai", "mat", "vaddu", "kaadu", "kadu", "ledu",
        "కాదు", "వద్దు", "వద్దండి", "లేదు", "नहीं", "नही", "मत"
    )

    private val FIRST_PERSON = set(
        "i", "im", "my", "mine", "we", "our", "ours", "mera", "meri", "mere", "hum", "hamara", "hamari", "hamare", "nenu", "naa", "maa",
        "మేము", "నేను", "నా", "మా", "మేం", "मैं", "मेरा", "मेरी", "मेरे", "हम", "हमारा", "हमारी"
    )

    private val THIRD_PERSON = set(
        "she", "he", "her", "his", "they", "their", "patient", "patients", "mother", "father", "baby", "wife", "husband", "woman", "man",
        "child", "family", "people", "woh", "wo", "uska", "uski", "unka", "marij", "rogi", "amma", "aame", "atanu", "vallu",
        "वह", "वो", "उसकी", "उसका", "उनका", "मरीज", "माँ", "मां", "बच्चा", "బిడ్డ", "రోగి", "ఆమె", "అతను", "వారు", "తల్లి", "ఆవిడ", "ఆయన"
    )

    private val QUESTION_OPENERS = set(
        "what", "which", "who", "how", "why", "when", "where", "does", "do", "is", "are", "kya", "kaun", "kaunsi", "kaunsa", "kaise", "kab",
        "kyun", "kitni", "kitne", "emi", "ela", "evaru",
        "ఏ", "ఏమి", "ఎలా", "ఏది", "ఎవరు", "क्या", "कौन", "कौनसी", "कैसे", "कब", "क्यों"
    )

    /** A request in the form of a question ("can you speak Hindi?", "क्या आप हिंदी में बोल सकते हैं?") is still a request. */
    private val POLITE = set(
        "can", "could", "will", "would", "please", "kindly", "pls", "plz", "krupaya", "sakte", "sakti", "sakta", "sakein", "dayachesi",
        "कृपया", "सकते", "सकती", "सकता", "सकें", "దయచేసి"
    )

    private val VAANI = set("vaani", "vani", "vaanee", "vanee", "वाणी", "वानी", "वाणि", "వాణి", "వాని", "వాణీ")

    private const val MAX_WORDS = 12

    private data class Mention(val index: Int, val code: String, val source: Boolean)

    private fun languageAt(raw: String): Pair<String, String>? {
        val token = raw.replace("-", "")
        for (code in CODES) {
            val names = NAMES.getValue(code)
            if (token in names) return code to ""
            for (name in names) {
                if (token.startsWith(name) && token.length - name.length in 1..5) {
                    val rest = token.substring(name.length)
                    if (rest in PARTICLES) return code to rest
                }
            }
        }
        return nearName(token)?.let { it to "" }
    }

    /** A recogniser may write "Hindu" or "Tellugu"; one letter off a name (two for "english") still counts. */
    private fun nearName(token: String): String? {
        if (token.length < 5 || !token.all { it in 'a'..'z' }) return null
        for ((code, name) in listOf("en" to "english", "hi" to "hindi", "te" to "telugu")) {
            val allowed = if (name.length >= 7) 2 else 1
            if (kotlin.math.abs(token.length - name.length) <= allowed && distance(token, name) <= allowed) return code
        }
        return null
    }

    private fun distance(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
            }
            previous = current
        }
        return previous[b.length]
    }

    private fun isVerb(token: String): Boolean =
        token in VERBS || (isIndic(token) && VERB_STEMS.any { token.startsWith(it) })

    private fun isLanguageWord(token: String) =
        token in LANGUAGE_WORDS || (isIndic(token) && LANGUAGE_WORDS.any { isIndic(it) && token.startsWith(it) })

    private fun mentions(tokens: List<String>): List<Mention> = buildList {
        tokens.forEachIndexed { i, token ->
            val (code, attached) = languageAt(token) ?: return@forEachIndexed
            val before = tokens.getOrNull(i - 1)
            val after = tokens.getOrNull(i + 1)
            val source = attached in SOURCE_AFTER || (attached.isEmpty() && after in SOURCE_AFTER) || before in SOURCE_BEFORE
            add(Mention(i, code, source))
        }
    }

    /** The words of [said] without the wake phrase ("hey vaani") in front. */
    private fun commandWords(said: VaaniUtterance): List<String> {
        val tokens = said.tokens
        val at = tokens.take(4).indexOfFirst { it in VAANI }
        return if (at >= 0) tokens.drop(at + 1) else tokens
    }

    fun parse(said: VaaniUtterance): LanguageCommand {
        val tokens = commandWords(said)
        if (tokens.isEmpty() || tokens.size > MAX_WORDS) return LanguageCommand.None
        if (tokens.any { it in NEGATIONS }) return LanguageCommand.None
        if (tokens.any { it in THIRD_PERSON }) return LanguageCommand.None
        val desire = tokens.any { it in DESIRE }
        if (tokens.any { it in FIRST_PERSON } && !desire) return LanguageCommand.None
        if (tokens.first() in QUESTION_OPENERS && tokens.none { it in POLITE }) return LanguageCommand.None

        val found = mentions(tokens)
        val verb = tokens.any(::isVerb)
        val languageWord = tokens.any(::isLanguageWord)
        val targets = found.filter { !it.source }.map { it.code }.distinct()

        return when {
            found.isEmpty() -> if (verb && languageWord) LanguageCommand.Unclear else LanguageCommand.None
            !verb -> {
                // "language Hindi": the word comes first and nothing else is said. "Hindi language" is a noun phrase.
                val wordFirst = languageWord && tokens.indexOfFirst(::isLanguageWord) < found.minOf { it.index }
                if (wordFirst && targets.size == 1) LanguageCommand.Maybe(targets.single()) else LanguageCommand.None
            }
            targets.size == 1 -> LanguageCommand.Switch(targets.single())
            else -> LanguageCommand.Unclear
        }
    }

    /** "Telugu" or "హిందీలో" said in answer to "which language?". Null when it is not exactly one language. */
    fun bareLanguage(said: VaaniUtterance): String? {
        val tokens = commandWords(said)
        if (tokens.isEmpty() || tokens.size > 5) return null
        if (tokens.any { it in NEGATIONS }) return null
        return mentions(tokens).filter { !it.source }.map { it.code }.distinct().singleOrNull()
    }
}
