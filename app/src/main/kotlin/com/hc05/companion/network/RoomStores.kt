package com.hc05.companion.network

import com.hc05.companion.core.database.HcDatabase
import com.hc05.companion.core.database.dao.NetworkDao
import com.hc05.companion.core.database.entity.*
import com.hc05.companion.core.p2p.*

/** Room-backed queue: survives restarts and process death. messageId is the primary key, so a duplicate can never create a second row. */
class RoomQueueStore(private val dao: NetworkDao) : QueueStore {
    private fun toEntity(t: QueuedTransfer, direction: String) = TransferMessageEntity(
        t.envelope.messageId, t.envelope.senderDeviceId, t.envelope.recipientDeviceId, t.envelope.messageType.name, t.envelope.schemaVersion,
        t.envelope.createdAt, t.envelope.expiryTime, t.envelope.sequence, t.envelope.encode(), t.status.name, t.attempts, t.nextAttemptAt, t.lastError, t.urgent, direction)
    private fun fromEntity(e: TransferMessageEntity) = QueuedTransfer(Envelope.decode(e.envelope), TransferStatus.valueOf(e.status), e.attempts, e.nextAttemptAt, e.lastError, e.urgent, e.direction == "RELAY")

    override fun get(id: String) = dao.message(id)?.let(::fromEntity)
    override fun put(t: QueuedTransfer) = dao.upsertMessage(toEntity(t, dao.message(t.envelope.messageId)?.direction ?: if (t.heldForRelay) "RELAY" else "OUT"))
    override fun all() = dao.allMessages().filter { it.direction != "IN" }.mapNotNull { runCatching(fun() = fromEntity(it)).getOrNull() }
    override fun seenMessage(id: String) = dao.seenCount(id) > 0
    override fun markSeen(id: String) { dao.insertSeen(SeenMessageEntity(id, System.currentTimeMillis())) }
    override fun lastSequence(senderDeviceId: String) = dao.lastSequence(senderDeviceId) ?: -1
    override fun setLastSequence(senderDeviceId: String, seq: Long) = dao.upsertSequence(SenderSequenceEntity(senderDeviceId, seq))
    /** Crash recovery: anything left IN_PROGRESS by a killed process is not delivered; put it back to PENDING for retry. */
    fun recoverInterrupted(now: Long): Int = dao.messagesByStatus("IN_PROGRESS").onEach { dao.upsertMessage(it.copy(status = "PENDING", nextAttemptAt = now, lastError = "interrupted")) }.size
}

/** Trusted devices in Room. Deleting the trust row is a revocation: the next handshake with that device is refused. */
class RoomTrustStore(private val dao: NetworkDao) : TrustStore {
    override fun find(deviceId: String): TrustedDevice? {
        val t = dao.trust(deviceId) ?: return null; val d = dao.device(deviceId) ?: return null
        return TrustedDevice(d.deviceId, d.workerId, Role.valueOf(d.role), hexToBytes(d.publicKeyHex), t.approvedByUser)
    }
    override fun save(d: TrustedDevice) {
        val code = ""
        dao.upsertDevice(RegisteredDeviceEntity(d.deviceId, d.workerId, d.role.name, Crypto.hex(d.publicKey), System.currentTimeMillis()))
        dao.upsertTrust(TrustedDeviceEntity(d.deviceId, System.currentTimeMillis(), d.approvedByUser, code))
    }
    fun revoke(deviceId: String) = dao.revokeTrust(deviceId)
    fun revokeAll() = dao.revokeAllTrust()
    fun list() = dao.trustedDevices()
    private fun hexToBytes(h: String) = ByteArray(h.length / 2) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

/**
 * ASHA-ANM work on top of the queue: referrals, the ANM's replies, follow-ups and household updates.
 *
 * Referral statuses: PENDING_TRANSFER -> TRANSFERRING -> DELIVERED (the other phone saved it) -> ACKNOWLEDGED -> REVIEWED.
 * The last two are clinical steps by an ANM. The transport never sets them; the sender learns of them from a signed-for
 * reply that only the ANM the referral was addressed to can produce.
 */
class ReferralRepository(private val db: HcDatabase, private val identity: DeviceIdentity, private val queue: TransferQueue, private val trust: TrustStore, private val policy: RolePolicy = RolePolicy(), private val onNotice: (NoticePayload, String) -> Unit = { _, _ -> }) {
    private val dao = db.networkDao()
    private var seq = System.currentTimeMillis()

