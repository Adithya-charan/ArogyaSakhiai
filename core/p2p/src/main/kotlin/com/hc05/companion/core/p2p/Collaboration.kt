package com.hc05.companion.core.p2p

/** What each role may do. Configurable: pass a different map to change it. */
enum class Permission { CREATE_REFERRAL, SEND_HOUSEHOLD_UPDATE, ACK_REFERRAL, REVIEW_REFERRAL, REVIEW_CONFLICT, SEND_PROTOCOL_PACKAGE, RECEIVE_PROTOCOL_PACKAGE, SEND_LEARNING, EDIT_OWN_RECORDS, EDIT_OTHERS_RECORDS, SEND_NOTICE }

class RolePolicy(private val grants: Map<Role, Set<Permission>> = DEFAULT) {
    fun can(role: Role, p: Permission) = p in grants[role].orEmpty()
    /** A worker edits only records they own, unless the role carries EDIT_OTHERS_RECORDS. */
    fun canEdit(role: Role, ownerWorkerId: String, actorWorkerId: String) =
        if (ownerWorkerId == actorWorkerId) can(role, Permission.EDIT_OWN_RECORDS) else can(role, Permission.EDIT_OTHERS_RECORDS)
    companion object {
        val DEFAULT = mapOf(
            Role.ASHA to setOf(Permission.CREATE_REFERRAL, Permission.SEND_HOUSEHOLD_UPDATE, Permission.EDIT_OWN_RECORDS, Permission.RECEIVE_PROTOCOL_PACKAGE, Permission.SEND_LEARNING),
            Role.ANM to setOf(Permission.ACK_REFERRAL, Permission.REVIEW_REFERRAL, Permission.REVIEW_CONFLICT, Permission.SEND_PROTOCOL_PACKAGE, Permission.RECEIVE_PROTOCOL_PACKAGE, Permission.SEND_LEARNING, Permission.SEND_HOUSEHOLD_UPDATE, Permission.EDIT_OWN_RECORDS, Permission.SEND_NOTICE),
        )
    }
}

enum class ReferralStatus { DRAFT, PENDING_TRANSFER, TRANSFERRING, DELIVERED, ACKNOWLEDGED, REVIEWED, FAILED }

class IllegalTransition(msg: String) : Exception(msg)

/** Delivered/acknowledged mean "the ANM's phone has it"; only REVIEWED is a clinical review, and none implies patient arrival. */
object ReferralFlow {
    private val allowed = mapOf(
        ReferralStatus.DRAFT to setOf(ReferralStatus.PENDING_TRANSFER),
        ReferralStatus.PENDING_TRANSFER to setOf(ReferralStatus.TRANSFERRING, ReferralStatus.FAILED),
        ReferralStatus.TRANSFERRING to setOf(ReferralStatus.DELIVERED, ReferralStatus.PENDING_TRANSFER, ReferralStatus.FAILED),
        ReferralStatus.DELIVERED to setOf(ReferralStatus.ACKNOWLEDGED),
        ReferralStatus.ACKNOWLEDGED to setOf(ReferralStatus.REVIEWED),
        ReferralStatus.FAILED to setOf(ReferralStatus.PENDING_TRANSFER),
    )
    fun next(from: ReferralStatus, to: ReferralStatus, role: Role, policy: RolePolicy = RolePolicy()): ReferralStatus {
        if (to !in allowed[from].orEmpty()) throw IllegalTransition("$from -> $to")
        if (to == ReferralStatus.ACKNOWLEDGED && !policy.can(role, Permission.ACK_REFERRAL)) throw IllegalTransition("role $role cannot acknowledge")
        if (to == ReferralStatus.REVIEWED && !policy.can(role, Permission.REVIEW_REFERRAL)) throw IllegalTransition("role $role cannot review")
        return to
    }
}

/** One household/follow-up event. Revisions chain: [baseRevision] is the revision the sender had seen. */
data class UpdateEvent(val updateId: String, val entityId: String, val senderWorkerId: String, val timestamp: Long,
                       val revision: Int, val baseRevision: Int, val kind: String, val data: String, val provenance: String)

data class Conflict(val entityId: String, val versions: List<UpdateEvent>, var resolved: Boolean = false, var resolvedBy: String? = null, var chosenUpdateId: String? = null)

