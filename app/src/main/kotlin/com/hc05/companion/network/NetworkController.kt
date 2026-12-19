package com.hc05.companion.network

import android.content.Context
import android.os.Build
import com.hc05.companion.core.database.HcDatabase
import com.hc05.companion.core.p2p.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class PairingUi(val peerName: String, val peerRole: String, val code: String)
data class RefLine(val id: String, val text: String, val status: String, val incoming: Boolean, val urgent: Boolean = false, val memberRef: String = "", val reason: String = "", val followUps: List<FollowUpLine> = emptyList(), val updatedAt: Long = 0L)
data class FollowUpLine(val action: String, val workerId: String)
data class ConflictVersion(val updateId: String, val workerId: String, val text: String)
data class ConflictLine(val id: String, val memberRef: String, val versions: List<ConflictVersion>)
data class UpdateLine(val memberRef: String, val workerId: String, val text: String, val status: String)
data class NetSnapshot(val pending: Int, val inProgress: Int, val delivered: Int, val failed: List<String>, val referrals: List<RefLine>, val trusted: List<Pair<String, String>>, val urgentOutstanding: Int,
                       val conflicts: List<ConflictLine> = emptyList(), val updates: List<UpdateLine> = emptyList(), val history: List<String> = emptyList())

/**
 * Glue between the Wi-Fi Direct group, pairing, the persistent queue and the referral repository.
 * All blocking socket/database work runs on one background thread. Log lines never contain patient information.
 */
class NetworkController(private val context: Context) {
    /** Created only if the old Wi-Fi Direct screen is opened; the local Wi-Fi mode never touches WifiP2pManager. */
    val wifi by lazy { WifiDirectManager(context) }
    private val db = HcDatabase.getInstance(context)
    private val dao = db.networkDao()
    private val io = Executors.newSingleThreadExecutor()
    private val vaultStore = IdentityStore(KeystoreVault(), FileBlobStore(context))
    val queueStore = RoomQueueStore(dao); val trustStore = RoomTrustStore(dao); val queue = TransferQueue(queueStore)

    val identity = MutableStateFlow<DeviceIdentity?>(null)
    val identityProblem = MutableStateFlow<String?>(null)
    val pairing = MutableStateFlow<PairingUi?>(null)
    val busy = MutableStateFlow(""); val result = MutableStateFlow(""); val snapshot = MutableStateFlow(NetSnapshot(0, 0, 0, emptyList(), emptyList(), emptyList(), 0))
    val log = MutableStateFlow<List<String>>(emptyList())
    private var approval: CompletableFuture<Boolean>? = null
    private var referrals: ReferralRepository? = null

    private fun note(s: String) { log.value = (log.value + "${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())} $s").takeLast(60) }
    private fun background(label: String, f: () -> Unit) { busy.value = label; io.execute { try { f() } catch (e: Throwable) { note("$label failed: ${e.javaClass.simpleName}: ${e.message}"); result.value = "FAILED: ${e.message}" } finally { busy.value = ""; refresh() } } }

    fun isGroupOwner() = wifi.groupInfo.value?.isGroupOwner
    fun ownerAddress(): InetAddress? = wifi.groupInfo.value?.groupOwnerAddress

    fun start() { wifi.start(); io.execute { loadIdentity(); queueStore.recoverInterrupted(System.currentTimeMillis()).takeIf { it > 0 }?.let { note("recovered $it interrupted transfer(s)") }; refresh() } }
    fun stop() { wifi.stop() }

    private fun loadIdentity() {
        try {
            if (vaultStore.exists()) { identity.value = vaultStore.load(); referrals = identity.value?.let { ReferralRepository(db, it, queue, trustStore, onNotice = ::onNotice) }; identity.value?.let { com.hc05.companion.anm.AccountStore.set(context, it.role, it.workerId) } }
        } catch (e: KeyInvalidated) {
            identityProblem.value = "The protected device key is no longer valid. Reset the identity and pair again."; note("identity key invalidated")
        }
    }

    fun createIdentity(role: Role, workerId: String) = background("Creating identity") {
        val id = vaultStore.create("D-" + Crypto.hex(Crypto.random(4)).uppercase(), workerId.trim().ifEmpty { "${role.name}-01" }, role)
        identity.value = id; identityProblem.value = null; referrals = ReferralRepository(db, id, queue, trustStore, onNotice = ::onNotice); note("identity created for ${id.role} ${id.workerId}")
        com.hc05.companion.anm.AccountStore.set(context, id.role, id.workerId)
    }

