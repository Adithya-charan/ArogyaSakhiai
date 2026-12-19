package com.hc05.companion.core.p2p

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/** Plain key/value payload inside the encrypted envelope. Strict: limits on counts and lengths, no nesting. */
object Payload {
    fun encode(m: Map<String, String>): ByteArray { val b = ByteArrayOutputStream(); val o = DataOutputStream(b); o.writeInt(m.size); m.forEach { (k, v) -> o.writeUTF(k); o.writeUTF(v) }; return b.toByteArray() }
    fun decode(bytes: ByteArray): Map<String, String> = try {
        val i = DataInputStream(ByteArrayInputStream(bytes)); val n = i.readInt(); require(n in 0..32)
        val out = LinkedHashMap<String, String>(); repeat(n) { out[i.readUTF()] = i.readUTF() }
        if (i.available() != 0) throw RejectedMessage("trailing bytes in payload"); out
    } catch (e: RejectedMessage) { throw e } catch (e: Exception) { throw RejectedMessage("malformed payload") }
}

/** Synthetic referral exchanged between ASHA and ANM phones. memberRef is an opaque register id, never a name. */
data class ReferralPayload(val referralId: String, val memberRef: String, val reason: String, val protocolSection: String?, val urgent: Boolean, val createdAt: Long, val creatorWorkerId: String) {
    fun toBytes() = Payload.encode(mapOf("referralId" to referralId, "memberRef" to memberRef, "reason" to reason, "section" to (protocolSection ?: ""), "urgent" to urgent.toString(), "createdAt" to createdAt.toString(), "creator" to creatorWorkerId))
    companion object {
        private val ID = Regex("[A-Za-z0-9_-]{3,64}"); private val SECTION = Regex("[A-Z]{2,4}-\\d+(\\.\\d+)*")
        fun parse(bytes: ByteArray): ReferralPayload {
            val m = Payload.decode(bytes)
            fun req(k: String) = m[k] ?: throw RejectedMessage("missing field $k")
            val id = req("referralId"); val ref = req("memberRef"); val reason = req("reason"); val sec = req("section"); val creator = req("creator")
            if (!ID.matches(id) || !ID.matches(ref) || !ID.matches(creator)) throw RejectedMessage("bad identifier")
            if (reason.isBlank() || reason.length > 400) throw RejectedMessage("bad reason")
            if (sec.isNotEmpty() && !SECTION.matches(sec)) throw RejectedMessage("bad protocol section")
            val urgent = req("urgent").toBooleanStrictOrNull() ?: throw RejectedMessage("bad urgent flag")
            val at = req("createdAt").toLongOrNull() ?: throw RejectedMessage("bad createdAt")
            return ReferralPayload(id, ref, reason, sec.ifEmpty { null }, urgent, at, creator)
        }
    }
}

private val PAYLOAD_ID = Regex("[A-Za-z0-9_-]{3,64}")
private fun Map<String, String>.required(k: String) = this[k] ?: throw RejectedMessage("missing field $k")
private fun Map<String, String>.id(k: String) = required(k).also { if (!PAYLOAD_ID.matches(it)) throw RejectedMessage("bad identifier") }
private fun Map<String, String>.time(k: String) = required(k).toLongOrNull() ?: throw RejectedMessage("bad $k")

/** An ANM's reply to the ASHA who sent a referral: it was seen, or it was reviewed. Travels as FOLLOW_UP_UPDATE. */
data class ReferralStatusPayload(val referralId: String, val status: ReferralStatus, val at: Long, val by: String) {
    fun toBytes() = Payload.encode(mapOf("referralId" to referralId, "status" to status.name, "at" to at.toString(), "by" to by))
    companion object {
        fun parse(bytes: ByteArray): ReferralStatusPayload {
            val m = Payload.decode(bytes)
            val status = when (m.required("status")) {
                ReferralStatus.ACKNOWLEDGED.name -> ReferralStatus.ACKNOWLEDGED
                ReferralStatus.REVIEWED.name -> ReferralStatus.REVIEWED
                else -> throw RejectedMessage("bad referral status")
            }
            return ReferralStatusPayload(m.id("referralId"), status, m.time("at"), m.id("by"))
        }
    }
}