/** Event log per entity. Concurrent edits (same base revision, different content) are kept side by side and flagged for review, never overwritten. */
class UpdateLog(private val policy: RolePolicy = RolePolicy()) {
    private val events = LinkedHashMap<String, MutableList<UpdateEvent>>()
    private val seenIds = HashSet<String>()
    val conflicts = ArrayList<Conflict>()
    val audit = ArrayList<String>()

    enum class Outcome { APPLIED, DUPLICATE, CONFLICT }

    fun apply(e: UpdateEvent, actorRole: Role, ownerWorkerId: String): Outcome {
        if (!policy.canEdit(actorRole, ownerWorkerId, e.senderWorkerId) && !policy.can(actorRole, Permission.SEND_HOUSEHOLD_UPDATE)) throw SecurityException("not permitted to update this record")
        if (e.senderWorkerId != ownerWorkerId && !policy.can(actorRole, Permission.EDIT_OTHERS_RECORDS) && actorRole == Role.ASHA) throw SecurityException("ASHA cannot modify another worker's record")
        if (!seenIds.add(e.updateId)) { audit += "duplicate ${e.updateId}"; return Outcome.DUPLICATE }
        val list = events.getOrPut(e.entityId) { mutableListOf() }
        val head = list.maxByOrNull { it.revision }
        list += e
        val clash = head != null && e.baseRevision < head.revision && e.data != head.data
        audit += "${e.updateId} from ${e.senderWorkerId} for ${e.entityId} rev ${e.revision}" + if (clash) " CONFLICT" else ""
        if (clash) {
            val open = conflicts.firstOrNull { it.entityId == e.entityId && !it.resolved }
            if (open != null) conflicts[conflicts.indexOf(open)] = open.copy(versions = open.versions + e) else conflicts += Conflict(e.entityId, listOf(head!!, e))
            return Outcome.CONFLICT
        }
        return Outcome.APPLIED
    }
    fun versions(entityId: String) = events[entityId].orEmpty().toList()
    fun needsReview(entityId: String) = conflicts.any { it.entityId == entityId && !it.resolved }
    /** Only a role with REVIEW_CONFLICT may resolve; all versions stay in the log for audit. */
    fun resolve(entityId: String, chosenUpdateId: String, by: String, role: Role) {
        if (!policy.can(role, Permission.REVIEW_CONFLICT)) throw SecurityException("role cannot resolve conflicts")
        val c = conflicts.firstOrNull { it.entityId == entityId && !it.resolved } ?: error("no open conflict")
        require(c.versions.any { it.updateId == chosenUpdateId })
        c.resolved = true; c.resolvedBy = by; c.chosenUpdateId = chosenUpdateId
        audit += "conflict on $entityId resolved by $by choosing $chosenUpdateId"
    }
}

class Manifest(val packageId: String, val version: Int, val source: String, val indexVersion: String, val approval: String,
               val docs: Map<String, String>) {      // file name -> sha256 hex
    fun bytes() = ("HC-PKG-1|$packageId|$version|$source|$indexVersion|$approval|" + docs.toSortedMap().entries.joinToString(";") { "${it.key}=${it.value}" }).toByteArray()
}
class ProtocolPackage(val manifest: Manifest, val signature: ByteArray, val publisherKey: ByteArray, val files: Map<String, ByteArray>)

/** Installs only packages signed by a publisher key the device already trusts; older/equal versions are refused; hashes must match. */
class ProtocolInstaller(private val trustedPublishers: Set<String>) {
    val installed = LinkedHashMap<String, Int>()               // packageId -> version (history is kept by the caller's DB)
    fun validate(p: ProtocolPackage): String? {
        val m = p.manifest
        if (p.signature.isEmpty()) return "unsigned package"
        if (Crypto.hex(p.publisherKey) !in trustedPublishers) return "publisher is not trusted"
        if (!Crypto.verify(Crypto.publicKey(p.publisherKey), m.bytes(), p.signature)) return "invalid signature"
        if (m.approval != "APPROVED") return "package is not approved"
        if (m.docs.keys != p.files.keys) return "file list does not match manifest"
        for ((n, h) in m.docs) if (Crypto.hex(Crypto.sha256(p.files.getValue(n))) != h) return "hash mismatch for $n"
        val cur = installed[m.packageId]; if (cur != null && m.version <= cur) return "version ${m.version} is not newer than installed $cur"
        return null
    }
    fun install(p: ProtocolPackage): String? = validate(p) ?: run { installed[p.manifest.packageId] = p.manifest.version; null }
}
