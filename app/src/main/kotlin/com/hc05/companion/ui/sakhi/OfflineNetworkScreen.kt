package com.hc05.companion.ui.sakhi

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.network.NetState
import com.hc05.companion.network.NetworkController
import com.hc05.companion.core.p2p.Role
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** State labels in English, Hindi and Telugu (Hindi/Telugu written by the developer, not yet reviewed by a native speaker). */
private fun label(s: NetState): String {
    val en = mapOf(NetState.UNSUPPORTED to "Unsupported device", NetState.IDLE to "Ready", NetState.SEARCHING to "Searching", NetState.DEVICE_FOUND to "Device found",
        NetState.AWAITING_APPROVAL to "Awaiting approval", NetState.CONNECTING to "Connecting", NetState.CONNECTED to "Connected (not yet verified)", NetState.AUTHENTICATED to "Authenticated",
        NetState.TRANSFERRING to "Transferring", NetState.VERIFYING to "Verifying", NetState.RECEIVED to "Received", NetState.FAILED to "Failed", NetState.DISCONNECTED to "Disconnected")
    val hi = mapOf(NetState.UNSUPPORTED to "यह फ़ोन समर्थित नहीं है", NetState.IDLE to "तैयार", NetState.SEARCHING to "खोज रहे हैं", NetState.DEVICE_FOUND to "डिवाइस मिला",
        NetState.AWAITING_APPROVAL to "अनुमति की प्रतीक्षा", NetState.CONNECTING to "जुड़ रहे हैं", NetState.CONNECTED to "जुड़ा (सत्यापन बाकी)", NetState.AUTHENTICATED to "सत्यापित",
        NetState.TRANSFERRING to "भेज रहे हैं", NetState.VERIFYING to "जाँच हो रही है", NetState.RECEIVED to "प्राप्त हुआ", NetState.FAILED to "विफल", NetState.DISCONNECTED to "कनेक्शन टूटा")
    val te = mapOf(NetState.UNSUPPORTED to "ఈ ఫోన్ మద్దతు ఇవ్వదు", NetState.IDLE to "సిద్ధం", NetState.SEARCHING to "వెతుకుతోంది", NetState.DEVICE_FOUND to "పరికరం దొరికింది",
        NetState.AWAITING_APPROVAL to "అనుమతి కోసం ఎదురు చూస్తోంది", NetState.CONNECTING to "కనెక్ట్ అవుతోంది", NetState.CONNECTED to "కనెక్ట్ అయింది (ధృవీకరణ మిగిలింది)", NetState.AUTHENTICATED to "ధృవీకరించబడింది",
        NetState.TRANSFERRING to "పంపుతోంది", NetState.VERIFYING to "తనిఖీ చేస్తోంది", NetState.RECEIVED to "అందింది", NetState.FAILED to "విఫలమైంది", NetState.DISCONNECTED to "కనెక్షన్ తెగింది")
    return when (Locale.getDefault().language) { "hi" -> hi; "te" -> te; else -> en }[s] ?: s.name
}

