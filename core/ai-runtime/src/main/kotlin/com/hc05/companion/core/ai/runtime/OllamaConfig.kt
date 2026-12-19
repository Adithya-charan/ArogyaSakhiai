package com.hc05.companion.core.ai.runtime

import java.net.URI

/**
 * Configuration for the debug-only host Ollama endpoint.
 * Intentionally isolated in `:core:ai-runtime` so the HTTP transport can later
 * be swapped out for an Android-native inference runtime without touching UI code.
 */
data class OllamaConfig(
    val enabled: Boolean = false,
    val baseUrl: String = DEFAULT_EMULATOR_BASE_URL,
    val modelId: String = DEFAULT_MODEL_ID,
    val connectTimeoutMs: Int = 5_000,
    val readTimeoutMs: Int = 45_000,
    val healthCheckTimeoutMs: Int = 2_500,
    val disableThinking: Boolean = true,
    val temperature: Double = 0.2,
    val maxTokens: Int = 192,
    val numCtx: Int = 1024,
    val keepAlive: String = "10m"
) {
    fun normalizedBaseUrl(): String = baseUrl.trim().trimEnd('/')

    fun isEndpointAllowed(): Boolean = isAllowedLocalOllamaUrl(normalizedBaseUrl())

    companion object {
        const val DEFAULT_EMULATOR_BASE_URL = "http://10.0.2.2:11434"
        const val DEFAULT_MODEL_ID = "gemma4:e2b"

        /**
         * Restricts connections to local emulator host, loopback, or private RFC1918 LAN
         * addresses so debug tooling never connects to public cloud endpoints.
         */
        fun isAllowedLocalOllamaUrl(rawUrl: String): Boolean {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return false
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
            val scheme = uri.scheme?.lowercase() ?: return false
            if (scheme != "http" && scheme != "https") return false
            val host = uri.host?.lowercase()?.trim('[', ']') ?: return false
            if (host in LOCAL_HOSTS) return true
            return isPrivateIpv4(host)
        }

        private val LOCAL_HOSTS = setOf(
            "10.0.2.2",
            "10.0.3.2",
            "localhost",
            "127.0.0.1",
            "::1"
        )

        private fun isPrivateIpv4(host: String): Boolean {
            val parts = host.split('.')
            if (parts.size != 4) return false
            val octets = parts.map { it.toIntOrNull() ?: return false }
            if (octets.any { it !in 0..255 }) return false
            return when {
                octets[0] == 10 -> true
                octets[0] == 192 && octets[1] == 168 -> true
                octets[0] == 172 && octets[1] in 16..31 -> true
                else -> false
            }
        }
    }
}
