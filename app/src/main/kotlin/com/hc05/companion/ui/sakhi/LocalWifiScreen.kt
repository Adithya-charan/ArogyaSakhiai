package com.hc05.companion.ui.sakhi

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString
import com.hc05.companion.core.p2p.FollowUpAction
import com.hc05.companion.core.p2p.Role
import com.hc05.companion.network.NetworkController
import com.hc05.companion.network.RefLine
import kotlinx.coroutines.delay

/**
 * Two phones on one normal local Wi-Fi network or one phone's hotspot. Direct TCP only: no Wi-Fi Direct, no internet, no relay/mesh.
 * The hotspot phone (usually the ASHA) runs the local server; the other phone finds it (mDNS) or is given its address, pairs, and connects.
 */
@Composable
fun LocalWifiScreen(onBack: () -> Unit, onAdvancedDirect: () -> Unit) {
    val context = LocalContext.current
    val net = remember { NetworkController(context) }
    DisposableEffect(Unit) { net.startLanOnly(); onDispose { net.stopLan() } }
    val identity by net.identity.collectAsState(); val problem by net.identityProblem.collectAsState(); val pairing by net.pairing.collectAsState()
    val busy by net.busy.collectAsState(); val result by net.result.collectAsState(); val snap by net.snapshot.collectAsState(); val log by net.log.collectAsState()
    val lan by net.lan.collectAsState()
    var workerId by remember { mutableStateOf("") }; var manual by remember { mutableStateOf(net.lastHost()) }
    var memberRef by remember { mutableStateOf("") }; var reason by remember { mutableStateOf("") }; var urgent by remember { mutableStateOf(false) }
    var updateRef by remember { mutableStateOf("") }; var updateText by remember { mutableStateOf("") }
    var followUpFor by remember { mutableStateOf("") }; var showHistory by remember { mutableStateOf(false) }
    // Android 17 / targetSdk 37 adds a runtime "local network" permission; older versions have no such permission, so nothing is asked there.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 37) ask.launch(arrayOf("android.permission.ACCESS_LOCAL_NETWORK")) }
    LaunchedEffect(Unit) { while (true) { delay(2000); net.refreshAsync() } }
    val firstPaired = snap.trusted.firstOrNull()
    val target = manual.trim().ifEmpty { lan.found.firstOrNull()?.host ?: "" }

    Column(Modifier.fillMaxSize().background(HcColors.Background).statusBarsPadding().navigationBarsPadding()) {
        SakhiTopBar(onBack = onBack, title = hcString(LocR.string.lw_title))
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Pairing approval is always the first thing on screen so it can be answered inside the time limit.
            pairing?.let { pr -> item { SakhiCard(Modifier.fillMaxWidth()) {
                Text(hcString(LocR.string.lw_pairing_request), style = MaterialTheme.typography.titleMedium)
                Text(hcString(LocR.string.lw_code, pr.code), style = MaterialTheme.typography.headlineMedium, color = HcColors.Primary)
                Text(hcString(LocR.string.lw_pair_peer, pr.peerName, pr.peerRole.toString()), style = MaterialTheme.typography.bodySmall)
                Text(hcString(LocR.string.lw_approve), style = MaterialTheme.typography.titleMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.answerPairing(true) })
                Text(hcString(LocR.string.lw_decline), style = MaterialTheme.typography.titleMedium, color = HcColors.Urgent, modifier = Modifier.clickable { net.answerPairing(false) })
            } } }
            item { SakhiCard(Modifier.fillMaxWidth()) {
                Text(hcString(LocR.string.lw_same_network), style = MaterialTheme.typography.titleMedium, color = HcColors.Primary)
                Text(hcString(LocR.string.lw_direct_note, net.deviceInfo()), style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary)
                if (busy.isNotEmpty()) Text(hcString(LocR.string.lw_working, busy), style = MaterialTheme.typography.bodySmall, color = HcColors.Primary)
                if (result.isNotEmpty()) Text(result, style = MaterialTheme.typography.bodySmall, color = if (result.startsWith("PASS")) HcColors.Primary else HcColors.Urgent)
            } }
            item { SakhiCard(Modifier.fillMaxWidth()) {
                val id = identity
                if (id != null) {
                    Text(hcString(LocR.string.lw_this_device, id.role.name, id.workerId), style = MaterialTheme.typography.titleMedium)
                    Text(hcString(LocR.string.lw_device_key, id.deviceId), style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary)
                } else {
                    Text(problem ?: hcString(LocR.string.lw_setup), style = MaterialTheme.typography.titleMedium, color = if (problem != null) HcColors.Urgent else HcColors.Primary)
                    OutlinedTextField(value = workerId, onValueChange = { workerId = it.filter { c -> c.isLetterOrDigit() || c == '-' }.take(24) }, label = { Text(hcString(LocR.string.lw_worker_id_label)) }, singleLine = true)
                    Text(hcString(LocR.string.lw_create_asha), style = MaterialTheme.typography.titleMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.createIdentity(Role.ASHA, workerId) })
                    Text(hcString(LocR.string.lw_create_anm), style = MaterialTheme.typography.titleMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.createIdentity(Role.ANM, workerId) })
                    if (problem != null) Text(hcString(LocR.string.lw_reset_identity), style = MaterialTheme.typography.titleMedium, color = HcColors.Urgent, modifier = Modifier.clickable { net.resetIdentity() })
                }
            } }
            if (identity != null) item { SakhiCard(Modifier.fillMaxWidth()) {
                Text(hcString(LocR.string.lw_server_title), style = MaterialTheme.typography.titleMedium)
                Text(hcString(LocR.string.lw_server_help), style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary)
                if (!lan.serving) Text(hcString(LocR.string.lw_start_server), style = MaterialTheme.typography.titleMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.startLanServer() })
                else {
                    Text(hcString(LocR.string.lw_server_running), style = MaterialTheme.typography.bodySmall)
                    (if (lan.addresses.isEmpty()) listOf(hcString(LocR.string.lw_no_address)) else lan.addresses).forEach { Text(it, style = MaterialTheme.typography.titleMedium, color = HcColors.Primary) }
                    Text(hcString(LocR.string.lw_stop_server), style = MaterialTheme.typography.titleMedium, color = HcColors.Urgent, modifier = Modifier.clickable { net.stopLanServer() })
                }
                if (lan.status.isNotEmpty()) Text(lan.status, style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary)
            } }
            if (identity != null) item { SakhiCard(Modifier.fillMaxWidth()) {
                Text(hcString(LocR.string.lw_client_title), style = MaterialTheme.typography.titleMedium)
                Text(hcString(LocR.string.lw_client_help), style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary)
                Text(hcString(LocR.string.lw_find_phone), style = MaterialTheme.typography.titleMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.lanDiscover() })
                lan.found.forEach { f -> Text(hcString(LocR.string.lw_found, f.name, f.host, f.port.toString()), style = MaterialTheme.typography.bodyMedium, color = HcColors.Primary, modifier = Modifier.clickable { manual = f.host }) }
                OutlinedTextField(value = manual, onValueChange = { manual = it.filter { c -> c.isDigit() || c == '.' }.take(15) }, label = { Text(hcString(LocR.string.lw_manual_address)) }, singleLine = true)
                if (target.isNotEmpty()) {
                    Text(hcString(LocR.string.lw_pair_with, target), style = MaterialTheme.typography.titleMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.lanPair(target) })
                    if (firstPaired != null) {
                        Text(hcString(LocR.string.lw_sync_with, target), style = MaterialTheme.typography.titleMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.lanSync(target) }.padding(vertical = 8.dp))
                        Text(hcString(LocR.string.lw_sync_help), style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary)
                    }
                }
            } }
            if (identity != null) item { SakhiCard(Modifier.fillMaxWidth()) {
                Text(hcString(LocR.string.lw_paired_devices), style = MaterialTheme.typography.titleMedium)
                if (snap.trusted.isEmpty()) Text(hcString(LocR.string.lw_none_yet), style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary)
                snap.trusted.forEach { (id, name) -> Text(hcString(LocR.string.lw_tap_revoke, name, id), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.clickable { net.revoke(id) }) }
            } }
            if (identity?.role == Role.ASHA && firstPaired != null) item { SakhiCard(Modifier.fillMaxWidth()) {
                Text(hcString(LocR.string.lw_new_referral_to, firstPaired.second), style = MaterialTheme.typography.titleMedium)
                Text(hcString(LocR.string.lw_made_up), style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary)
                OutlinedTextField(value = memberRef, onValueChange = { memberRef = it.filter { c -> c.isLetterOrDigit() || c == '-' || c == '_' }.take(64) }, label = { Text(hcString(LocR.string.lw_register_id)) }, singleLine = true)
                OutlinedTextField(value = reason, onValueChange = { reason = it.take(400) }, label = { Text(hcString(LocR.string.lw_why_referred)) })
                Text(if (urgent) hcString(LocR.string.lw_urgent_on) else hcString(LocR.string.lw_urgent_off), style = MaterialTheme.typography.bodyMedium, color = if (urgent) HcColors.Urgent else HcColors.Primary, modifier = Modifier.clickable { urgent = !urgent }.padding(vertical = 8.dp))
                Text(hcString(LocR.string.lw_save_referral), style = MaterialTheme.typography.titleMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.createReferralFor(firstPaired.first, memberRef, reason, urgent); reason = ""; urgent = false }.padding(vertical = 8.dp))
                Text(hcString(LocR.string.lw_test_referral, firstPaired.second), style = MaterialTheme.typography.bodyMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.createTestReferralFor(firstPaired.first, true) }.padding(vertical = 8.dp))
            } }
            if (identity != null && snap.referrals.isNotEmpty()) item { SakhiCard(Modifier.fillMaxWidth()) {
                Text(hcString(LocR.string.lw_referrals), style = MaterialTheme.typography.titleMedium)
                Text(hcString(LocR.string.lw_waiting_failed, snap.pending.toString(), snap.failed.size.toString()), style = MaterialTheme.typography.bodySmall)
                snap.failed.forEach { Text(hcString(LocR.string.lw_failed_line, it), style = MaterialTheme.typography.bodySmall, color = HcColors.Urgent) }
                snap.referrals.forEach { r ->
                    Text((if (r.urgent) hcString(LocR.string.lw_urgent_prefix) else "") + "${r.memberRef}  ${r.reason}", style = MaterialTheme.typography.bodyMedium, color = if (r.urgent) HcColors.Urgent else HcColors.TextPrimary, modifier = Modifier.padding(top = 12.dp))
                    Text(referralStatusLabel(r), style = MaterialTheme.typography.titleSmall, color = HcColors.Primary)
                    Text(r.id, style = MaterialTheme.typography.labelSmall, color = HcColors.TextSecondary)
                    r.followUps.forEach { f -> Text("- ${followUpLabel(f.action)}  (${f.workerId})", style = MaterialTheme.typography.bodySmall) }
                    if (r.incoming && identity?.role == Role.ANM) {
                        if (r.status == "RECEIVED") Text(hcString(LocR.string.lw_acknowledge), style = MaterialTheme.typography.titleMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.acknowledge(r.id) }.padding(vertical = 8.dp))
                        if (r.status == "ACKNOWLEDGED") Text(hcString(LocR.string.lw_mark_reviewed), style = MaterialTheme.typography.titleMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.review(r.id) }.padding(vertical = 8.dp))
                    }
                    Text(if (followUpFor == r.id) hcString(LocR.string.lw_close) else hcString(LocR.string.lw_add_followup), style = MaterialTheme.typography.bodyMedium, color = HcColors.Primary, modifier = Modifier.clickable { followUpFor = if (followUpFor == r.id) "" else r.id }.padding(vertical = 8.dp))
                    if (followUpFor == r.id) FollowUpAction.values().forEach { a ->
                        Text("   " + followUpLabel(a.name), style = MaterialTheme.typography.bodyMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.recordFollowUp(r.id, a); followUpFor = "" }.padding(vertical = 10.dp))
                    }
                }
            } }
            if (identity != null && snap.conflicts.isNotEmpty()) item { SakhiCard(Modifier.fillMaxWidth()) {
                Text(hcString(LocR.string.lw_conflict_title), style = MaterialTheme.typography.titleMedium, color = HcColors.Urgent)
                Text(hcString(LocR.string.lw_conflict_note), style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary)
                snap.conflicts.forEach { c ->
                    Text(c.memberRef, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp))
                    c.versions.forEach { v ->
                        Text("${v.workerId}: ${v.text}", style = MaterialTheme.typography.bodyMedium)
                        if (identity?.role == Role.ANM) Text(hcString(LocR.string.lw_keep_this), style = MaterialTheme.typography.bodyMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.resolveConflict(c.id, v.updateId) }.padding(vertical = 8.dp))
                    }
                }
            } }
            if (identity != null && firstPaired != null) item { SakhiCard(Modifier.fillMaxWidth()) {
                Text(hcString(LocR.string.lw_update_for, firstPaired.second), style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(value = updateRef, onValueChange = { updateRef = it.filter { c -> c.isLetterOrDigit() || c == '-' || c == '_' }.take(64) }, label = { Text(hcString(LocR.string.lw_register_id_h)) }, singleLine = true)
                OutlinedTextField(value = updateText, onValueChange = { updateText = it.take(400) }, label = { Text(hcString(LocR.string.lw_what_changed)) })
                Text(hcString(LocR.string.lw_save_update), style = MaterialTheme.typography.titleMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.sendHouseholdUpdate(firstPaired.first, updateRef, updateText); updateText = "" }.padding(vertical = 8.dp))
                snap.updates.forEach { x -> Text("${x.memberRef}  ${x.workerId}: ${x.text}" + when (x.status) { "CONFLICT" -> hcString(LocR.string.lw_needs_review); "SUPERSEDED" -> hcString(LocR.string.lw_replaced); else -> "" }, style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary) }
            } }
            if (identity != null && snap.history.isNotEmpty()) item { SakhiCard(Modifier.fillMaxWidth()) {
                Text(if (showHistory) hcString(LocR.string.lw_history_hide) else hcString(LocR.string.lw_history_show), style = MaterialTheme.typography.titleMedium, modifier = Modifier.clickable { showHistory = !showHistory }.padding(vertical = 6.dp))
                if (showHistory) snap.history.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary) }
            } }
            item { SakhiCard(Modifier.fillMaxWidth()) {
                Text(hcString(LocR.string.lw_log_title), style = MaterialTheme.typography.titleMedium)
                log.takeLast(14).forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary) }
                Text(hcString(LocR.string.lw_advanced), style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary, modifier = Modifier.clickable { onAdvancedDirect() })
            } }
        }
    }
}