    private fun newId(prefix: String) = prefix + "-" + Crypto.hex(Crypto.random(5)).uppercase()
    private fun queueFor(peer: TrustedDevice, type: MessageType, payload: ByteArray, messageId: String, now: Long, urgent: Boolean) =
        queue.enqueue(Seal.build(E2e.session(identity.keys, peer), identity, peer.deviceId, type, payload, messageId, ++seq, now), now, urgent)
    private fun audit(now: Long, actor: String, action: String, subject: String, detail: String? = null) { dao.audit(AuditEventEntity(at = now, actorWorkerId = actor, action = action, subjectId = subject, detail = detail)) }
    private fun pairedWorker(workerId: String): TrustedDevice? = dao.trustedDevices().firstOrNull { it.workerId == workerId }?.let { trust.find(it.deviceId) }
    /** The worker at the other end of [r], or null if [workerId] has no part in it. */
    private fun otherParty(r: ReferralRecordEntity, workerId: String) = when (workerId) { r.creatorWorkerId -> r.recipientWorkerId; r.recipientWorkerId -> r.creatorWorkerId; else -> null }

    fun create(memberRef: String, reason: String, section: String?, urgent: Boolean, recipient: TrustedDevice, now: Long = System.currentTimeMillis()): String {
        if (!policy.can(identity.role, Permission.CREATE_REFERRAL)) throw SecurityException("${identity.role} may not create referrals")
        val id = newId("REF")
        val p = ReferralPayload(id, memberRef, reason, section, urgent, now, identity.workerId); ReferralPayload.parse(p.toBytes())          // validate before saving
        db.runInTransaction {
            dao.insertReferral(ReferralRecordEntity(id, memberRef, reason, section, urgent, identity.workerId, recipient.workerId, ReferralStatus.PENDING_TRANSFER.name, now, now))
            queueFor(recipient, MessageType.REFERRAL, p.toBytes(), "MSG-$id", now, urgent)
            audit(now, identity.workerId, "REFERRAL_CREATED", id, if (urgent) "urgent" else null)
        }
        return id
    }

    /** Called when the transport finished one message for [referralId]. */
    fun refresh(now: Long = System.currentTimeMillis()) {
        for (r in dao.referrals()) {
            if (r.creatorWorkerId != identity.workerId) continue
            val q = dao.message("MSG-" + r.referralId) ?: continue
            val target = when (q.status) { "IN_PROGRESS" -> ReferralStatus.TRANSFERRING; "ACKNOWLEDGED" -> ReferralStatus.DELIVERED; "FAILED" -> ReferralStatus.FAILED; else -> ReferralStatus.PENDING_TRANSFER }
            val cur = ReferralStatus.valueOf(r.status)
            if (cur in setOf(ReferralStatus.ACKNOWLEDGED, ReferralStatus.REVIEWED) || cur == target) continue
            dao.setReferralStatus(r.referralId, target.name, now)
        }
    }

    /**
     * Receiver side persist hook. Checks that this sender may say this, then saves it, the audit row and the
     * duplicate/replay markers in one transaction. Throwing means nothing was saved and nothing is acknowledged.
     */
    fun persistIncoming(e: Envelope, payload: ByteArray, now: Long = System.currentTimeMillis()) {
        when (e.messageType) {
            MessageType.REFERRAL -> saveReferral(e, payload, now)
            MessageType.FOLLOW_UP_UPDATE -> if ("status" in Payload.decode(payload)) saveStatus(e, ReferralStatusPayload.parse(payload), now) else saveFollowUp(e, FollowUpPayload.parse(payload), now)
            MessageType.HOUSEHOLD_UPDATE -> saveHouseholdUpdate(e, HouseholdUpdatePayload.parse(payload), now)
            MessageType.SHIFT_DATA -> saveShiftData(e, payload, now)
            MessageType.NOTICE -> saveNotice(e, payload, now)
            else -> throw SecurityException("this app does not accept ${e.messageType}")
        }
    }

    private fun senderOf(e: Envelope) = trust.find(e.senderDeviceId) ?: throw SecurityException("unknown sender")
    private fun markReceived(e: Envelope, now: Long) {
        dao.insertSeen(SeenMessageEntity(e.messageId, now)); dao.insertSeen(SeenMessageEntity(sequenceSlot(e.senderDeviceId, e.sequence), now))
        if (e.sequence > (dao.lastSequence(e.senderDeviceId) ?: -1)) dao.upsertSequence(SenderSequenceEntity(e.senderDeviceId, e.sequence))
    }

