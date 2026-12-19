package com.hc05.companion.core.h5

/** Small dependency-free JSON reader for the bundled engine data (objects, arrays, strings, numbers, booleans, null). */
internal class MiniJson(private val s: String) {
    private var i = 0

    fun parse(): Any? {
        val v = value()
        skip()
        require(i == s.length) { "trailing data at $i" }
        return v
    }

    private fun skip() { while (i < s.length && s[i].isWhitespace()) i++ }

    private fun value(): Any? {
        skip()
        return when (val c = s[i]) {
            '{' -> obj()
            '[' -> arr()
            '"' -> str()
            't' -> { i += 4; true }
            'f' -> { i += 5; false }
            'n' -> { i += 4; null }
            else -> if (c == '-' || c.isDigit()) num() else error("unexpected '$c' at $i")
        }
    }

    private fun obj(): Map<String, Any?> {
        val m = LinkedHashMap<String, Any?>()
        i++; skip()
        if (s[i] == '}') { i++; return m }
        while (true) {
            skip(); val k = str(); skip(); i++ // ':'
            m[k] = value(); skip()
            if (s[i] == ',') { i++; continue }
            i++; return m
        }
    }

    private fun arr(): List<Any?> {
        val l = ArrayList<Any?>()
        i++; skip()
        if (s[i] == ']') { i++; return l }
        while (true) {
            l.add(value()); skip()
            if (s[i] == ',') { i++; continue }
            i++; return l
        }
    }

    private fun str(): String {
        val sb = StringBuilder()
        i++
        while (true) {
            val c = s[i++]
            when (c) {
                '"' -> return sb.toString()
                '\\' -> when (val e = s[i++]) {
                    'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                    'b' -> sb.append('\b'); 'f' -> sb.append('\u000c')
                    'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                    else -> sb.append(e)
                }
                else -> sb.append(c)
            }
        }
    }

    private fun num(): Double {
        val st = i
        while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
        return s.substring(st, i).toDouble()
    }
}

@Suppress("UNCHECKED_CAST")
internal fun Any?.asMap() = this as Map<String, Any?>
@Suppress("UNCHECKED_CAST")
internal fun Any?.asList() = this as List<Any?>
@Suppress("UNCHECKED_CAST")
internal fun Any?.asStrings() = (this as List<Any?>).map { it as String }