    /** Recovery after key invalidation or on request: new identity, and every pairing is revoked because peers hold the old public key. */
    fun resetIdentity() = background("Resetting identity") {
        vaultStore.reset(); KeystoreVault().deleteKey(); trustStore.revokeAll(); identity.value = null; referrals = null; identityProblem.value = null; com.hc05.companion.anm.AccountStore.clear(context); note("identity reset, all pairings revoked")
    }

    fun revoke(deviceId: String) = background("Revoking") { trustStore.revoke(deviceId); dao.audit(com.hc05.companion.core.database.entity.AuditEventEntity(at = System.currentTimeMillis(), actorWorkerId = identity.value?.workerId ?: "?", action = "DEVICE_REVOKED", subjectId = deviceId, detail = null)); note("revoked $deviceId") }

    /** Raw TCP proof over the Wi-Fi Direct group. Group owner listens, client sends. */
    fun runDiagnostic() = background("Connection test") {
        val gi = wifi.groupInfo.value ?: run { result.value = "Not connected: no Wi-Fi Direct group"; return@background }
        note("diagnostic as ${if (gi.isGroupOwner) "group owner (listening)" else "client (sending)"}; ${wifi.capabilities()}")
        val r = if (gi.isGroupOwner) DiagnosticChannel.serveOnce() else DiagnosticChannel.send(gi.groupOwnerAddress)
        result.value = (if (r.ok) "PASS" else "FAIL") + ": ${r.detail} in ${r.millis} ms"; note("diagnostic ${result.value}")
    }

    /** Both users tap "Pair". The group owner accepts, the client connects; then both compare the code and approve. */
    fun runPairing() = background("Pairing") {
        val me = identity.value ?: run { result.value = "Create the identity first"; return@background }
        val gi = wifi.groupInfo.value ?: run { result.value = "Not connected"; return@background }
        val socket = if (gi.isGroupOwner) ServerSocket(PAIR_PORT).use { it.soTimeout = 90_000; it.accept() } else Socket().also { it.connect(InetSocketAddress(gi.groupOwnerAddress, PAIR_PORT), 15_000) }
        pairOver(socket, me)
    }

    private fun pairOver(socket: Socket, me: DeviceIdentity) {
        socket.use { s -> s.soTimeout = 120_000
            val ps = PairingSession(me, DataInputStream(s.getInputStream()), DataOutputStream(s.getOutputStream()))
            val code = ps.exchange(); approval = CompletableFuture()
            pairing.value = PairingUi("${ps.peer.workerId} (${ps.peer.deviceId})", ps.peer.role.name, code); note("pairing request from ${ps.peer.deviceId} role ${ps.peer.role}")
            val ok = try { approval!!.get(110, TimeUnit.SECONDS) } catch (e: Exception) { false }
            pairing.value = null
            val peer = ps.complete(ok); trustStore.savePaired(peer)
            dao.audit(com.hc05.companion.core.database.entity.AuditEventEntity(at = System.currentTimeMillis(), actorWorkerId = me.workerId, action = "DEVICE_PAIRED", subjectId = peer.deviceId, detail = peer.role.name))
            result.value = "PASS: paired with ${peer.workerId}"; note("paired with ${peer.deviceId}")
        }
    }

    fun answerPairing(approve: Boolean) { approval?.complete(approve) }

    /** Receiver: wait for one connection from a paired sender and save what it sends. */
    fun runReceive() = background("Receiving") {
        val me = identity.value ?: run { result.value = "Create the identity first"; return@background }
        val repo = referrals ?: return@background
        var count = 0
        SocketTransport.serveOnce(me, trustStore, queueStore, null, { System.currentTimeMillis() }, { "ACK-" + Crypto.hex(Crypto.random(6)) },
            { r -> when (r) { is Received.Accepted -> { count++; note("received ${r.envelope.messageType} saved + acknowledged") }; is Received.Duplicate -> note("duplicate ignored"); is Received.Rejected -> note("rejected: ${r.reason}"); is Received.Held -> note("held for relay") } },
            persist = { e, p -> repo.persistIncoming(e, p) })
        result.value = if (count > 0) "PASS: $count message(s) received" else "No valid message received"
    }