@Composable
fun OfflineNetworkScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val net = remember { NetworkController(context) }
    val wifi = net.wifi
    DisposableEffect(Unit) { net.start(); onDispose { net.stop() } }
    val state by wifi.state.collectAsState(); val peers by wifi.peers.collectAsState(); val error by wifi.lastError.collectAsState(); val group by wifi.groupInfo.collectAsState()
    val identity by net.identity.collectAsState(); val problem by net.identityProblem.collectAsState(); val pairing by net.pairing.collectAsState()
    val busy by net.busy.collectAsState(); val result by net.result.collectAsState(); val snap by net.snapshot.collectAsState(); val log by net.log.collectAsState()
    var workerId by remember { mutableStateOf("") }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (wifi.missingPermissions().isEmpty()) wifi.discover() }
    val perms = if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    val firstPaired = snap.trusted.firstOrNull()

    Column(Modifier.fillMaxSize().background(HcColors.Background).statusBarsPadding().navigationBarsPadding()) {
        SakhiTopBar(onBack = onBack, title = "Offline healthcare network")
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { SakhiCard(Modifier.fillMaxWidth()) {
                Text(label(state), style = MaterialTheme.typography.titleMedium, color = HcColors.Primary)
                Text(net.deviceInfo() + " | Wi-Fi Direct: " + if (wifi.supported) "supported" else "NOT supported", style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary)
                if (state == NetState.UNSUPPORTED) Text("This phone has no Wi-Fi Direct. Nothing is sent; all other features keep working.", style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary)
                group?.let { Text("Connected. This phone is the " + (if (it.isGroupOwner) "GROUP OWNER (listens)" else "CLIENT (connects)") + ", owner address " + (it.groupOwnerAddress?.hostAddress ?: "?"), style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary) }
                if (busy.isNotEmpty()) Text("Working: $busy...", style = MaterialTheme.typography.bodySmall, color = HcColors.Primary)
                error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = HcColors.Urgent) }
                if (result.isNotEmpty()) Text(result, style = MaterialTheme.typography.bodySmall, color = if (result.startsWith("PASS")) HcColors.Primary else HcColors.Urgent)
            } }

            // identity
            item { SakhiCard(Modifier.fillMaxWidth()) {
                val id = identity
                if (id != null) {
                    Text("This device: ${id.role.name} ${id.workerId}", style = MaterialTheme.typography.titleMedium)
                    Text("Device ${id.deviceId}, key fingerprint ${com.hc05.companion.core.p2p.Crypto.hex(com.hc05.companion.core.p2p.Crypto.sha256(id.publicBytes)).take(12)}. The private key is stored encrypted with an Android Keystore key.", style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary)
                    Text("Reset identity (revokes all pairings)", style = MaterialTheme.typography.bodySmall, color = HcColors.Urgent, modifier = Modifier.clickable { net.resetIdentity() })
                } else {
                    Text(problem ?: "Set up this phone", style = MaterialTheme.typography.titleMedium, color = if (problem != null) HcColors.Urgent else HcColors.Primary)
                    OutlinedTextField(value = workerId, onValueChange = { workerId = it.filter { c -> c.isLetterOrDigit() || c == '-' }.take(24) }, label = { Text("Worker id (synthetic), e.g. ASHA-01") }, singleLine = true)
                    Text("Create as ASHA worker", style = MaterialTheme.typography.titleMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.createIdentity(Role.ASHA, workerId) })
                    Text("Create as ANM", style = MaterialTheme.typography.titleMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.createIdentity(Role.ANM, workerId) })
                    if (problem != null) Text("Reset identity", style = MaterialTheme.typography.titleMedium, color = HcColors.Urgent, modifier = Modifier.clickable { net.resetIdentity() })
                }
            } }

            if (state != NetState.UNSUPPORTED) item {
                SakhiCard(Modifier.fillMaxWidth(), onClick = { if (wifi.missingPermissions().isEmpty()) wifi.discover() else ask.launch(perms) }) {
                    Text(if (state == NetState.FAILED) "Retry search" else "Find nearby phones", style = MaterialTheme.typography.titleMedium, color = HcColors.Primary)
                } }
            items(peers) { p -> SakhiCard(Modifier.fillMaxWidth()) {
                Text(p.name.ifBlank { p.address }, style = MaterialTheme.typography.titleMedium)
                Text("Any Wi-Fi Direct phone may appear here; it is trusted only after pairing.", style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary)
                Text("Connect as RECEIVER (this phone listens)", style = MaterialTheme.typography.bodyMedium, color = HcColors.Primary, modifier = Modifier.clickable { wifi.connect(p.address, true) })
                Text("Connect as SENDER (this phone connects)", style = MaterialTheme.typography.bodyMedium, color = HcColors.Primary, modifier = Modifier.clickable { wifi.connect(p.address, false) })
            } }
            if (group != null) item { SakhiCard(Modifier.fillMaxWidth()) {
                Text("Step 1: connection test (no pairing, no patient data)", style = MaterialTheme.typography.titleMedium)
                Text("Run on BOTH phones. The owner listens, the client sends a fixed test message and times the round trip.", style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary)
                Text("Run connection test", style = MaterialTheme.typography.titleMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.runDiagnostic() })
                Text("Disconnect", style = MaterialTheme.typography.titleMedium, color = HcColors.Urgent, modifier = Modifier.clickable { wifi.disconnect() })
            } }
            if (group != null && identity != null) item { SakhiCard(Modifier.fillMaxWidth()) {
                Text("Step 2: pair these two phones", style = MaterialTheme.typography.titleMedium)
                val pr = pairing
                if (pr == null) {
                    Text("Tap on BOTH phones. A 6-digit code appears; it must match on both screens before you approve.", style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary)
                    Text("Start pairing", style = MaterialTheme.typography.titleMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.runPairing() })
                } else {
                    Text("Code: ${pr.code}", style = MaterialTheme.typography.headlineMedium, color = HcColors.Primary)
                    Text("Other phone: ${pr.peerName}, role ${pr.peerRole}. Approve only if the code matches the other screen.", style = MaterialTheme.typography.bodySmall)
                    Text("Approve", style = MaterialTheme.typography.titleMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.answerPairing(true) })
                    Text("Decline", style = MaterialTheme.typography.titleMedium, color = HcColors.Urgent, modifier = Modifier.clickable { net.answerPairing(false) })
                }
            } }
            if (identity != null) item { SakhiCard(Modifier.fillMaxWidth()) {
                Text("Paired devices", style = MaterialTheme.typography.titleMedium)
                if (snap.trusted.isEmpty()) Text("None yet.", style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary)
                snap.trusted.forEach { (id, name) ->
                    Text("$name  [$id]  - tap to revoke", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.clickable { net.revoke(id) })
                }
            } }
            if (identity != null && (firstPaired != null || snap.referrals.isNotEmpty())) item { SakhiCard(Modifier.fillMaxWidth()) {
                Text("Step 3: synthetic referral transfer", style = MaterialTheme.typography.titleMedium)
                Text("Pending ${snap.pending} | sending ${snap.inProgress} | delivered-to-relay ${snap.delivered} | failed ${snap.failed.size} | urgent not yet acknowledged ${snap.urgentOutstanding}", style = MaterialTheme.typography.bodySmall)
                if (identity?.role == Role.ASHA && firstPaired != null) Text("Create URGENT test referral for ${firstPaired.second}", style = MaterialTheme.typography.titleMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.trusted(firstPaired.first)?.let { net.createTestReferral(it, true) } })
                if (identity?.role == Role.ASHA && firstPaired != null) Text("Send queued (client phone)", style = MaterialTheme.typography.titleMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.runSend(firstPaired.first) })
                if (identity?.role == Role.ANM) Text("Receive (group-owner phone)", style = MaterialTheme.typography.titleMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.runReceive() })
                snap.failed.forEach { Text("FAILED $it", style = MaterialTheme.typography.bodySmall, color = HcColors.Urgent) }
                snap.referrals.forEach { r ->
                    Text(r.text, style = MaterialTheme.typography.bodySmall)
                    if (r.incoming && identity?.role == Role.ANM) {
                        if (r.status == "RECEIVED") Text("Acknowledge", style = MaterialTheme.typography.bodyMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.acknowledge(r.id) })
                        if (r.status == "ACKNOWLEDGED") Text("Mark reviewed", style = MaterialTheme.typography.bodyMedium, color = HcColors.Primary, modifier = Modifier.clickable { net.review(r.id) })
                    }
                }
                Text("DELIVERED means the other phone saved it and acknowledged. It does not mean clinical review or that the patient reached a facility.", style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary)
            } }
            item { SakhiCard(Modifier.fillMaxWidth()) {
                Text("Log (no patient information)", style = MaterialTheme.typography.titleMedium)
                log.takeLast(12).forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary) }
            } }
        }
    }
}
