package com.hc05.companion.core.ai.runtime

/**
 * Dependency-free UTF-8 JSON serializer and parser for Ollama `/api/chat` and `/api/tags`.
 * Ignores internal reasoning (`message.thinking`) and strips any inline thinking delimiters.
 */
internal object OllamaJsonCodec {

    private val THOUGHT_BLOCK_REGEX = Regex(
        pattern = "(?is)<\\|?thought\\|?>.*?<\\|?/thought\\|?>|<thinking>.*?</thinking>",
        options = setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )

    fun encodeChatRequest(
        model: String,
        messages: List<OllamaChatMessage>,
        disableThinking: Boolean,
        temperature: Double,
        maxTokens: Int
    ): String = buildString(512) {
        append('{')
        append("\"model\":"); appendJsonString(model); append(',')
        append("\"stream\":false,")
        append("\"think\":"); append(if (disableThinking) "false" else "true"); append(',')
        append("\"keep_alive\":\"10m\",")
        append("\"messages\":[")
        messages.forEachIndexed { index, msg ->
            if (index > 0) append(',')
            append("{\"role\":"); appendJsonString(msg.role)
            append(",\"content\":"); appendJsonString(msg.content)
            append('}')
        }
        append("],")
        append("\"options\":{\"temperature\":"); append(temperature)
        append(",\"num_ctx\":1024")
        append(",\"num_predict\":"); append(maxTokens).append('}')
        append('}')
    }

    fun decodeChatContent(rawJson: String): String {
        val root = parseObjectOrThrow(rawJson)
        val error = root["error"] as? String
        if (!error.isNullOrBlank()) {
            throw OllamaTransportException(OllamaErrorKind.HTTP_ERROR, error)
        }
        val messageObj = root["message"] as? Map<*, *>
        val rawContent = (messageObj?.get("content") as? String)
            ?: (root["response"] as? String)
            ?: ""
        val sanitized = stripThinkingArtifacts(rawContent).trim()
        if (sanitized.isEmpty()) {
            throw OllamaTransportException(
                OllamaErrorKind.EMPTY_RESPONSE,
                "Model returned an empty response."
            )
        }
        return sanitized
    }

    fun decodeTagsContainsModel(rawJson: String, targetModel: String): Boolean {
        val root = parseObjectOrThrow(rawJson)
        val models = root["models"] as? List<*> ?: return false
        val normalizedTarget = targetModel.trim().lowercase()
        if (normalizedTarget.isEmpty()) return false
        return models.any { item ->
            val map = item as? Map<*, *> ?: return@any false
            val name = (map["name"] as? String)?.trim()?.lowercase().orEmpty()
            val model = (map["model"] as? String)?.trim()?.lowercase().orEmpty()
            matchesModelTag(name, normalizedTarget) || matchesModelTag(model, normalizedTarget)
        }
    }

    internal fun matchesModelTag(candidate: String, target: String): Boolean {
        if (candidate.isEmpty()) return false
        if (candidate == target) return true
        return !target.contains(':') && candidate == "$target:latest"
    }

    internal fun stripThinkingArtifacts(text: String): String {
        return THOUGHT_BLOCK_REGEX.replace(text, "").trim()
    }

    private fun StringBuilder.appendJsonString(value: String) {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        append("\\u")
                        append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        append(ch)
                    }
                }
            }
        }
        append('"')
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseObjectOrThrow(rawJson: String): Map<String, Any?> {
        return try {
            val parser = JsonReader(rawJson)
            val parsed = parser.readValue()
            parsed as? Map<String, Any?>
                ?: throw OllamaTransportException(
                    OllamaErrorKind.INVALID_PAYLOAD,
                    "Expected JSON object from Ollama."
                )
        } catch (ex: OllamaTransportException) {
            throw ex
        } catch (t: Throwable) {
            throw OllamaTransportException(
                OllamaErrorKind.INVALID_PAYLOAD,
                "Malformed JSON response from Ollama: ${t.message}",
                t
            )
        }
    }

    private class JsonReader(private val input: String) {
        private var pos = 0

        fun readValue(): Any? {
            skipWhitespace()
            if (pos >= input.length) error("Unexpected end of JSON")
            return when (val ch = input[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't', 'f' -> readBoolean()
                'n' -> readNull()
                '-', in '0'..'9' -> readNumber()
                else -> error("Unexpected token '$ch' at $pos")
            }
        }

        private fun readObject(): Map<String, Any?> {
            pos++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (pos < input.length && input[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = readString()
                skipWhitespace()
                expect(':')
                val value = readValue()
                map[key] = value
                skipWhitespace()
                if (pos >= input.length) error("Unterminated object")
                when (input[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> error("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun readArray(): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (pos < input.length && input[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(readValue())
                skipWhitespace()
                if (pos >= input.length) error("Unterminated array")
                when (input[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> error("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun readString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < input.length) {
                val ch = input[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= input.length) error("Unterminated escape")
                        when (val esc = input[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > input.length) error("Invalid unicode escape")
                                val hex = input.substring(pos, pos + 4)
                                pos += 4
                                sb.append(hex.toInt(16).toChar())
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            error("Unterminated string")
        }

        private fun readBoolean(): Boolean {
            return if (input.startsWith("true", pos)) {
                pos += 4
                true
            } else if (input.startsWith("false", pos)) {
                pos += 5
                false
            } else {
                error("Invalid boolean at $pos")
            }
        }

        private fun readNull(): Any? {
            if (!input.startsWith("null", pos)) error("Invalid null at $pos")
            pos += 4
            return null
        }

        private fun readNumber(): Number {
            val start = pos
            while (pos < input.length && input[pos] in "0123456789-.+eE") {
                pos++
            }
            val raw = input.substring(start, pos)
            return if (raw.contains('.') || raw.contains('e', ignoreCase = true)) {
                raw.toDouble()
            } else {
                raw.toLongOrNull() ?: raw.toDouble()
            }
        }

        private fun skipWhitespace() {
            while (pos < input.length && input[pos].isWhitespace()) {
                pos++
            }
        }

        private fun expect(expected: Char) {
            if (pos >= input.length || input[pos] != expected) {
                error("Expected '$expected' at $pos")
            }
            pos++
        }
    }
}
