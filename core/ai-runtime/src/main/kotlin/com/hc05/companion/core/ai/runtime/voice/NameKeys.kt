package com.hc05.companion.core.ai.runtime.voice

/**
 * Names are stored in English letters, but Hindi and Telugu speech arrives in its own script.
 * [nameKey] reduces either spelling to the same rough key, so "कविता", "కవిత", "Kavita" and
 * "Kavitha" compare equal. It is deliberately coarse: when two people share a key the worker is
 * asked which one, and every change still has to be confirmed by name.
 */

private val CONSONANTS = mapOf(
    'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "n", 'च' to "ch", 'छ' to "ch",
    'ज' to "j", 'झ' to "jh", 'ञ' to "n", 'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh",
    'ण' to "n", 'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n", 'ऩ' to "n",
    'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m", 'य' to "y", 'र' to "r",
    'ऱ' to "r", 'ल' to "l", 'ळ' to "l", 'व' to "v", 'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h"
)

private val VOWELS = mapOf(
    'अ' to "a", 'आ' to "a", 'इ' to "i", 'ई' to "i", 'उ' to "u", 'ऊ' to "u", 'ऋ' to "ri",
    'ऎ' to "e", 'ए' to "e", 'ऐ' to "ai", 'ऒ' to "o", 'ओ' to "o", 'औ' to "au", 'ऍ' to "e", 'ऑ' to "o"
)

private val VOWEL_SIGNS = mapOf(
    'ा' to "a", 'ि' to "i", 'ी' to "i", 'ु' to "u", 'ू' to "u", 'ृ' to "ri", 'ॆ' to "e", 'े' to "e",
    'ै' to "ai", 'ॊ' to "o", 'ो' to "o", 'ौ' to "au", 'ॅ' to "e", 'ॉ' to "o"
)

private const val VIRAMA = '्'

/** Telugu letters sit at the same offsets as Devanagari ones in Unicode. */
private fun Char.asDevanagari(): Char = if (this in 'ఀ'..'౿') (code - 0x0C00 + 0x0900).toChar() else this

private fun transliterate(word: String): String {
    if (word.none { it.code > 127 }) return word
    val letters = word.map { it.asDevanagari() }
    val out = StringBuilder()
    for ((index, letter) in letters.withIndex()) {
        val consonant = CONSONANTS[letter]
        when {
            consonant != null -> {
                out.append(consonant)
                val next = letters.getOrNull(index + 1)
                // The unwritten "a" after a consonant, unless a vowel sign or virama replaces it.
                if (next != null && next != VIRAMA && next !in VOWEL_SIGNS) out.append('a')
            }
            letter in VOWELS -> out.append(VOWELS.getValue(letter))
            letter in VOWEL_SIGNS -> out.append(VOWEL_SIGNS.getValue(letter))
            // At the end of a word the anusvara is an "m" (బేగం), elsewhere an "n" (शंकर).
            letter == 'ं' || letter == 'ँ' -> out.append(if (index == letters.lastIndex) 'm' else 'n')
            letter == 'ः' -> out.append('h')
            letter.code < 128 -> out.append(letter)
        }
    }
    return out.toString()
}

private val SPELLINGS = listOf(
    "chh" to "ch", "th" to "t", "dh" to "d", "kh" to "k", "gh" to "g", "bh" to "b", "jh" to "j",
    "sh" to "s", "ph" to "p", "f" to "p", "w" to "v", "z" to "j", "q" to "k", "x" to "ks",
    "ee" to "i", "oo" to "u", "ou" to "o", "au" to "o", "ao" to "av"
)

/** Endings that English spelling and the Indian scripts write differently: Reddy, Begum, రావు. */
private val ENDINGS = listOf("um" to "m", "vu" to "v")

private val DOUBLED = Regex("""(.)\1+""")
// Also before "h": Narasimha is written with an anusvara (an "n" here) in Telugu.
private val M_BEFORE_LABIAL = Regex("""m(?=[pbh])""")
/** English writes the short "a" of वर्मा as "e": Verma. */
private val ER_BEFORE_CONSONANT = Regex("""er(?=[bcdfghjklmnpqstvz])""")

internal fun nameKey(word: String): String {
    var key = transliterate(word.lowercase()).filter { it in 'a'..'z' }
    for ((from, to) in SPELLINGS) key = key.replace(from, to)
    if (key.endsWith("y") && key.length > 2) key = key.dropLast(1) + "i"
    // "Naidu" is नायडू, "nayadu" letter by letter.
    key = key.replace("ayu", "ai").replace("ay", "ai").replace(ER_BEFORE_CONSONANT, "ar")
    for ((from, to) in ENDINGS) if (key.endsWith(from)) key = key.removeSuffix(from) + to
    key = key.replace(DOUBLED, "$1").replace(M_BEFORE_LABIAL, "n")
    // Hindi drops the unwritten "a" in places English spelling keeps it, so only the first stays.
    return if (key.isEmpty()) key else key.first() + key.drop(1).replace("a", "")
}

/** Case endings that Telugu and Hindi attach to a name: "లక్ష్మికి" is "to Lakshmi". */
private val NAME_ENDINGS = listOf("గారికి", "గారి", "గారు", "యొక్క", "కి", "కు", "ని", "ను", "ది", "లో", "जी")

/** True when [spoken] names [part], a word of a stored name. */
internal fun isNamed(spoken: String, part: String): Boolean {
    if (spoken.all { it.code < 128 } && part.startsWith(spoken)) return true
    val wanted = nameKey(part)
    if (wanted.length < 2) return false
    if (nameKey(spoken) == wanted) return true
    return NAME_ENDINGS.any { spoken.length > it.length + 1 && spoken.endsWith(it) && nameKey(spoken.dropLast(it.length)) == wanted }
}