    /** Sender: connect to the group owner and send everything due for the chosen paired device. */
    fun runSend(peerDeviceId: String) = background("Sending") {
        val me = identity.value ?: run { result.value = "Create the identity first"; return@background }
        val gi = wifi.groupInfo.value ?: run { result.value = "Not connected"; return@background }
        if (gi.isGroupOwner) { result.value = "This phone is the group owner. Reconnect choosing 'connect as sender' on this phone, or use Receive."; return@background }
        val t0 = System.nanoTime()
        val acked = SocketTransport.sendDue(gi.groupOwnerAddress, me, trustStore, queue, peerDeviceId, { System.currentTimeMillis() })
        result.value = "PASS: $acked message(s) acknowledged in ${(System.nanoTime() - t0) / 1_000_000} ms"; note(result.value)
        referrals?.refresh()
    }

    fun createTestReferral(recipient: TrustedDevice, urgent: Boolean) = background("Creating referral") {
        val repo = referrals ?: run { result.value = "Create the identity first"; return@background }
        val id = repo.create("SYN-" + (1000 + java.util.Random().nextInt(9000)), "Synthetic test referral (no real patient)", "ESC-6.4", urgent, recipient)
        note("referral $id queued (${if (urgent) "urgent" else "routine"})"); result.value = "Referral $id queued. It stays PENDING until the receiving phone acknowledges."
    }

    /** Safe to call from the UI thread: the database work runs on the controller's background thread. */
    fun refreshAsync() { io.execute { runCatching { refresh() } } }

    /** Status line for the last shift-data send, e.g. "SHD-AB12CD34EF: 1287 records, DELIVERED". Empty until one has been sent. */
    val shiftSend = MutableStateFlow("")
    private var lastShift: Triple<String, Int, Int>? = null     // id, records, KB