    /** ASHA side: queues this shift's records for her paired ANM phone. It goes out at the next sync and is DELIVERED only when the ANM phone has stored it. */
    fun sendShiftData(recipient: TrustedDevice, payload: ByteArray, now: Long = System.currentTimeMillis()): String {
        if (!policy.can(identity.role, Permission.CREATE_REFERRAL)) throw SecurityException("${identity.role} may not send shift data")
        if (!policy.can(recipient.role, Permission.ACK_REFERRAL)) throw SecurityException("shift data goes only to an ANM phone")
        val id = newId("SHD")
        db.runInTransaction { queueFor(recipient, MessageType.SHIFT_DATA, payload, "MSG-$id", now, false); audit(now, identity.workerId, "SHIFT_DATA_QUEUED", id, "${payload.size} bytes") }
        return id
    }
    fun shiftDataStatus(id: String): String = when (dao.message("MSG-$id")?.status) {
        "ACKNOWLEDGED" -> "DELIVERED: the ANM phone has stored it"; "IN_PROGRESS" -> "SENDING"; "FAILED" -> "FAILED, will retry at the next sync"; else -> "WAITING for the next sync" }

    /** ANM side: only an ANM saves this, only from a paired ASHA, and everything is validated before one row is written. */
    private fun saveShiftData(e: Envelope, payload: ByteArray, now: Long) {
        if (!policy.can(identity.role, Permission.ACK_REFERRAL)) throw SecurityException("${identity.role} does not receive shift data")
        val sender = senderOf(e)
        if (!policy.can(sender.role, Permission.CREATE_REFERRAL)) throw SecurityException("${sender.role} may not send shift data")
        val p = ShiftData.parse(payload)
        val by = p.records.groupingBy { it.type }.eachCount()
        val sd = db.shiftDao()
        db.runInTransaction {
            sd.putReceivedShift(ReceivedShiftEntity(e.messageId, p.shiftId, p.shiftDate, sender.workerId, e.senderDeviceId, now,
                by["HOUSEHOLD"] ?: 0, by["HOUSEHOLD_MEMBER"] ?: 0, by["VISIT"] ?: 0, by["APPOINTMENT"] ?: 0, by["REFERRAL"] ?: 0, p.records.size))
            sd.putReceivedRecords(p.records.map { r -> ReceivedShiftRecordEntity(e.messageId, r.type, r.id, ShiftData.titleOf(r), ShiftPackage.canonical(r.data)) })
            markReceived(e, now)
            audit(now, identity.workerId, "SHIFT_DATA_RECEIVED", p.shiftId, "${p.records.size} records from ${sender.workerId}")
        }
    }

    /** ANM side: queues a short notice for one paired ASHA phone. It goes at the next sync and is DELIVERED only when that phone has stored it. */
    fun sendNotice(recipient: TrustedDevice, title: String, body: String, important: Boolean, now: Long = System.currentTimeMillis()): String {
        if (!policy.can(identity.role, Permission.SEND_NOTICE)) throw SecurityException("${identity.role} may not send notices")
        if (recipient.role != Role.ASHA) throw SecurityException("notices go only to an ASHA phone")
        val id = newId("NTC")
        val p = NoticePayload(id, title.trim(), body.trim(), important, now, identity.workerId); NoticePayload.parse(p.toBytes())          // validate before saving
        db.runInTransaction { queueFor(recipient, MessageType.NOTICE, p.toBytes(), "MSG-$id", now, important); audit(now, identity.workerId, "NOTICE_QUEUED", id, "to ${recipient.workerId}") }
        return id
    }
    fun noticeStatus(id: String): String = when (dao.message("MSG-$id")?.status) {
        "ACKNOWLEDGED" -> "DELIVERED: the ASHA phone has it"; "IN_PROGRESS" -> "SENDING"; "FAILED" -> "FAILED, will retry at the next sync"; else -> "WAITING for the next sync" }

    /** ASHA side: only an ASHA saves this, only from a paired ANM; the pop-up is raised by [onNotice] once the row is stored. */
    private fun saveNotice(e: Envelope, payload: ByteArray, now: Long) {
        if (identity.role != Role.ASHA) throw SecurityException("${identity.role} does not receive notices")
        val sender = senderOf(e)
        if (!policy.can(sender.role, Permission.SEND_NOTICE)) throw SecurityException("${sender.role} may not send notices")
        val p = NoticePayload.parse(payload)
        if (p.by != sender.workerId) throw SecurityException("notice names another worker as its author")
        db.runInTransaction { markReceived(e, now); audit(now, identity.workerId, "NOTICE_RECEIVED", p.noticeId, "from ${sender.workerId}") }
        onNotice(p, sender.workerId)
    }

