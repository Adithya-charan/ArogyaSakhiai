package com.hc05.companion.anm

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hc05.companion.network.NetState
import com.hc05.companion.network.NetworkController
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Wi-Fi Direct link for both roles, built on the existing WifiDirectManager and the existing encrypted pairing and transfer.
 * The ANM phone asks to be group owner and listens (see [AnmLinkService]); the ASHA phone connects, pairs and syncs.
 * Nothing here needs a router, hotspot, mobile data, Bluetooth or internet; Wi-Fi must be switched on.
 */
@Composable
fun DirectLinkScreen(isAnm: Boolean) {
    val ctx = LocalContext.current; val net = remember { NetworkController.shared(ctx) }
    LaunchedEffect(Unit) { net.start() }
    val state by net.wifi.state.collectAsState(); val peers by net.wifi.peers.collectAsState(); val group by net.wifi.groupInfo.collectAsState(); val err by net.wifi.lastError.collectAsState()
    val pairing by net.pairing.collectAsState(); val result by net.result.collectAsState(); val busy by net.busy.collectAsState(); val snap by net.snapshot.collectAsState(); val lan by net.lan.collectAsState()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    val client = group?.let { !it.isGroupOwner } == true
    val ownerHost = group?.groupOwnerAddress?.hostAddress
    // The ASHA phone, as the client, reconnects regularly so queued referrals go out and the ANM's acknowledgement comes back.
    if (!isAnm && client && ownerHost != null && snap.trusted.isNotEmpty()) LaunchedEffect(ownerHost) { while (true) { if (net.busy.value.isEmpty()) net.lanSync(ownerHost); delay(5000) } }
    LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text(if (isAnm) "ANM direct link (group owner, listening)" else "ASHA direct link", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Wi-Fi Direct supported: ${if (net.wifi.supported) "yes" else "NO - this phone cannot use Wi-Fi Direct"} · ${net.deviceInfo()}", style = MaterialTheme.typography.bodySmall)
            Text("State: ${state.name} · ${if (lan.serving) "listening for referrals" else "not listening"}${group?.let { " · group ${if (it.isGroupOwner) "owner" else "client"} ${ownerHost.orEmpty()}" }.orEmpty()}")
            err?.let { Text(it, color = MaterialTheme.colorScheme.error) } }
        if (net.wifi.missingPermissions().isNotEmpty()) item { Button({ ask.launch((if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))) }) { Text("Allow nearby devices") } }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ net.wifi.discover() }, enabled = net.wifi.supported) { Text("Search for phones") }
            if (isAnm) OutlinedButton({ AnmLinkService.start(ctx) }) { Text("Start listening") }
            OutlinedButton({ net.wifi.disconnect() }) { Text("Disconnect") } } }
        items(peers) { p -> Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) { Row(Modifier.padding(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("${p.name.ifEmpty { p.address }}", Modifier.weight(1f)); TextButton({ net.wifi.connect(p.address, receiverPreferred = isAnm) }) { Text("Connect") } } } }
        if (!isAnm && client && ownerHost != null) item { Button({ net.lanPair(ownerHost) }, enabled = busy.isEmpty()) { Text("Pair with ANM (compare the 6-digit code)") } }
        item { Text("Paired phones: ${snap.trusted.joinToString { it.second }.ifEmpty { "none" }}", fontWeight = FontWeight.SemiBold) }
        if (!isAnm) item {
            val shiftLine by net.shiftSend.collectAsState()
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button({ snap.trusted.firstOrNull()?.let { net.sendShiftDataFor(it.first) } }, enabled = snap.trusted.isNotEmpty() && busy.isEmpty(), modifier = Modifier.fillMaxWidth()) { Text("Send all shift data to the ANM phone") }
                Text("Sends the households, members, visits, appointments and referrals on this phone to the paired ANM phone over the direct link. Nothing here is changed or deleted.", style = MaterialTheme.typography.bodySmall)
                if (shiftLine.isNotEmpty()) Text(shiftLine, fontWeight = FontWeight.SemiBold)
            }
        }
        if (busy.isNotEmpty()) item { Text("Working: $busy…") }
        if (result.isNotEmpty()) item { Text(result) }
        if (!isAnm) {
            val acked = snap.referrals.filter { !it.incoming && it.urgent && (it.status == "ACKNOWLEDGED" || it.status == "REVIEWED") }
            items(acked) { r -> Surface(color = androidx.compose.ui.graphics.Color(0xFF1B6E3C)) { Text("✔ ANM ACKNOWLEDGED YOUR EMERGENCY\n${r.id} · acknowledged ${SimpleDateFormat("d MMM HH:mm:ss", Locale.US).format(Date(r.updatedAt))}", Modifier.fillMaxWidth().padding(12.dp), color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold) } }
            items(snap.referrals.filter { !it.incoming && !(it.status == "ACKNOWLEDGED" || it.status == "REVIEWED") }) { r -> Text("${r.id}: ${r.status}${if (r.urgent) " (emergency)" else ""}. Delivery is only confirmed when the ANM phone has saved it.") }
        }
    }
    pairing?.let { p -> AlertDialog(onDismissRequest = {}, title = { Text("Compare this code on both phones") }, text = { Text("${p.code}\n\nWith ${p.peerName} (${p.peerRole}). Approve only if the code is identical on both screens.") },
        confirmButton = { TextButton({ net.answerPairing(true) }) { Text("Codes match") } }, dismissButton = { TextButton({ net.answerPairing(false) }) { Text("Reject") } }) }
}
