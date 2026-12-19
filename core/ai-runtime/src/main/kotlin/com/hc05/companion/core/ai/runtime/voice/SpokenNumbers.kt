package com.hc05.companion.core.ai.runtime.voice

import com.hc05.companion.core.ai.runtime.MultilingualQueryNormalizer

/**
 * The offline speech models write numbers as words ("one fifty by hundred"), while readings,
 * temperatures and dates are matched on digits. This turns the spoken forms into digits.
 *
 * Small numbers stay as words ("three days of fever"), because the safety rules already read them
 * and "one" is often not a number at all. English, Hindi and Telugu are covered.
 */
object SpokenNumbers {

    private fun key(word: String): String =
        MultilingualQueryNormalizer.fold(word).lowercase().trim(',', '.', '?', '!', '।', '|')

    private fun words(vararg entries: Pair<String, Int>): Map<String, Int> =
        entries.associate { (word, value) -> key(word) to value }

    private val ENGLISH_UNITS = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen"
    )

    private val ENGLISH_TENS = listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")

    /** Hindi numbers are irregular, so every one up to 99 is listed in order. */
    private val HINDI = (
        "शून्य एक दो तीन चार पांच छह सात आठ नौ दस ग्यारह बारह तेरह चौदह पंद्रह सोलह सत्रह अठारह उन्नीस " +
            "बीस इक्कीस बाईस तेईस चौबीस पच्चीस छब्बीस सत्ताईस अट्ठाईस उनतीस " +
            "तीस इकतीस बत्तीस तैंतीस चौंतीस पैंतीस छत्तीस सैंतीस अड़तीस उनतालीस " +
            "चालीस इकतालीस बयालीस तैंतालीस चवालीस पैंतालीस छियालीस सैंतालीस अड़तालीस उनचास " +
            "पचास इक्यावन बावन तिरपन चौवन पचपन छप्पन सत्तावन अट्ठावन उनसठ " +
            "साठ इकसठ बासठ तिरसठ चौंसठ पैंसठ छियासठ सड़सठ अड़सठ उनहत्तर " +
            "सत्तर इकहत्तर बहत्तर तिहत्तर चौहत्तर पचहत्तर छिहत्तर सतहत्तर अठहत्तर उनासी " +
            "अस्सी इक्यासी बयासी तिरासी चौरासी पचासी छियासी सत्तासी अट्ठासी नवासी " +
            "नब्बे इक्यानवे बानवे तिरानवे चौरानवे पचानवे छियानवे सत्तानवे अट्ठानवे निन्यानवे"
        ).split(" ")

    private val TELUGU_UNITS = listOf(
        "సున్నా", "ఒకటి", "రెండు", "మూడు", "నాలుగు", "ఐదు", "ఆరు", "ఏడు", "ఎనిమిది", "తొమ్మిది", "పది",
        "పదకొండు", "పన్నెండు", "పదమూడు", "పద్నాలుగు", "పదిహేను", "పదహారు", "పదిహేడు", "పద్దెనిమిది", "పంతొమ్మిది"
    )

    private val TELUGU_TENS = listOf("ఇరవై", "ముప్పై", "నలభై", "యాభై", "అరవై", "డెబ్బై", "ఎనభై", "తొంభై")

    private val TEENS_AND_UNITS: Map<String, Int> = buildMap {
        ENGLISH_UNITS.forEachIndexed { value, word -> put(key(word), value) }
        HINDI.take(20).forEachIndexed { value, word -> put(key(word), value) }
        TELUGU_UNITS.forEachIndexed { value, word -> put(key(word), value) }
        putAll(words("oh" to 0, "पाँच" to 5, "छः" to 6, "पन्द्रह" to 15, "ఒక" to 1, "అయిదు" to 5, "పందొమ్మిది" to 19))
    }

    private val TENS: Map<String, Int> = buildMap {
        ENGLISH_TENS.forEachIndexed { index, word -> put(key(word), (index + 2) * 10) }
        TELUGU_TENS.forEachIndexed { index, word -> put(key(word), (index + 2) * 10) }
        putAll(words("ఎనబై" to 80, "తొంబై" to 90, "డెబై" to 70, "ముఫ్పై" to 30))
    }

    /** Hindi 20..99, and Telugu tens written together with their unit. */
    private val COMPOUNDS: Map<String, Int> = buildMap {
        HINDI.forEachIndexed { value, word -> if (value >= 20) put(key(word), value) }
        TELUGU_TENS.forEachIndexed { index, tens ->
            for (unit in 1..9) put(key(tens + TELUGU_UNITS[unit]), (index + 2) * 10 + unit)
        }
    }

    private val HUNDRED = setOf("hundred", "सौ", "వంద", "నూట", "నూటా", "వందల", "వందలు", "వందలా").map(::key).toSet()

    /** डेढ़ सौ is 150 and ढाई सौ is 250. */
    private val FRACTIONS = mapOf(key("सवा") to 1.25, key("डेढ़") to 1.5, key("ढाई") to 2.5)

    private val POINT = setOf("point", "पॉइंट", "पाइंट", "दशमलव", "పాయింట్").map(::key).toSet()

    private val OVER = setOf("by", "over", "bata", "बटा", "बाय", "बाई", "బై", "బటా").map(::key).toSet()

    private val MONTHS = listOf(
        "january", "february", "march", "april", "may", "june",
        "july", "august", "september", "october", "november", "december"
    ).toSet()

    private val DAYS = setOf("day", "days", "दिन", "दिनों", "రోజు", "రోజుల", "రోజులు").map(::key).toSet()

    /** Words that make "five days" a date ("in five days", "पांच दिन बाद") rather than a duration. */
    private val LATER = setOf("later", "बाद", "తర్వాత", "తరువాత").map(::key).toSet()

    private class Number(val whole: Int, val length: Int)

    private fun below100(keys: List<String>, at: Int): Number? {
        val first = keys.getOrNull(at) ?: return null
        TENS[first]?.let { tens ->
            val unit = keys.getOrNull(at + 1)?.let(TEENS_AND_UNITS::get)?.takeIf { it in 1..9 }
            return if (unit == null) Number(tens, 1) else Number(tens + unit, 2)
        }
        COMPOUNDS[first]?.let { return Number(it, 1) }
        TEENS_AND_UNITS[first]?.let { return Number(it, 1) }
        return null
    }

    private fun parse(keys: List<String>, at: Int): Number? {
        val first = keys.getOrNull(at) ?: return null
        val second = keys.getOrNull(at + 1)
        val multiplier = FRACTIONS[first] ?: TEENS_AND_UNITS[first]?.takeIf { it in 1..9 }?.toDouble()
        var hundreds: Int? = null
        var used = 0
        if (multiplier != null && second in HUNDRED) {
            hundreds = (multiplier * 100).toInt()
            used = 2
        } else if (first in HUNDRED) {
            hundreds = 100
            used = 1
        }
        if (hundreds != null) {
            val skip = if (keys.getOrNull(at + used) == "and") 1 else 0
            val rest = below100(keys, at + used + skip)?.takeIf { it.whole > 0 }
            return if (rest == null) Number(hundreds, used) else Number(hundreds + rest.whole, used + skip + rest.length)
        }
        // "one fifty" and "two ten" are how readings are usually said in English.
        if (first == "one" || first == "two") {
            val rest = below100(keys, at + 1)?.takeIf { it.whole >= 10 && keys[at + 1].all { c -> c in 'a'..'z' } }
            if (rest != null) return Number((if (first == "one") 100 else 200) + rest.whole, 1 + rest.length)
        }
        return below100(keys, at)
    }

    fun toDigits(text: String): String {
        val original = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val keys = original.map(::key)
        val out = ArrayList<String>()
        val numbers = ArrayList<Boolean>()
        var i = 0
        while (i < original.size) {
            val number = parse(keys, i)
            if (number == null) {
                out.add(original[i])
                numbers.add(original[i].all { it.isDigit() })
                i++
                continue
            }
            var written = number.whole.toString()
            var length = number.length
            val decimal = keys.getOrNull(i + length + 1)?.let(TEENS_AND_UNITS::get)?.takeIf { it in 0..9 }
            val hasDecimal = keys.getOrNull(i + length) in POINT && decimal != null
            if (hasDecimal) {
                written = "$written.$decimal"
                length += 2
            }
            val before = keys.getOrNull(i - 1)
            val after = keys.getOrNull(i + length)
            val later = after in DAYS && (before == "in" || before == "after" || keys.getOrNull(i + length + 1) in LATER)
            if (number.whole >= 10 || hasDecimal || before in OVER || after in OVER ||
                before in MONTHS || after in MONTHS || later
            ) {
                out.add(written)
                numbers.add(true)
            } else {
                for (index in i until i + length) {
                    out.add(original[index])
                    numbers.add(false)
                }
            }
            i += length
        }

        // "150 by 100" -> "150/100", only between two numbers.
        val joined = ArrayList<String>()
        var j = 0
        while (j < out.size) {
            val separator = out.getOrNull(j + 1)?.let(::key)
            if (numbers[j] && separator in OVER && numbers.getOrNull(j + 2) == true) {
                joined.add(out[j] + "/" + out[j + 2])
                j += 3
            } else {
                joined.add(out[j])
                j++
            }
        }
        return joined.joinToString(" ")
            .replace(CELSIUS, "$1 celsius")
            .replace(FAHRENHEIT, "$1 fahrenheit")
    }

    private val CELSIUS = Regex("""(\d)\s+(?:(?:degrees?|डिग्री|డిగ్రీల?)\s+)?(?:celsius|centigrade|सेल्सियस|సెల్సియస్|సెంటీగ్రేడ్)""")
    private val FAHRENHEIT = Regex("""(\d)\s+(?:(?:degrees?|डिग्री|డిగ్రీల?)\s+)?(?:fahrenheit|फारेनहाइट|ఫారెన్హీట్)""")
}