/** What the delivery status means, in words a worker can act on. */
@Composable
private fun referralStatusLabel(r: RefLine): String = if (r.incoming) when (r.status) {
    "RECEIVED" -> hcString(LocR.string.lw_in_received)
    "ACKNOWLEDGED" -> hcString(LocR.string.lw_in_ack)
    "REVIEWED" -> hcString(LocR.string.lw_in_reviewed)
    else -> r.status
} else when (r.status) {
    "PENDING_TRANSFER" -> hcString(LocR.string.lw_out_pending)
    "TRANSFERRING" -> hcString(LocR.string.lw_out_transferring)
    "DELIVERED" -> hcString(LocR.string.lw_out_delivered)
    "ACKNOWLEDGED" -> hcString(LocR.string.lw_out_ack)
    "REVIEWED" -> hcString(LocR.string.lw_out_reviewed)
    "FAILED" -> hcString(LocR.string.lw_out_failed)
    else -> r.status
}

@Composable
private fun followUpLabel(action: String): String = when (action) {
    "REACHED_FACILITY" -> hcString(LocR.string.lw_fu_reached)
    "DID_NOT_GO" -> hcString(LocR.string.lw_fu_did_not_go)
    "VISITED_AT_HOME" -> hcString(LocR.string.lw_fu_visited_home)
    "NEEDS_HOME_VISIT" -> hcString(LocR.string.lw_fu_needs_home)
    else -> action
}