    /** ASHA: sends everything currently on this phone to the paired ANM phone. Nothing local is changed or deleted. */
    fun sendShiftDataFor(deviceId: String) = background("Preparing shift data") {
        val d = trustStore.find(deviceId) ?: run { result.value = "That device is no longer paired"; return@background }
        val repo = referrals ?: run { result.value = "Create the identity first"; return@background }
        val me = identity.value ?: run { result.value = "Create the identity first"; return@background }
        val prepared = com.hc05.companion.shift.ShiftExporter(context).prepare(me.workerId, includeSettled = true)
        if (prepared.ops.isEmpty()) { result.value = "Nothing to send: there are no records on this phone"; return@background }
        val now = System.currentTimeMillis(); val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(now))
        val shiftId = "SHIFT-" + date.replace("-", "") + "-" + Crypto.hex(Crypto.random(3)).uppercase()
        val bytes = ShiftData.encode(shiftId, date, prepared.ops)
        val id = repo.sendShiftData(d, bytes, now)
        lastShift = Triple(id, prepared.ops.size, bytes.size / 1024)
        result.value = "Shift data $id queued: ${prepared.ops.size} records, ${bytes.size / 1024} KB. It goes at the next sync, and is DELIVERED only once the ANM phone has stored it."
        refresh()
    }

    private fun onNotice(p: NoticePayload, from: String) { NoticeStore.add(context, p, from); note("notice received from $from") }

    /** Status line for the last notice sent, e.g. "NTC-AB12: DELIVERED". */
    val noticeSend = MutableStateFlow("")
    private var lastNotice: String? = null

    /** ANM: queues a notice for one paired ASHA phone. */
    fun sendNoticeFor(deviceId: String, title: String, body: String, important: Boolean) = background("Sending notice") {
        val d = trustStore.find(deviceId) ?: run { result.value = "That device is no longer paired"; return@background }
        val repo = referrals ?: run { result.value = "Create the identity first"; return@background }
        val id = repo.sendNotice(d, title, body, important); lastNotice = id
        result.value = "Notice $id queued for ${d.workerId}. It appears as a pop-up on her phone at her next sync, and is DELIVERED only once her phone has stored it."
        refresh()
    }

    fun refresh() {
        referrals?.refresh()
        lastNotice?.let { noticeSend.value = "$it: ${referrals?.noticeStatus(it) ?: "WAITING"}" }
        lastShift?.let { (id, n, kb) -> shiftSend.value = "$id: $n records ($kb KB) · ${referrals?.shiftDataStatus(id) ?: "WAITING"}" }
        val all = queueStore.all()
        val clock = java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.US)
        snapshot.value = NetSnapshot(
            all.count { it.status == TransferStatus.PENDING }, all.count { it.status == TransferStatus.IN_PROGRESS }, all.count { it.status == TransferStatus.DELIVERED },
            all.filter { it.status == TransferStatus.FAILED }.map { "${it.envelope.messageId}: ${it.lastError ?: "failed"}" },
            dao.referrals().take(12).map { r ->
                RefLine(r.referralId, "${r.referralId} ${r.status}${if (r.urgent) " URGENT" else ""}", r.status, r.recipientWorkerId == identity.value?.workerId, r.urgent, r.memberRef, r.reason,
                    dao.followUpsFor(r.referralId).map { FollowUpLine(it.action, it.workerId) }, r.updatedAt)
            },
            trustStore.list().map { it.deviceId to "${it.workerId} (${it.role})" }, queue.urgentOutstanding().size,
            dao.openConflicts().map { c ->
                val events = dao.updateEvents(c.entityId).associateBy { it.updateId }
                ConflictLine(c.conflictId, c.entityId, c.versionUpdateIds.split(',').mapNotNull { id -> events[id]?.let { ConflictVersion(id, it.senderWorkerId, it.data) } })
            },
            dao.recentUpdateEvents(8).map { UpdateLine(it.entityId, it.senderWorkerId, it.data, it.validationStatus) },
            dao.recentAudit(15).map { "${clock.format(java.util.Date(it.at))}  ${it.actorWorkerId}  ${it.action.lowercase().replace('_', ' ')}  ${it.subjectId.orEmpty()}" })
    }

    fun acknowledge(referralId: String) = background("Acknowledging") {
        if (referrals == null) loadIdentity()
        try { referrals?.acknowledge(referralId); result.value = "PASS: $referralId acknowledged. The ASHA will see this at the next sync." }
        catch (e: SecurityException) { result.value = "Not allowed: ${e.message}" }
    }

    fun recordFollowUp(referralId: String, action: FollowUpAction) = background("Saving follow-up") {
        try { referrals?.recordFollowUp(referralId, action); result.value = "PASS: follow-up saved. It goes to the other phone at the next sync." }
        catch (e: SecurityException) { result.value = "Not allowed: ${e.message}" }
    }

    fun createReferralFor(deviceId: String, memberRef: String, reason: String, urgent: Boolean) = background("Creating referral") {
        val d = trustStore.find(deviceId) ?: run { result.value = "That device is no longer paired"; return@background }
        val repo = referrals ?: run { result.value = "Create the identity first"; return@background }
        try { val id = repo.create(memberRef.trim(), reason.trim(), null, urgent, d); note("referral $id queued"); result.value = "PASS: referral $id is waiting to send. Tap Sync when the other phone is reachable." }
        catch (e: RejectedMessage) { result.value = "Check the form: the register id needs 3 or more letters, digits or dashes, and the reason cannot be empty." }
        catch (e: SecurityException) { result.value = "Not allowed: ${e.message}" }
    }

    /** The phones this one is paired with, as (device id, name). [done] is called on the background thread. */
    fun pairedPhones(done: (List<Pair<String, String>>) -> Unit) {
        io.execute {
            done(runCatching {
                if (referrals == null) loadIdentity()
                if (referrals == null) emptyList() else trustStore.list().map { it.deviceId to "${it.workerId} (${it.role})" }
            }.getOrDefault(emptyList()))
        }
    }

    /**
     * Puts an emergency referral in the queue for a paired phone. Nothing is sent now: it goes at the next sync.
     * [done] is called on the background thread with the referral id, or null if it could not be saved.
     */
    fun queueEmergencyReferral(deviceId: String, eventId: String, reason: String, section: String, done: (String?) -> Unit) {
        io.execute {
            done(runCatching {
                if (referrals == null) loadIdentity()
                val peer = trustStore.find(deviceId) ?: return@runCatching null
                referrals?.create(eventId, reason, section, true, peer)
            }.onFailure { note("emergency referral not queued: ${it.javaClass.simpleName}") }.getOrNull())
        }
    }

    fun sendHouseholdUpdate(deviceId: String, memberRef: String, text: String) = background("Saving update") {
        val d = trustStore.find(deviceId) ?: run { result.value = "That device is no longer paired"; return@background }
        val repo = referrals ?: run { result.value = "Create the identity first"; return@background }
        try { repo.sendHouseholdUpdate(memberRef.trim(), text.trim(), d); result.value = "PASS: update saved. It goes to the other phone at the next sync." }
        catch (e: RejectedMessage) { result.value = "Check the form: the register id needs 3 or more letters, digits or dashes, and the note cannot be empty." }
        catch (e: SecurityException) { result.value = "Not allowed: ${e.message}" }
    }

    fun resolveConflict(conflictId: String, chosenUpdateId: String) = background("Saving choice") {
        try { referrals?.resolveConflict(conflictId, chosenUpdateId); result.value = "PASS: saved. The other version is kept in the history." }
        catch (e: SecurityException) { result.value = "Not allowed: ${e.message}" }
    }

    fun review(referralId: String) = background("Reviewing") {
        try { referrals?.review(referralId); result.value = "PASS: $referralId marked reviewed" }
        catch (e: SecurityException) { result.value = "Not allowed: ${e.message}" } catch (e: IllegalTransition) { result.value = "Acknowledge first (${e.message})" }
    }


    // ===================== Normal local Wi-Fi / hotspot mode (direct TCP, no Wi-Fi Direct, no multi-hop) =====================
    data class Found(val name: String, val host: String, val port: Int)
    data class LanUi(val serving: Boolean = false, val addresses: List<String> = emptyList(), val found: List<Found> = emptyList(), val status: String = "")
    val lan = MutableStateFlow(LanUi())
    private val discovery by lazy { LanDiscovery(context) }
    private val prefs by lazy { context.getSharedPreferences("hc_local_wifi", Context.MODE_PRIVATE) }
    /** Address of the last phone a sync worked with, so it does not have to be typed again after a restart. */
    fun lastHost(): String = prefs.getString("last_host", "").orEmpty()
    @Volatile private var serverRun = false
    private var dataSrv: ServerSocket? = null; private var pairSrv: ServerSocket? = null

    /** Called after each connection that may have saved something. */
    @Volatile var onSynced: (() -> Unit)? = null

    /** ANM background listening: load the identity, then serve the pairing and transfer ports (works on any IP link, including a Wi-Fi Direct group). */
    fun startServing(onSaved: () -> Unit) {
        onSynced = onSaved; wifi.start()
        io.execute { loadIdentity(); queueStore.recoverInterrupted(System.currentTimeMillis()); runCatching { startLanServer() }.onFailure { note("server not started: ${it.javaClass.simpleName}") }; refresh() }
    }

    fun startLanOnly() { io.execute { loadIdentity(); queueStore.recoverInterrupted(System.currentTimeMillis()).takeIf { it > 0 }?.let { note("recovered $it interrupted transfer(s)") }; refresh() } }
    fun stopLan() { stopLanServer(); discovery.stop() }

    private fun lanStatus(s: String) { lan.value = lan.value.copy(status = s); note(s) }

    /** Hotspot phone: listen for the pairing port and the transfer port, announce on mDNS, push queued referrals to each authenticated peer. */
    fun startLanServer() {
        val me = identity.value ?: run { result.value = "Create the identity first"; return }
        val repo = referrals ?: run { result.value = "Create the identity first"; return }
        if (serverRun) return
        serverRun = true
        val data = ServerSocket(SocketTransport.PORT); val pair = ServerSocket(PAIR_PORT); dataSrv = data; pairSrv = pair
        lan.value = lan.value.copy(serving = true, addresses = LanDiscovery.localAddresses(), status = "listening on ${SocketTransport.PORT} (transfer) and $PAIR_PORT (pairing)")
        note("local server started: ${lan.value.addresses.joinToString()}")
        discovery.register("HC-" + me.deviceId, SocketTransport.PORT, ::lanStatus)
        Thread({ while (serverRun) {
            val s = try { data.accept() } catch (e: Exception) { break }
            val t0 = System.nanoTime()
            try { s.use { sock ->
                var saved = 0
                val (peer, n) = SocketTransport.syncServe(sock, me, trustStore, queueStore, queue, { System.currentTimeMillis() }, { "ACK-" + Crypto.hex(Crypto.random(6)) },
                    { r -> when (r) { is Received.Accepted -> saved++; is Received.Rejected -> note("rejected: ${r.reason}"); else -> {} } },
                    { e, p -> repo.persistIncoming(e, p) })
                note("synced with $peer: $n sent and acknowledged, $saved received, ${(System.nanoTime() - t0) / 1_000_000} ms")
            } } catch (e: Throwable) { note("transfer connection from ${s.inetAddress?.hostAddress} ended: ${e.javaClass.simpleName}: ${e.message}") }
            refresh(); runCatching { onSynced?.invoke() }
        } }, "lan-data").apply { isDaemon = true }.start()
        Thread({ while (serverRun) {
            val s = try { pair.accept() } catch (e: Exception) { break }
            note("pairing connection from ${s.inetAddress?.hostAddress}")
            try { pairOver(s, me) } catch (e: Throwable) { note("pairing ended: ${e.javaClass.simpleName}: ${e.message}"); pairing.value = null }
            refresh()
        } }, "lan-pair").apply { isDaemon = true }.start()
    }

    fun stopLanServer() {
        serverRun = false; runCatching { dataSrv?.close() }; runCatching { pairSrv?.close() }; dataSrv = null; pairSrv = null
        discovery.stop(); lan.value = lan.value.copy(serving = false, status = "stopped")
    }

    fun lanDiscover() {
        lan.value = lan.value.copy(found = emptyList())
        discovery.discover({ name, host, port ->
            lan.value = lan.value.copy(found = (lan.value.found.filter { it.host != host } + Found(name, host, port))); note("found $name at $host:$port")
        }, ::lanStatus)
    }

    private fun addr(host: String): InetAddress = InetAddress.getByName(host.trim())

    /** Client phone: connect to the hotspot phone's pairing port; both users compare the code and approve. */
    fun lanPair(host: String) = background("Pairing") {
        val me = identity.value ?: run { result.value = "Create the identity first"; return@background }
        val socket = Socket().also { it.connect(InetSocketAddress(addr(host), PAIR_PORT), 15_000) }
        pairOver(socket, me)
    }

    /** Client phone: one connection that collects what the hotspot phone has for us and then sends what we have for it. */
    fun lanSync(host: String) = background("Syncing") {
        val me = identity.value ?: run { result.value = "Create the identity first"; return@background }
        val repo = referrals ?: return@background
        var count = 0; var dup = 0; var rej = 0; val t0 = System.nanoTime(); var tAuth = 0L
        val sent = SocketTransport.syncConnect(addr(host), me, trustStore, queueStore, queue, { System.currentTimeMillis() }, { "ACK-" + Crypto.hex(Crypto.random(6)) },
            { r -> when (r) { is Received.Accepted -> { count++; note("received ${r.envelope.messageType} id ${r.envelope.messageId}: saved and acknowledged") }; is Received.Duplicate -> { dup++; note("duplicate ignored") }; is Received.Rejected -> { rej++; note("rejected: ${r.reason}") }; else -> {} } },
            { e, p -> repo.persistIncoming(e, p) },
            onSession = { tAuth = System.nanoTime() })
        prefs.edit().putString("last_host", host.trim()).apply()
        val ms = (System.nanoTime() - t0) / 1_000_000
        result.value = "PASS: sync finished. $count received, $sent sent and confirmed, $dup already had, $rej refused. Connect ${(tAuth - t0) / 1_000_000} ms, total $ms ms"; note(result.value); refresh()
    }

    /** UI-safe: looks the paired device up and creates the referral on the background thread. */
    fun createTestReferralFor(deviceId: String, urgent: Boolean) = background("Creating referral") {
        val d = trustStore.find(deviceId) ?: run { result.value = "That device is no longer paired"; return@background }
        val repo = referrals ?: run { result.value = "Create the identity first"; return@background }
        val id = repo.create("SYN-" + (1000 + java.util.Random().nextInt(9000)), "Synthetic test referral (no real patient)", "ESC-6.4", urgent, d)
        note("referral $id queued (${if (urgent) "urgent" else "routine"})"); result.value = "Referral $id queued. It stays PENDING until the receiving phone acknowledges."; refresh()
    }

    fun trusted(deviceId: String) = trustStore.find(deviceId)
    fun deviceInfo() = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
    companion object {
        const val PAIR_PORT = 8990
        @Volatile private var instance: NetworkController? = null
        /** One controller for the ANM background service and the link screens, so only one server owns the ports. */
        fun shared(c: Context): NetworkController = instance ?: synchronized(this) { instance ?: NetworkController(c.applicationContext).also { instance = it } }
    }
}
