package com.hc05.companion.core.h5

import java.text.Normalizer

/**
 * Python `re` -> Java regex. Python's \w, \b and \d are Unicode-aware but do not include combining marks;
 * Java's defaults differ, so those escapes are rewritten to explicit classes. Keeps both engines on one rule table.
 */
internal fun pyRegex(src: String): Regex = Regex(pySource(src))

internal fun pySource(src: String): String {
    val w = "\\p{L}\\p{N}_"
    val out = StringBuilder()
    var inClass = false
    var i = 0
    while (i < src.length) {
        val c = src[i]
        if (c == '\\' && i + 1 < src.length) {
            val n = src[i + 1]
            when {
                n == 'w' -> out.append(if (inClass) w else "[$w]")
                n == 'W' && !inClass -> out.append("[^$w]")
                n == 'd' -> out.append("\\p{Nd}")
                n == 'D' && !inClass -> out.append("\\P{Nd}")
                n == 'b' && !inClass -> out.append("(?:(?<=[$w])(?![$w])|(?<![$w])(?=[$w]))")
                else -> out.append(c).append(n)
            }
            i += 2
            continue
        }
        if (!inClass && c == '[') {
            inClass = true; out.append(c)
            if (i + 1 < src.length && src[i + 1] == '^') { out.append('^'); i++ }
            if (i + 1 < src.length && src[i + 1] == ']') { out.append("\\]"); i++ }
        } else if (inClass && c == '[') out.append("\\[")
        else if (inClass && c == ']') { inClass = false; out.append(c) }
        else out.append(c)
        i++
    }
    return out.toString()
}

object TextNorm {
    private val FOLDS = listOf("aa" to "a", "ee" to "i", "oo" to "u", "ii" to "i", "uu" to "u")
    private val ZW = setOf('​', '‌', '‍', '⁠', '﻿')
    private val SAAL = listOf(
        pyRegex("(\\d)\\s*(?:varshachya|varshanchya|varshacha|varshachi|varshancha)\\b") to "$1 saal ka",
        pyRegex("(\\d)\\s*(?:mahinyachya|mahinyanchya|mahinyacha|mahinyachi)\\b") to "$1 mahine ka",
        pyRegex("(\\d)\\s*(?:divsachya|divsanchya|divsacha)\\b") to "$1 din ka",
        pyRegex("(\\d)\\s*(?:సంవత్సరాల|ఏళ్ల|ఏళ్ళ)") to "$1 saal ka",
        pyRegex("(\\d)\\s*(?:నెలల)") to "$1 mahine ka",
        pyRegex("(\\d)\\s*(?:రోజుల)") to "$1 din ka",
    )
    private val WS = Regex("\\s+")

    private fun mapChar(c: Char): String? {
        if (c in ZW || c == '़') return null
        if (c == 'ँ') return "ं"
        val dev = "०१२३४५६७८९".indexOf(c); if (dev >= 0) return dev.toString()
        val tel = "౦౧౨౩౪౫౬౭౮౯".indexOf(c); if (tel >= 0) return tel.toString()
        val ben = "০১২৩৪৫৬৭৮৯".indexOf(c); if (ben >= 0) return ben.toString()
        return c.toString()
    }

    fun fold(text: String): String {
        val n = Normalizer.normalize(text, Normalizer.Form.NFKC)
        val sb = StringBuilder(n.length)
        for (c in n) mapChar(c)?.let { sb.append(it) }
        var t = sb.toString().lowercase()
        t = t.replace('’', '\'').replace('‘', '\'').replace('–', '-').replace('—', '-').replace('−', '-')
        t = t.replace("°", " degree ").replace("℃", " c ").replace("℉", " f ")
        for ((a, b) in FOLDS) t = t.replace(a, b)
        for ((re, rep) in SAAL) t = re.replace(t, rep)
        return WS.replace(t, " ").trim()
    }

