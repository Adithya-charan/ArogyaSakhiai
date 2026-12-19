package com.hc05.companion.core.p2p

/** Small strict JSON reader (objects, arrays, strings, integers/decimals, booleans, null) for the hub's replies. */
object Json {
    fun parse(text: String): Any? { val p = P(text); val v = p.value(); p.ws(); require(p.i == text.length) { "trailing data" }; return v }

    private class P(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun value(): Any? { ws(); require(i < s.length) { "unexpected end" }
            return when (val c = s[i]) {
                '{' -> obj(); '[' -> arr(); '"' -> str()
                't' -> lit("true", true); 'f' -> lit("false", false); 'n' -> lit("null", null)
                else -> if (c == '-' || c.isDigit()) num() else throw IllegalArgumentException("bad json")
            } }
        fun lit(w: String, v: Any?): Any? { require(s.startsWith(w, i)) { "bad literal" }; i += w.length; return v }
        fun num(): Any { val st = i; if (s[i] == '-') i++; while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++
            val t = s.substring(st, i); return t.toLongOrNull() ?: t.toDouble() }
        fun str(): String { i++; val sb = StringBuilder()
            while (true) { require(i < s.length) { "unterminated string" }; val c = s[i++]
                when (c) { '"' -> return sb.toString()
                    '\\' -> { when (val e = s[i++]) { 'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r'); 'b' -> sb.append('\b'); 'f' -> sb.append('\u000c')
                        'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }; '"', '\\', '/' -> sb.append(e); else -> throw IllegalArgumentException("bad escape") } }
                    else -> sb.append(c) } } }
        fun obj(): Map<String, Any?> { i++; val m = LinkedHashMap<String, Any?>(); ws(); if (s[i] == '}') { i++; return m }
            while (true) { ws(); val k = str(); ws(); require(s[i++] == ':') { "expected :" }; m[k] = value(); ws()
                when (s[i++]) { ',' -> continue; '}' -> return m; else -> throw IllegalArgumentException("expected , or }") } } }
        fun arr(): List<Any?> { i++; val l = ArrayList<Any?>(); ws(); if (s[i] == ']') { i++; return l }
            while (true) { l += value(); ws(); when (s[i++]) { ',' -> continue; ']' -> return l; else -> throw IllegalArgumentException("expected , or ]") } } }
    }
}