    private fun saveReferral(e: Envelope, payload: ByteArray, now: Long) {
        // Checked against the roles and worker ids fixed at pairing, not against anything the message says about itself.
        if (!policy.can(identity.role, Permission.ACK_REFERRAL)) throw SecurityException("${identity.role} does not receive referrals")
        val sender = senderOf(e)
        if (!policy.can(sender.role, Permission.CREATE_REFERRAL)) throw SecurityException("${sender.role} may not send referrals")
        val p = ReferralPayload.parse(payload)
        if (p.creatorWorkerId != sender.workerId) throw SecurityException("referral names another worker as its author")
        db.runInTransaction {
            dao.insertReferral(ReferralRecordEntity(p.referralId, p.memberRef, p.reason, p.protocolSection, p.urgent, p.creatorWorkerId, identity.workerId, "RECEIVED", p.createdAt, now))
            markReceived(e, now)
            audit(now, identity.workerId, "REFERRAL_RECEIVED", p.referralId, "from ${e.senderDeviceId}")
        }
    }

    private fun saveStatus(e: Envelope, p: ReferralStatusPayload, now: Long) {
        val sender = senderOf(e)
        if (!policy.can(sender.role, Permission.ACK_REFERRAL)) throw SecurityException("${sender.role} may not acknowledge referrals")
        db.runInTransaction {
            val r = dao.referral(p.referralId) ?: throw SecurityException("no such referral on this phone")
            if (r.creatorWorkerId != identity.workerId || r.recipientWorkerId != sender.workerId) throw SecurityException("this referral was not sent to that worker")
            val current = ReferralStatus.valueOf(r.status)
            // Forward only: a late "seen" must not undo a "reviewed". A reply also proves delivery if our own acknowledgement was lost.
            if (current == ReferralStatus.FAILED || p.status.ordinal > current.ordinal) dao.setReferralStatus(r.referralId, p.status.name, now)
            markReceived(e, now)
            audit(now, sender.workerId, "REFERRAL_${p.status.name}_REPLY", r.referralId)
        }
    }

    /** ANM acknowledges a received referral. The reply to the ASHA is queued in the same transaction and goes at the next sync. */
    fun acknowledge(referralId: String, now: Long = System.currentTimeMillis()) = advance(referralId, ReferralStatus.ACKNOWLEDGED, "REFERRAL_ACKNOWLEDGED", now)

    /** ANM marks the referral reviewed. */
    fun review(referralId: String, now: Long = System.currentTimeMillis()) = advance(referralId, ReferralStatus.REVIEWED, "REFERRAL_REVIEWED", now)

    private fun advance(referralId: String, to: ReferralStatus, action: String, now: Long) {
        val needed = if (to == ReferralStatus.ACKNOWLEDGED) Permission.ACK_REFERRAL else Permission.REVIEW_REFERRAL
        if (!policy.can(identity.role, needed)) throw SecurityException("${identity.role} may not do $action")
        db.runInTransaction {
            val r = dao.referral(referralId) ?: throw IllegalArgumentException("no such referral")
            if (r.recipientWorkerId != identity.workerId) throw SecurityException("referral is addressed to another worker")
            // RECEIVED on this phone means the transport finished: it stands in for DELIVERED in the shared flow.
            val from = if (r.status == "RECEIVED") ReferralStatus.DELIVERED else ReferralStatus.valueOf(r.status)
            ReferralFlow.next(from, to, identity.role, policy)
            dao.setReferralStatus(referralId, to.name, now)
            audit(now, identity.workerId, action, referralId)
            // If the ASHA's phone is no longer paired the step is still recorded here; there is just nobody to tell.
            pairedWorker(r.creatorWorkerId)?.let { queueFor(it, MessageType.FOLLOW_UP_UPDATE, ReferralStatusPayload(referralId, to, now, identity.workerId).toBytes(), "MSG-ST-$referralId-${to.name}", now, r.urgent) }
        }
    }

    /** Either party to a referral records what happened next; it is queued for the other party. */
    fun recordFollowUp(referralId: String, action: FollowUpAction, now: Long = System.currentTimeMillis()): String {
        val p = FollowUpPayload(newId("FU"), referralId, action, now, identity.workerId)
        db.runInTransaction {
            val r = dao.referral(referralId) ?: throw IllegalArgumentException("no such referral")
            val other = otherParty(r, identity.workerId) ?: throw SecurityException("this worker has no part in that referral")
            dao.insertFollowUp(FollowUpEventEntity(p.eventId, r.memberRef, referralId, action.name, null, identity.workerId, now))
            audit(now, identity.workerId, "FOLLOW_UP_${action.name}", referralId)
            pairedWorker(other)?.let { queueFor(it, MessageType.FOLLOW_UP_UPDATE, p.toBytes(), "MSG-${p.eventId}", now, false) }
        }
        return p.eventId
    }