    // ------------------------------------------------------------------ negation
    val NEG_WORDS = setOf("nahi", "nahin", "nhi", "nahi.", "nai", "no", "not", "never", "without", "bina", "nahee",
        "नहीं", "नही", "नहि", "లేదు", "లేవు", "కాదు", "illa", "illai", "naahi", "nako", "nahiye",
        "n't", "isnt", "isn't", "dont", "don't", "doesnt", "doesn't", "didnt", "didn't", "nil", "zero")
    private val CLAUSE_BREAK = pyRegex("[,;.?!]|\\b(?:par|lekin|magar|but|however|aur|jabki|though|although|baki|baaki|baki)\\b|पर |लेकिन|मगर")
    private val TOKEN = Regex("[\\p{L}\\p{N}]+(?:'[a-z]+)?|[ऀ-ॿఀ-౿ঀ-৿]+")

    fun tokens(text: String): List<String> = TOKEN.findAll(text).map { it.value }.toList()

    fun negated(text: String, start: Int, end: Int, before: Int = 2, after: Int = 3): Boolean {
        var cstart = 0
        for (m in CLAUSE_BREAK.findAll(text.substring(0, start))) cstart = m.range.last + 1
        val m2 = CLAUSE_BREAK.find(text, end)
        val cend = m2?.range?.first ?: text.length
        val left = tokens(text.substring(cstart, start)).takeLast(before)
        val right = tokens(text.substring(end, maxOf(end, cend))).take(after)
        return (left + right).any { it in NEG_WORDS || it.endsWith("n't") }
    }

    // ------------------------------------------------------------------ numbers
    data class Quantity(val value: Double, val unit: String, val start: Int, val end: Int, val value2: Double? = null)

    private val WORDNUM = linkedMapOf("one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8,
        "nine" to 9, "ten" to 10, "ek" to 1, "do" to 2, "teen" to 3, "char" to 4, "paanch" to 5, "panch" to 5,
        "chhe" to 6, "che" to 6, "saat" to 7, "sat" to 7, "aath" to 8, "nau" to 9, "das" to 10)

    private val UNIT = mapOf(
        "din" to "day", "days" to "day", "day" to "day", "dino" to "day", "divas" to "day", "दिन" to "day", "రోజు" to "day", "రోజుల" to "day",
        "hafte" to "week", "hafta" to "week", "haphte" to "week", "week" to "week", "weeks" to "week", "wk" to "week", "wks" to "week",
        "हफ्ते" to "week", "हफ़्ते" to "week", "सप्ताह" to "week", "వారాల" to "week", "వారం" to "week", "aathvade" to "week",
        "mahine" to "month", "mahina" to "month", "mahino" to "month", "mahinay" to "month", "month" to "month", "months" to "month",
        "mo" to "month", "महीने" to "month", "महीना" to "month", "माह" to "month", "నెల" to "month", "నెలల" to "month", "mahinyache" to "month",
        "saal" to "year", "sal" to "year", "sala" to "year", "years" to "year", "year" to "year", "yr" to "year", "yrs" to "year",
        "varsh" to "year", "varshachya" to "year", "varsha" to "year", "वर्ष" to "year", "साल" to "year", "సంవత్సర" to "year", "ఏళ్ల" to "year",
        "ghante" to "hour", "ghanta" to "hour", "ghantey" to "hour", "hour" to "hour", "hours" to "hour", "hr" to "hour", "hrs" to "hour",
        "घंटे" to "hour", "घण्टे" to "hour", "గంటల" to "hour",
        "minute" to "minute", "minutes" to "minute", "min" to "minute", "mins" to "minute", "mint" to "minute", "minat" to "minute",
        "मिनट" to "minute", "నిమిషాల" to "minute",
        "kg" to "kg", "kilo" to "kg", "kgs" to "kg", "किलो" to "kg", "కిలో" to "kg",
        "gram" to "g", "grams" to "g", "gm" to "g", "g" to "g", "ग्राम" to "g",
    )
    private val NUM = "(\\d+(?:\\.\\d+)?)"
    private val QTY = pyRegex("$NUM(?:\\s*(?:-|to|se|ya|or)\\s*$NUM)?\\s*([a-zऀ-ॿఀ-౿]+)")
    private val WORDQTY = pyRegex("\\b(" + WORDNUM.keys.joinToString("|") + ")\\s+([a-z]+)\\b")
    private val NON_ASCII_UNITS = UNIT.keys.filter { !it.all { c -> c.code < 128 } }.sortedByDescending { it.length }

