package com.hc05.companion.core.p2p

import java.security.PrivateKey
import java.security.PublicKey
import java.util.Base64

/**
 * End-of-shift package (`.amshift`), byte-compatible with backend/app/services/shift_package.py.
 * Package = JSON { header, sealed, signature }. sealed = nonce || AES-256-GCM(HKDF(ECDH(ephemeral, hub key), salt), body) with the
 * canonical header as authenticated data; signature = ECDSA-P256 by the phone's device key over header || sealed.
 * Pure JVM so it is unit-tested against the Python importer (see ShiftPackageCrossTest).
 */
class ShiftOp(val opId: String, val entityType: String, val entityId: String, val baseRevision: Int?, val payload: Map<String, Any?>) {
    fun toMap(): Map<String, Any?> = linkedMapOf("op_id" to opId, "entity_type" to entityType, "entity_id" to entityId, "base_revision" to baseRevision, "payload" to payload)
}

class ShiftPackageResult(val bytes: ByteArray, val packageId: String, val checksum: String, val opCount: Int)

class ShiftAck(val packageId: String, val checksum: String, val status: String, val applied: Int, val duplicate: Int, val conflict: Int, val rejected: Int)

object ShiftPackage {
    const val FORMAT_VERSION = 1
    private val info = "AAROGYAMITRA-SHIFT-V1".toByteArray()

    /** Python json.dumps(sort_keys=True, separators=(",", ":"), ensure_ascii=False) for the value types used here. */
    fun canonical(v: Any?): String = StringBuilder().also { write(it, v) }.toString()

    private fun write(sb: StringBuilder, v: Any?) {
        when (v) {
            null -> sb.append("null")
            is Boolean -> sb.append(if (v) "true" else "false")
            is Int, is Long -> sb.append(v.toString())
            is String -> str(sb, v)
            is Map<*, *> -> {
                sb.append('{')
                v.entries.sortedBy { it.key as String }.forEachIndexed { i, e -> if (i > 0) sb.append(','); str(sb, e.key as String); sb.append(':'); write(sb, e.value) }
                sb.append('}')
            }
            is List<*> -> { sb.append('['); v.forEachIndexed { i, x -> if (i > 0) sb.append(','); write(sb, x) }; sb.append(']') }
            else -> throw IllegalArgumentException("unsupported value in a shift package: ${v::class.simpleName}")
        }
    }

    private fun str(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) when {
            c == '"' -> sb.append("\\\"")
            c == '\\' -> sb.append("\\\\")
            c == '\n' -> sb.append("\\n")
            c == '\r' -> sb.append("\\r")
            c == '\t' -> sb.append("\\t")
            c == '\b' -> sb.append("\\b")
            c == '\u000c' -> sb.append("\\f")
            c < ' ' -> sb.append("\\u%04x".format(c.code))
            else -> sb.append(c)
        }
        sb.append('"')
    }

    fun fingerprint(publicDer: ByteArray) = Crypto.hex(Crypto.sha256(publicDer))
    private fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)
    private fun unhex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    fun build(hubPublicDerHex: String, deviceKey: PrivateKey, deviceId: String, orgCode: String, workerCode: String, shiftId: String,
              shiftDate: String, ops: List<ShiftOp>, createdAtIso: String, packageId: String = "PKG-" + Crypto.hex(Crypto.random(12))): ShiftPackageResult {
        val hubDer = unhex(hubPublicDerHex)
        val eph = Crypto.newKeyPair(); val salt = Crypto.random(16)
        val header = linkedMapOf<String, Any?>("v" to FORMAT_VERSION, "package_id" to packageId, "org" to orgCode, "worker" to workerCode, "device" to deviceId,
            "hub_fp" to fingerprint(hubDer), "eph" to Crypto.hex(eph.public.encoded), "salt" to Crypto.hex(salt), "created_at" to createdAtIso)
        val opMaps = ops.map { it.toMap() }
        val checksum = Crypto.hex(Crypto.sha256(canonical(linkedMapOf("shift_id" to shiftId, "shift_date" to shiftDate, "ops" to opMaps)).toByteArray()))
        val body = linkedMapOf("shift_id" to shiftId, "shift_date" to shiftDate, "ops" to opMaps, "checksum" to checksum)
        val key = Crypto.hkdf(Crypto.ecdh(eph.private, Crypto.publicKey(hubDer)), salt, info)
        val aad = canonical(header).toByteArray()
        val sealed = Crypto.seal(key, canonical(body).toByteArray(), aad)
        val signature = Crypto.sign(deviceKey, aad + sealed)
        val doc = canonical(linkedMapOf("header" to header, "sealed" to b64(sealed), "signature" to Crypto.hex(signature)))
        return ShiftPackageResult(doc.toByteArray(), packageId, checksum, ops.size)
    }

    /** Stable id: the same record content always gets the same op id, so exporting it twice cannot apply it twice. */
    fun opId(entityType: String, entityId: String, payload: Map<String, Any?>): String =
        "op-" + Crypto.hex(Crypto.sha256((entityType + "|" + entityId + "|" + canonical(payload)).toByteArray())).take(40)

    /** Verifies the hub's signature over every field except `signature` and `hub_fp`; returns the signed fields, or null. */
    fun verifySigned(doc: Map<String, Any?>, hubPublicDerHex: String): Map<String, Any?>? {
        val sig = doc["signature"] as? String ?: return null
        val body = doc.filterKeys { it != "signature" && it != "hub_fp" }
        return if (runCatching { Crypto.verify(Crypto.publicKey(unhex(hubPublicDerHex)), canonical(body).toByteArray(), unhex(sig)) }.getOrDefault(false)) body else null
    }

    /** Checks the hub's signed acknowledgement against the hub public key the phone was paired with. */
    fun verifyAck(ack: Map<String, Any?>, hubPublicDerHex: String): ShiftAck? {
        val sig = ack["signature"] as? String ?: return null
        val body = ack.filterKeys { it != "signature" && it != "hub_fp" }
        if (!Crypto.verify(Crypto.publicKey(unhex(hubPublicDerHex)), canonical(body).toByteArray(), unhex(sig))) return null
        fun n(k: String) = (ack[k] as Number).toInt()
        return ShiftAck(ack["package_id"] as String, ack["checksum"] as String, ack["status"] as String, n("applied"), n("duplicate"), n("conflict"), n("rejected"))
    }
}