    private fun saveFollowUp(e: Envelope, p: FollowUpPayload, now: Long) {
        val sender = senderOf(e)
        db.runInTransaction {
            val r = dao.referral(p.referralId) ?: throw SecurityException("no such referral on this phone")
            if (p.by != sender.workerId || otherParty(r, identity.workerId) != sender.workerId) throw SecurityException("sender has no part in that referral")
            dao.insertFollowUp(FollowUpEventEntity(p.eventId, r.memberRef, p.referralId, p.action.name, null, sender.workerId, p.at))
            markReceived(e, now)
            audit(now, sender.workerId, "FOLLOW_UP_${p.action.name}_REPLY", p.referralId)
        }
    }

    /** Records an update about [entityId] on this phone and queues it for [recipient]. */
    fun sendHouseholdUpdate(entityId: String, text: String, recipient: TrustedDevice, now: Long = System.currentTimeMillis()): String {
        if (!policy.can(identity.role, Permission.SEND_HOUSEHOLD_UPDATE)) throw SecurityException("${identity.role} may not send household updates")
        val id = newId("HU")
        db.runInTransaction {
            val base = dao.updateEvents(entityId).filter { it.validationStatus == ACCEPTED }.maxOfOrNull { it.revision } ?: 0
            val p = HouseholdUpdatePayload(id, entityId, base + 1, base, text, now, identity.workerId); HouseholdUpdatePayload.parse(p.toBytes())
            dao.insertUpdateEvent(HouseholdUpdateEventEntity(id, entityId, identity.workerId, now, p.revision, base, "NOTE", text, "this phone", ACCEPTED))
            queueFor(recipient, MessageType.HOUSEHOLD_UPDATE, p.toBytes(), "MSG-$id", now, false)
            audit(now, identity.workerId, "HOUSEHOLD_UPDATE_CREATED", id)
        }
        return id
    }

    /** Two workers who had both seen the same revision and wrote different things: both are kept, and an ANM chooses. */
    private fun saveHouseholdUpdate(e: Envelope, p: HouseholdUpdatePayload, now: Long) {
        val sender = senderOf(e)
        if (!policy.can(sender.role, Permission.SEND_HOUSEHOLD_UPDATE)) throw SecurityException("${sender.role} may not send household updates")
        if (p.by != sender.workerId) throw SecurityException("update names another worker as its author")
        db.runInTransaction {
            val head = dao.updateEvents(p.entityId).filter { it.validationStatus == ACCEPTED }.maxByOrNull { it.revision }
            val clash = head != null && p.baseRevision < head.revision && p.data != head.data
            dao.insertUpdateEvent(HouseholdUpdateEventEntity(p.updateId, p.entityId, sender.workerId, p.at, p.revision, p.baseRevision, "NOTE", p.data, "from ${e.senderDeviceId}", if (clash) "CONFLICT" else ACCEPTED))
            if (clash) {
                val open = dao.openConflicts().firstOrNull { it.entityId == p.entityId }
                val ids = (open?.versionUpdateIds?.split(',') ?: listOf(head!!.updateId)) + p.updateId
                dao.upsertConflict(ConflictRecordEntity(open?.conflictId ?: "CF-${p.updateId}", p.entityId, ids.distinct().joinToString(","), false, null, null, open?.detectedAt ?: now))
            }
            markReceived(e, now)
            audit(now, sender.workerId, if (clash) "HOUSEHOLD_UPDATE_CONFLICT" else "HOUSEHOLD_UPDATE_RECEIVED", p.updateId)
        }
    }

    /** ANM picks which version stands. The others are marked superseded, never deleted. */
    fun resolveConflict(conflictId: String, chosenUpdateId: String, now: Long = System.currentTimeMillis()) {
        if (!policy.can(identity.role, Permission.REVIEW_CONFLICT)) throw SecurityException("${identity.role} may not resolve conflicts")
        db.runInTransaction {
            val c = dao.openConflicts().firstOrNull { it.conflictId == conflictId } ?: throw IllegalArgumentException("no open conflict")
            val ids = c.versionUpdateIds.split(',')
            require(chosenUpdateId in ids) { "that version is not part of this conflict" }
            ids.forEach { dao.setUpdateStatus(it, if (it == chosenUpdateId) ACCEPTED else "SUPERSEDED") }
            dao.upsertConflict(c.copy(resolved = true, resolvedBy = identity.workerId, chosenUpdateId = chosenUpdateId))
            audit(now, identity.workerId, "CONFLICT_RESOLVED", c.conflictId)
        }
    }

    private companion object { const val ACCEPTED = "ACCEPTED" }
}