    private fun unit(word: String): String? {
        UNIT[word]?.let { return it }
        if (word.all { it.code < 128 }) return null
        for (k in NON_ASCII_UNITS) if (word.startsWith(k)) return UNIT[k]
        return null
    }

    fun quantities(text: String): List<Quantity> {
        val out = ArrayList<Quantity>()
        for (m in QTY.findAll(text)) {
            val u = unit(m.groupValues[3]) ?: continue
            out.add(Quantity(m.groupValues[1].toDouble(), u, m.range.first, m.range.last + 1, m.groupValues[2].takeIf { it.isNotEmpty() }?.toDouble()))
        }
        for (m in WORDQTY.findAll(text)) {
            val u = UNIT[m.groupValues[2]] ?: continue
            out.add(Quantity(WORDNUM[m.groupValues[1]]!!.toDouble(), u, m.range.first, m.range.last + 1))
        }
        return out.sortedBy { it.start }
    }

    fun toDays(q: Quantity): Double {
        val f = when (q.unit) { "day" -> 1.0; "week" -> 7.0; "month" -> 30.4; "year" -> 365.25; else -> return Double.NaN }
        return q.value * f
    }

    private val BP = pyRegex("(?<![\\d./])(\\d{2,3})\\s*(?:/|\\\\|by|bye|upon|over|ke upar|per|x)\\s*(\\d{2,3})(?![\\d/])")
    fun bloodPressures(text: String): List<Pair<Int, Int>> = BP.findAll(text).mapNotNull {
        val s = it.groupValues[1].toInt(); val d = it.groupValues[2].toInt()
        if (s in 60..300 && d in 30..200 && s > d) s to d else null
    }.toList()

    private val TEMP = pyRegex("(?<![\\d./])(\\d{2,3}(?:\\.\\d)?)\\s*(degree|deg|f\\b|c\\b|fahrenheit|celsius|farenheit|digri)?")
    private val TEMP_CTX = pyRegex("temp|bukhar|fever|thermometer|taap|degree|tapman|बुखार|ज्वर|జ్వర")
    fun temperaturesC(text: String): List<Double> {
        val out = ArrayList<Double>()
        for (m in TEMP.findAll(text)) {
            val v = m.groupValues[1].toDoubleOrNull() ?: continue
            val unit = m.groupValues[2]
            val near = text.substring(maxOf(0, m.range.first - 40), minOf(text.length, m.range.last + 1 + 25))
            if (!(TEMP_CTX.containsMatchIn(near) || unit.isNotEmpty())) continue
            if (v in 34.0..43.0) out.add(v)
            else if (v in 93.0..109.0) out.add(Math.round((v - 32) * 5 / 9 * 100) / 100.0)
        }
        return out
    }

    private val BR1 = pyRegex("(\\d{2,3})\\s*(?:breaths?|saans|sans|per\\s*min|/\\s*min|bar|baar|times)")
    private val BR2 = pyRegex("(?:saans|sans|breath\\w*|respirat\\w*|\\brr\\b|rate)\\D{0,25}?(\\d{2,3})(?!\\s*(?:din|day|week|hafte|mahin|saal|year|kg|/))")
    fun breathRates(text: String): List<Int> {
        val out = ArrayList<Int>()
        for (m in BR1.findAll(text)) out.add(m.groupValues[1].toInt())
        for (m in BR2.findAll(text)) out.add(m.groupValues[1].toInt())
        return out.filter { it in 10..150 }
    }

    fun weightsKg(text: String): List<Double> {
        val out = ArrayList<Double>()
        for (q in quantities(text)) {
            if (q.unit == "kg") out.add(q.value) else if (q.unit == "g" && q.value >= 400) out.add(q.value / 1000)
        }
        return out
    }
}
