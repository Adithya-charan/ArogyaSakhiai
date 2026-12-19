package com.hc05.companion.core.p2p

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

class HubException(val code: Int, message: String) : Exception(message)

/**
 * Talks to the ANM hub's FastAPI service. Only the authenticated API is reachable (never the database). Over https the hub's
 * certificate is checked by its SHA-256 fingerprint, which the phone stored when it was paired (no public CA is involved).
 */
class HubClient(private val baseUrl: String, private val pinnedCertSha256Hex: String? = null, private val timeoutMs: Int = 8000) {
    private fun open(path: String, method: String): HttpURLConnection {
        val c = URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection
        c.requestMethod = method; c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs
        if (c is HttpsURLConnection && pinnedCertSha256Hex != null) {
            val pin = pinnedCertSha256Hex.lowercase()
            val tm = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = throw java.security.cert.CertificateException("no client auth")
                override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                    val fp = Crypto.hex(MessageDigest.getInstance("SHA-256").digest(chain[0].encoded))
                    if (fp != pin) throw java.security.cert.CertificateException("hub certificate does not match the paired hub")
                }
                override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
            }
            c.sslSocketFactory = SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), null) }.socketFactory
            c.hostnameVerifier = HostnameVerifier { _, _ -> true }   // identity is the pinned certificate, not a DNS name
        }
        return c
    }

    private fun call(path: String, method: String, body: ByteArray?, contentType: String, token: String?): Any? {
        val c = open(path, method)
        if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", contentType); c.outputStream.use { it.write(body) } }
        val code = c.responseCode
        val text = (if (code < 400) c.inputStream else c.errorStream)?.use { s -> ByteArrayOutputStream().also { s.copyTo(it) }.toString("UTF-8") } ?: ""
        if (code >= 400) {
            val detail = runCatching { (Json.parse(text) as Map<*, *>)["detail"] }.getOrNull()
            val msg = when (detail) { is Map<*, *> -> detail["message"]?.toString(); is String -> detail; else -> null } ?: "the hub refused the request"
            throw HubException(code, msg)
        }
        return if (text.isBlank()) null else Json.parse(text)
    }

    private fun json(s: String) = s.toByteArray()
    @Suppress("UNCHECKED_CAST") private fun obj(v: Any?) = v as Map<String, Any?>

    fun hubPublicKeyHex(): String = obj(call("/v1/shifts/hub-key", "GET", null, "", null))["public_key_hex"] as String

    /** One-time enrolment: the phone proves it holds its private key by signing the code, device id and public key. */
    fun enrol(identity: DeviceIdentity, enrolmentCode: String) {
        val pub = Crypto.hex(identity.publicBytes)
        val code = enrolmentCode.uppercase().filter { it.isLetterOrDigit() }
        val sig = Crypto.hex(Crypto.sign(identity.keys.private, "AAROGYAMITRA-ENROL-V1|${identity.deviceId}|$pub|$code".toByteArray()))
        call("/v1/auth/enrol", "POST", json("""{"enrolment_code":"$enrolmentCode","device_id":"${identity.deviceId}","public_key_hex":"$pub","signature":"$sig"}"""), "application/json", null)
    }

    fun login(identity: DeviceIdentity): String {
        val ch = obj(call("/v1/auth/challenge", "POST", json("""{"device_id":"${identity.deviceId}"}"""), "application/json", null))["challenge"] as String
        val sig = Crypto.hex(Crypto.sign(identity.keys.private, "AAROGYAMITRA-AUTH-V1|${identity.deviceId}|$ch".toByteArray()))
        return obj(call("/v1/auth/token", "POST", json("""{"device_id":"${identity.deviceId}","challenge":"$ch","signature":"$sig"}"""), "application/json", null))["access_token"] as String
    }

    /** Sends a sealed package. The reply's `acknowledgement` is signed by the hub; the caller must verify it before trusting it. */
    fun importShift(token: String, pkg: ByteArray): Map<String, Any?> = obj(call("/v1/shifts/import", "POST", pkg, "application/octet-stream", token))

    /** Signed review receipt for one of this phone's packages (what the ANM did with it). Verify with [ShiftPackage.verifySigned]. */
    fun receipt(token: String, packageId: String): Map<String, Any?> = obj(call("/v1/shifts/receipt/" + java.net.URLEncoder.encode(packageId, "UTF-8"), "GET", null, "", token))

    /** Ask the hub's local model. The reply names its own source (`mode`, `source_label`); the caller shows that label unchanged. */
    fun ask(token: String, question: String): Map<String, Any?> = obj(call("/v1/ask", "POST", ShiftPackage.canonical(mapOf("question" to question)).toByteArray(), "application/json", token))

    fun submissions(token: String): List<Map<String, Any?>> = (obj(call("/v1/shifts", "GET", null, "", token))["submissions"] as List<*>).map { obj(it) }
}