/** What happened after a referral. A fixed list, so no free text about a patient travels with it. */
enum class FollowUpAction { REACHED_FACILITY, DID_NOT_GO, VISITED_AT_HOME, NEEDS_HOME_VISIT }

data class FollowUpPayload(val eventId: String, val referralId: String, val action: FollowUpAction, val at: Long, val by: String) {
    fun toBytes() = Payload.encode(mapOf("eventId" to eventId, "referralId" to referralId, "action" to action.name, "at" to at.toString(), "by" to by))
    companion object {
        fun parse(bytes: ByteArray): FollowUpPayload {
            val m = Payload.decode(bytes)
            val action = FollowUpAction.values().firstOrNull { it.name == m.required("action") } ?: throw RejectedMessage("bad follow-up action")
            return FollowUpPayload(m.id("eventId"), m.id("referralId"), action, m.time("at"), m.id("by"))
        }
    }
}

/** A change to what is known about one household member. [baseRevision] is the revision the sender had seen when writing it. */
data class HouseholdUpdatePayload(val updateId: String, val entityId: String, val revision: Int, val baseRevision: Int, val data: String, val at: Long, val by: String) {
    fun toBytes() = Payload.encode(mapOf("updateId" to updateId, "entityId" to entityId, "revision" to revision.toString(), "baseRevision" to baseRevision.toString(), "data" to data, "at" to at.toString(), "by" to by))
    companion object {
        fun parse(bytes: ByteArray): HouseholdUpdatePayload {
            val m = Payload.decode(bytes)
            val revision = m.required("revision").toIntOrNull() ?: throw RejectedMessage("bad revision")
            val base = m.required("baseRevision").toIntOrNull() ?: throw RejectedMessage("bad baseRevision")
            if (base < 0 || revision <= base) throw RejectedMessage("bad revision order")
            val data = m.required("data")
            if (data.isBlank() || data.length > 400) throw RejectedMessage("bad update text")
            return HouseholdUpdatePayload(m.id("updateId"), m.id("entityId"), revision, base, data, m.time("at"), m.id("by"))
        }
    }
}

/** The harmless diagnostic message used to prove a raw TCP path over Wi-Fi Direct (spec text kept verbatim). */
object ConnectionTest {
    const val JSON = "{\"type\":\"CONNECTION_TEST\",\"message_id\":\"test-001\",\"message\":\"Aarogyamitra offline connection successful\"}"
    fun isValid(s: String) = s.length < 300 && Regex("\\{\\s*\"type\"\\s*:\\s*\"CONNECTION_TEST\"\\s*,\\s*\"message_id\"\\s*:\\s*\"[A-Za-z0-9_-]{1,40}\"\\s*,\\s*\"message\"\\s*:\\s*\"[^\"\\\\]{1,120}\"\\s*\\}").matches(s.trim())
    fun messageId(s: String) = Regex("\"message_id\"\\s*:\\s*\"([^\"]+)\"").find(s)?.groupValues?.get(1)
}

/**
 * A short notice or suggestion from an ANM to an ASHA (message type NOTICE). Plain text only, with hard limits; the ASHA phone shows it as a pop-up.
 * Free text is allowed but the screen that writes it tells the ANM not to put a patient's name or phone number in it.
 */
data class NoticePayload(val noticeId: String, val title: String, val body: String, val important: Boolean, val at: Long, val by: String) {
    fun toBytes() = Payload.encode(mapOf("noticeId" to noticeId, "title" to title, "body" to body, "important" to important.toString(), "at" to at.toString(), "by" to by))
    companion object {
        const val MAX_TITLE = 80; const val MAX_BODY = 600
        fun parse(bytes: ByteArray): NoticePayload {
            val m = Payload.decode(bytes)
            val title = m.required("title").trim(); val body = m.required("body").trim()
            if (title.isEmpty() || title.length > MAX_TITLE) throw RejectedMessage("bad notice title")
            if (body.isEmpty() || body.length > MAX_BODY) throw RejectedMessage("bad notice text")
            if (title.any { it.isISOControl() } || body.any { it.isISOControl() && it != '\n' }) throw RejectedMessage("control characters in notice")
            val important = m.required("important").toBooleanStrictOrNull() ?: throw RejectedMessage("bad important flag")
            return NoticePayload(m.id("noticeId"), title, body, important, m.time("at"), m.id("by"))
        }
    }
}
