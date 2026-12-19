package com.hc05.companion.shift

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.hc05.companion.core.database.entity.ShiftExportEntity
import com.hc05.companion.core.p2p.HubClient
import com.hc05.companion.core.p2p.HubException
import com.hc05.companion.core.p2p.ShiftPackage
import com.hc05.companion.network.NetworkController
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

private val io = Executors.newSingleThreadExecutor()

/**
 * End-of-shift sync. ASHA: build a sealed package from the phone's real records, save/share it, or send it to the ANM hub.
 * ANM: pick a package file and submit it to the hub. A package is "acknowledged" only after the hub's signed reply verifies
 * against the hub key stored at pairing; until then the records stay "waiting". Local records are never deleted.
 */
@Composable
fun ShiftScreen(isAnm: Boolean) {
    val ctx = LocalContext.current; val net = remember { NetworkController.shared(ctx) }
    val store = remember { HubPairingStore(ctx) }; val exporter = remember { ShiftExporter(ctx) }
    LaunchedEffect(Unit) { net.start() }
    val identity by net.identity.collectAsState()
    var pairing by remember { mutableStateOf(store.load()) }
    var message by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    var rows by remember { mutableStateOf(emptyList<ShiftExportEntity>()) }
    var summary by remember { mutableStateOf<ShiftSummary?>(null) }
    var url by remember { mutableStateOf(pairing?.url ?: "https://") }; var pin by remember { mutableStateOf(pairing?.certSha256 ?: "") }
    var org by remember { mutableStateOf(pairing?.orgCode ?: "") }; var code by remember { mutableStateOf("") }
    var saveId by remember { mutableStateOf("") }
    fun reload() { io.execute { val r = exporter.history(); val s = if (!isAnm) pairing?.let { runCatching { exporter.prepare(it.workerCode).summary }.getOrNull() } else null; rows = r; summary = s } }
    LaunchedEffect(pairing, identity) { reload() }
    fun work(label: String, f: () -> String) { busy = true; message = "$label…"; io.execute { message = try { f() } catch (e: HubException) { "Hub refused: ${e.message}" } catch (e: Exception) { "$label failed: ${e.javaClass.simpleName}" } finally { busy = false }; reload() } }

    fun sendToHub(row: ShiftExportEntity): String {
        val p = pairing ?: return "Pair with the hub first"; val me = identity ?: return "Create the identity first"
        val client = HubClient(p.url, p.certSha256); val token = client.login(me)
        val reply = client.importShift(token, File(row.filePath).readBytes())
        @Suppress("UNCHECKED_CAST") val ack = ShiftPackage.verifyAck(reply["acknowledgement"] as Map<String, Any?>, p.hubKeyHex) ?: return "The hub's acknowledgement did not verify, so nothing was marked delivered"
        return if (exporter.recordAck(row, ack)) "Hub acknowledged: ${ack.status} (applied ${ack.applied}, already had ${ack.duplicate}, conflicts ${ack.conflict}, rejected ${ack.rejected})" else "Acknowledgement did not match this package"
    }

    fun refreshReview(row: ShiftExportEntity): String {
        val p = pairing ?: return "Pair with the hub first"; val me = identity ?: return "Create the identity first"
        val client = HubClient(p.url, p.certSha256)
        val signed = ShiftPackage.verifySigned(client.receipt(client.login(me), row.packageId), p.hubKeyHex) ?: return "The hub's receipt did not verify"
        return if (exporter.recordReceipt(row, signed)) "ANM review: ${signed["review_status"]}" + ((signed["note"] as? String)?.takeIf { it.isNotBlank() }?.let { " — $it" } ?: "") else "Receipt did not match this package"
    }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val row = rows.firstOrNull { it.packageId == saveId }
        if (uri != null && row != null) work("Saving") { ctx.contentResolver.openOutputStream(uri)?.use { it.write(File(row.filePath).readBytes()) }; exporter.markExported(row.packageId); "Saved. Hand the file to the ANM; it counts as delivered only after the ANM imports it and the acknowledgement comes back." }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work("Importing") {
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@work "Could not read the file"
            if (bytes.size > 8_000_000) return@work "That file is too large to be a shift package"
            val p = pairing ?: return@work "Pair with the hub first"; val me = identity ?: return@work "Create the identity first"
            val kept = File(ctx.filesDir, "shift_inbox").also { it.mkdirs() }.resolve("in-${System.currentTimeMillis()}.amshift").also { it.writeBytes(bytes) }
            val client = HubClient(p.url, p.certSha256)
            try {
                val reply = client.importShift(client.login(me), bytes)
                @Suppress("UNCHECKED_CAST") val ack = ShiftPackage.verifyAck(reply["acknowledgement"] as Map<String, Any?>, p.hubKeyHex)
                if (ack == null) "Hub reply could not be verified; the file is kept on this phone" else { kept.delete(); "Hub result: ${ack.status} (applied ${ack.applied}, already had ${ack.duplicate}, conflicts ${ack.conflict}, rejected ${ack.rejected})" }
            } catch (e: HubException) { if (e.code in 400..499) { "The hub did not accept this package: ${e.message}. The file is kept so it can be checked." } else throw e }
            catch (e: java.io.IOException) { "The hub could not be reached. The file is kept on this phone; try again when the hub is on the network." }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (isAnm) "Import shift package" else "End of shift", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(if (isAnm) "Pick a package file from an ASHA and send it to the hub. Nothing is saved on this phone as 'imported' until the hub's signed acknowledgement checks out."
        else "Packages are sealed so only the ANM hub can read them. A package stays 'waiting' until the hub's signed acknowledgement comes back. Nothing on this phone is deleted.", style = MaterialTheme.typography.bodySmall)
        if (identity == null) Text("This phone has no identity yet. Create it on the Wi-Fi link screen first.", color = MaterialTheme.colorScheme.error)

        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (pairing == null) "1. Pair with the hub" else "Paired with the hub (${pairing!!.orgCode})", fontWeight = FontWeight.Bold)
            if (pairing == null) {
                OutlinedTextField(url, { url = it }, label = { Text("Hub address, e.g. https://192.168.1.20:8443") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(pin, { pin = it.trim() }, label = { Text("Hub certificate fingerprint (shown on the hub)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(org, { org = it.trim() }, label = { Text("Mandal code") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(code, { code = it.trim() }, label = { Text("One-time enrolment code from the ANM") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Button(enabled = !busy && identity != null && url.startsWith("https://") && pin.length == 64 && org.isNotBlank() && code.isNotBlank(), onClick = {
                    work("Pairing") { val me = identity!!; val client = HubClient(url.trim(), pin); val key = client.hubPublicKeyHex(); try { client.enrol(me, code) } catch (e: HubException) { if (e.code != 409) throw e; client.login(me) }
                        val p = HubPairing(url.trim(), pin.lowercase(), key, org, me.workerId); store.save(p); pairing = p; code = ""; "Paired. The hub key was pinned." } }) { Text("Pair") }
            } else { Text(pairing!!.url, style = MaterialTheme.typography.bodySmall); OutlinedButton({ store.clear(); pairing = null }) { Text("Forget this hub") } }
        } }

        if (pairing != null && identity != null) {
            if (isAnm) Button(enabled = !busy, onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) { Text("Choose a package file and send to hub") }
            else {
                val s = summary
                Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
                    Text("Ready to export", fontWeight = FontWeight.Bold)
                    if (s == null) Text("Checking…") else Text("${s.households} households, ${s.members} members, ${s.visits} visits, ${s.appointments} appointments, ${s.referrals} referrals new or changed since the last export" + if (s.skipped > 0) " (${s.skipped} skipped: not exportable)" else "")
                } }
                Button(enabled = !busy && (summary?.total ?: 0) > 0, modifier = Modifier.fillMaxWidth(), onClick = {
                    work("Creating package") { val prep = exporter.prepare(pairing!!.workerCode); val row = exporter.create(pairing!!, identity!!, prep); "Package ${row.packageId} created with ${row.opCount} records. Now send it to the hub, save it or share it." } }) { Text("Create shift package") }
            }
        }
        if (message.isNotBlank()) Text(message, fontWeight = FontWeight.Medium)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

        if (!isAnm && rows.isNotEmpty()) {
            Text("Submissions", fontWeight = FontWeight.Bold)
            val fmt = remember { SimpleDateFormat("d MMM HH:mm", Locale.US) }
            rows.forEach { r -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${r.shiftDate} · ${r.opCount} records · ${fmt.format(Date(r.createdAt))}", fontWeight = FontWeight.Medium)
                Text(ShiftStatus.label(r.status), color = if (r.status == ShiftStatus.ACKNOWLEDGED) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                if (r.ackAt != null) Text("Hub: ${r.ackStatus} · applied ${r.ackApplied}, duplicate ${r.ackDuplicate}, conflicts ${r.ackConflict}, rejected ${r.ackRejected}", style = MaterialTheme.typography.bodySmall)
                if (r.reviewStatus != null) Text("ANM review: ${r.reviewStatus}" + (r.reviewNote?.takeIf { it.isNotBlank() }?.let { " — $it" } ?: ""), style = MaterialTheme.typography.bodySmall)
                if (r.status == ShiftStatus.ACKNOWLEDGED || r.status == ShiftStatus.PARTIAL) OutlinedButton(enabled = !busy, onClick = { work("Checking review") { refreshReview(r) } }) { Text("Check ANM review") }
                if (r.status != ShiftStatus.ACKNOWLEDGED) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(enabled = !busy && pairing != null, onClick = { work("Sending") { sendToHub(r) } }) { Text("Send to hub") }
                    OutlinedButton(enabled = !busy, onClick = { saveId = r.packageId; saver.launch("aarogyamitra-shift-${r.shiftDate}.amshift") }) { Text("Save") }
                    OutlinedButton(enabled = !busy, onClick = {
                        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".shiftfiles", File(r.filePath))
                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share shift package"))
                        io.execute { exporter.markExported(r.packageId, ShiftStatus.WAITING_FOR_ANM); reload() } }) { Text("Share") }
                } } } }
        }
    }
}
