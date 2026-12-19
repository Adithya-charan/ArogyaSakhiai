package com.hc05.companion.anm

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.hc05.companion.core.p2p.Role
import com.hc05.companion.network.NetworkController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Red = Color(0xFFB3261E); private val Amber = Color(0xFF9A5B00); private val Green = Color(0xFF1B6E3C); private val Ink = Color(0xFF1B1F23)
private object R { const val HOME = "anm_home"; const val ALERTS = "anm_alerts"; const val ALERT = "anm_alert/{id}"; const val WORKERS = "anm_workers"; const val HISTORY = "anm_history"
    const val NOTICE = "anm_notice"; const val CONF = "anm_conf"; const val CONTACTS = "anm_contacts"; const val SETTINGS = "anm_settings"; const val LINK = "anm_link"; const val SHIFT = "anm_shift"; const val SHIFT_DATA = "anm_shift_data" }

private fun time(t: Long) = SimpleDateFormat("d MMM HH:mm:ss", Locale.US).format(Date(t))
private fun elapsed(from: Long, now: Long): String { val s = ((now - from) / 1000).coerceAtLeast(0); return if (s < 60) "${s}s" else if (s < 3600) "${s / 60}m ${s % 60}s" else "${s / 3600}h ${(s % 3600) / 60}m" }
/** Status is always words plus a symbol, never colour alone. */
private fun statusOf(e: AlertEvent) = when { e.state == AlertState.ACKNOWLEDGED -> Triple("✔ ACKNOWLEDGED", Green, "acknowledged"); e.category == AlertCategory.EMERGENCY && e.alarmed -> Triple("⚠ AWAITING ANM ACKNOWLEDGEMENT", Red, "critical")
    e.category == AlertCategory.EMERGENCY -> Triple("⏳ RECEIVED WHILE OFF DUTY", Amber, "pending"); else -> Triple("⏳ PENDING", Amber, "pending") }

/** The ANM application: its own navigation graph, home screen and actions. The ASHA household screens are not part of this graph. */
@Composable
fun AnmRoot() {
    val ctx = LocalContext.current; val nav = rememberNavController()
    val events by AnmAlarms.events.collectAsState(); val worker by AccountStore.workerId.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    LaunchedEffect(Unit) {
        AnmAlarms.ensureChannels(ctx); AnmAlarms.publish(ctx)
        if (Build.VERSION.SDK_INT >= 33) ask.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.NEARBY_WIFI_DEVICES))
        else ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
        AnmLinkService.start(ctx); withContext(Dispatchers.IO) { AnmAlarms.scan(ctx) }
    }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    LaunchedEffect(Unit) { while (true) { delay(3000); withContext(Dispatchers.IO) { AnmAlarms.scan(ctx) } } }
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val critical = events.count { it.alarmed && it.state == AlertState.AWAITING }
    Scaffold(
        topBar = { Row(Modifier.fillMaxWidth().background(Color(0xFF0B4F6C)).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("ANM Control Centre", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold); Text("$worker · ANM", color = Color.White.copy(alpha = .85f), fontSize = 13.sp) }
            val duty by AccountStore.duty.collectAsState(); Text(duty.name.replace('_', ' '), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) } },
        bottomBar = { NavigationBar {
            listOf(R.HOME to "Home", R.ALERTS to "Alerts", R.WORKERS to "ASHAs", R.HISTORY to "History", R.SETTINGS to "More").forEach { (r, label) ->
                NavigationBarItem(selected = route == r, onClick = { nav.navigate(r) { launchSingleTop = true; popUpTo(R.HOME) } },
                    icon = { Text(if (r == R.ALERTS && critical > 0) "⚠" else label.take(1), fontWeight = FontWeight.Bold) }, label = { Text(label + if (r == R.ALERTS && critical > 0) " ($critical)" else "") }) } } }
    ) { pad -> Box(Modifier.padding(pad).fillMaxSize()) {
        NavHost(nav, startDestination = R.HOME) {
            composable(R.HOME) { Home(events, now, { nav.navigate("anm_alert/$it") }) { nav.navigate(it) } }
            composable(R.ALERTS) { Inbox(events, now) { nav.navigate("anm_alert/$it") } }
            composable(R.ALERT) { e -> Alert(events, now, e.arguments?.getString("id").orEmpty()) { nav.popBackStack() } }
            composable(R.WORKERS) { Workers(events, now) }
            composable(R.HISTORY) { History(events, now) }
            composable(R.CONF) { Confidential(events) }
            composable(R.CONTACTS) { Contacts() }
            composable(R.SETTINGS) { Settings { nav.navigate(it) } }
            composable(R.LINK) { DirectLinkScreen(isAnm = true) }
            composable(R.SHIFT_DATA) { ReceivedShiftsScreen() }
            composable(R.NOTICE) { NoticeScreen() }
            composable(R.SHIFT) { com.hc05.companion.shift.ShiftScreen(isAnm = true) }
        } } }
}

@Composable private fun Card2(title: String, value: String, color: Color, mod: Modifier, onClick: (() -> Unit)? = null) {
    Surface(mod.then(if (onClick != null) Modifier.clickable { onClick() } else Modifier), shape = RoundedCornerShape(14.dp), border = BorderStroke(2.dp, color), color = Color.White) {
        Column(Modifier.padding(12.dp)) { Text(value, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = color); Text(title, fontSize = 13.sp, color = Ink) } } }

@Composable private fun Home(events: List<AlertEvent>, now: Long, open: (String) -> Unit, go: (String) -> Unit) {
    val trusted by NetworkController.shared(LocalContext.current).snapshot.collectAsState()
    val activeE = events.count { it.category == AlertCategory.EMERGENCY && it.state == AlertState.AWAITING }
    LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Card2("Active Emergencies", "$activeE", Red, Modifier.weight(1f)) { go(R.ALERTS) }; Card2("Unacknowledged Alerts", "${events.count { it.state == AlertState.AWAITING }}", Amber, Modifier.weight(1f)) { go(R.ALERTS) } } }
        item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Card2("Acknowledged Emergencies", "${events.count { it.category == AlertCategory.EMERGENCY && it.state == AlertState.ACKNOWLEDGED }}", Green, Modifier.weight(1f)) { go(R.HISTORY) }
            Card2("Confidential Follow-ups", "${events.count { it.category == AlertCategory.CONFIDENTIAL }}", Ink, Modifier.weight(1f)) { go(R.CONF) } } }
        item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Card2("Assigned ASHA Workers", "${trusted.trusted.count { it.second.contains("ASHA") }}", Ink, Modifier.weight(1f)) { go(R.WORKERS) }
            Card2("Pending Referrals", "${events.count { it.category == AlertCategory.ROUTINE && it.state == AlertState.AWAITING }}", Amber, Modifier.weight(1f)) { go(R.ALERTS) } } }
        item { Text("Priority list", fontWeight = FontWeight.Bold, fontSize = 17.sp) }
        val sorted = events.filter { it.category != AlertCategory.CONFIDENTIAL }.sortedWith(compareBy<AlertEvent> { it.state }.thenBy { if (it.category == AlertCategory.EMERGENCY) 0 else 1 }.thenByDescending { it.receivedAt })
        if (sorted.isEmpty()) item { Text("No alerts yet. When an ASHA sends a referral over the direct link it appears here.") }
        items(sorted, key = { it.emergencyId }) { EventRow(it, now) { open(it.emergencyId) } }
        item { OutlinedButton(onClick = { go(R.LINK) }, Modifier.fillMaxWidth()) { Text("Direct Wi-Fi link to ASHA") } }
    }
}

@Composable private fun EventRow(e: AlertEvent, now: Long, onClick: () -> Unit) {
    val (label, color, _) = statusOf(e)
    val conf = e.category == AlertCategory.CONFIDENTIAL
    Surface(Modifier.fillMaxWidth().clickable { onClick() }, shape = RoundedCornerShape(12.dp), border = BorderStroke(2.dp, color), color = Color.White) { Column(Modifier.padding(12.dp)) {
        Text(if (conf) "Confidential follow-up" else (if (e.category == AlertCategory.EMERGENCY) "CRITICAL · " else "ROUTINE · ") + e.emergencyId, fontWeight = FontWeight.Bold, color = color)
        if (!conf) { Text("Patient ref ${e.memberRef} · ${e.section.ifEmpty { "—" }}"); Text("Danger sign: ${e.reason.take(120)}") }
        Text("ASHA ${e.sender} · received ${time(e.receivedAt)} · ${elapsed(e.receivedAt, if (e.acknowledgedAt != null) e.acknowledgedAt else now)} ago")
        Text("Delivery: SAVED ON THIS PHONE · $label", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) } } }

@Composable private fun Inbox(events: List<AlertEvent>, now: Long, open: (String) -> Unit) {
    var f by remember { mutableStateOf("all") }
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("all", "emergency", "routine").forEach { FilterChip(selected = f == it, onClick = { f = it }, label = { Text(it) }) } }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            items(events.filter { it.category != AlertCategory.CONFIDENTIAL && (f == "all" || it.category.name.lowercase() == f) }.sortedWith(compareBy<AlertEvent> { it.state }.thenBy { it.category }.thenByDescending { it.receivedAt }), key = { it.emergencyId }) { EventRow(it, now) { open(it.emergencyId) } } } } }

@Composable private fun Alert(events: List<AlertEvent>, now: Long, id: String, back: () -> Unit) {
    val ctx = LocalContext.current; val e = events.firstOrNull { it.emergencyId == id }
    if (e == null) { Text("Not found", Modifier.padding(16.dp)); return }
    val (label, color, _) = statusOf(e); var showProtocol by remember { mutableStateOf(false) }; var showReferral by remember { mutableStateOf(false) }
    val phone = AccountStore.contact(ctx, "asha_${e.sender}").second
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().background(color, RoundedCornerShape(10.dp)).padding(14.dp)) { Text(if (e.category == AlertCategory.EMERGENCY) "CRITICAL EMERGENCY ALERT" else "REFERRAL", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
        Text("Emergency ID: ${e.emergencyId}"); Text("Patient ID: ${e.memberRef}"); Text("Observed danger sign: ${e.reason}"); Text("Protocol section: ${e.section.ifEmpty { "—" }}")
        Text("Village: not provisioned on this phone"); Text("Sent by: ${e.sender}"); Text("Received time: ${time(e.receivedAt)} (${elapsed(e.receivedAt, e.acknowledgedAt ?: now)})")
        Text("Status: $label", fontWeight = FontWeight.Bold, color = color); e.acknowledgedAt?.let { Text("Acknowledged at ${time(it)}") }; e.escalatedAt?.let { Text("Escalation recorded at ${time(it)}; still pending until acknowledged", color = Amber) }
        if (e.state == AlertState.AWAITING) Button(onClick = { AnmAlarms.acknowledge(ctx, e.emergencyId) }, Modifier.fillMaxWidth().height(64.dp), colors = ButtonDefaults.buttonColors(containerColor = Green)) { Text("ACKNOWLEDGE EMERGENCY", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        OutlinedButton(onClick = { if (phone.isNotEmpty()) ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))) }, Modifier.fillMaxWidth().height(56.dp), enabled = phone.isNotEmpty()) { Text(if (phone.isEmpty()) "CALL ASHA (add number in ASHAs tab)" else "CALL ASHA (opens dialler)") }
        OutlinedButton(onClick = { showReferral = !showReferral }, Modifier.fillMaxWidth().height(56.dp)) { Text("VIEW REFERRAL") }
        if (showReferral) Text("Referral ${e.referralId}: ${e.reason}")
        OutlinedButton(onClick = { showProtocol = !showProtocol }, Modifier.fillMaxWidth().height(56.dp)) { Text("VIEW PROTOCOL") }
        if (showProtocol) Text("Cited protocol section: ${e.section.ifEmpty { "none supplied" }}. The protocol text itself is on the ASHA phone; this phone shows the section id sent with the referral.")
        TextButton(onClick = back) { Text("Back") } } }

@Composable private fun Workers(events: List<AlertEvent>, now: Long) {
    val ctx = LocalContext.current; val snap by NetworkController.shared(ctx).snapshot.collectAsState(); var edit by remember { mutableStateOf<String?>(null) }
    val ashas = snap.trusted.filter { it.second.contains("(ASHA)") }
    LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (ashas.isEmpty()) item { Text("No ASHA is paired yet. Pair over the direct link first.") }
        items(ashas) { (deviceId, label) -> val wid = label.substringBefore(' '); val mine = events.filter { it.sender == wid }; val phone = AccountStore.contact(ctx, "asha_$wid")
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Ink)) { Column(Modifier.padding(12.dp)) {
                Text(wid, fontWeight = FontWeight.Bold, fontSize = 17.sp); Text("Name: ${phone.first.ifEmpty { "not set" }} · Village: not provisioned"); Text("Device: $deviceId · paired and trusted")
                Text("Pending referrals: ${mine.count { it.state == AlertState.AWAITING }}"); Text("Last communication: ${mine.maxOfOrNull { it.receivedAt }?.let { time(it) } ?: "none yet"}")
                Row { TextButton(onClick = { edit = wid }) { Text("Edit contact") }; TextButton(onClick = { if (phone.second.isNotEmpty()) ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${phone.second}"))) }, enabled = phone.second.isNotEmpty()) { Text("Call (opens dialler)") } } } } } }
    edit?.let { w -> ContactDialog("asha_$w", "ASHA $w") { edit = null } }
}

@Composable private fun ContactDialog(key: String, title: String, done: () -> Unit) {
    val ctx = LocalContext.current; val cur = AccountStore.contact(ctx, key); var n by remember { mutableStateOf(cur.first) }; var p by remember { mutableStateOf(cur.second) }
    AlertDialog(onDismissRequest = done, title = { Text(title) }, text = { Column { OutlinedTextField(n, { n = it }, label = { Text("Name") }, singleLine = true); OutlinedTextField(p, { p = it.filter { c -> c.isDigit() || c == '+' } }, label = { Text("Phone number") }, singleLine = true) } },
        confirmButton = { TextButton(onClick = { AccountStore.setContact(ctx, key, n, p); done() }) { Text("Save") } }, dismissButton = { TextButton(onClick = done) { Text("Cancel") } }) }

@Composable private fun History(events: List<AlertEvent>, now: Long) {
    var status by remember { mutableStateOf("all") }; var range by remember { mutableStateOf("all") }
    val since = when (range) { "today" -> now - 86_400_000L; "7d" -> now - 7 * 86_400_000L; else -> 0L }
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("all", "awaiting", "acknowledged").forEach { FilterChip(status == it, { status = it }, { Text(it) }) } }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("all", "today", "7d").forEach { FilterChip(range == it, { range = it }, { Text(it) }) } }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(events.filter { it.category == AlertCategory.EMERGENCY && it.receivedAt >= since && (status == "all" || it.state.name.lowercase() == status) }.sortedByDescending { it.receivedAt }, key = { it.emergencyId }) { e ->
                val (label, color, _) = statusOf(e)
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), border = BorderStroke(2.dp, color)) { Column(Modifier.padding(12.dp)) {
                    Text("${e.emergencyId} · patient ${e.memberRef}", fontWeight = FontWeight.Bold); Text("ASHA ${e.sender} · received ${time(e.receivedAt)}")
                    Text(e.acknowledgedAt?.let { "Acknowledged ${time(it)} (response ${elapsed(e.receivedAt, it)})" } ?: "Not acknowledged"); Text("Response: $label · Closure: not recorded in this version", fontSize = 13.sp) } } } } } }

@Composable private fun Confidential(events: List<AlertEvent>) {
    val ctx = LocalContext.current; var open by remember { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Confidential follow-ups never sound the emergency alarm. HIV status alone is not an emergency. Details open only on this ANM account after you choose to.") }
        items(events.filter { it.category == AlertCategory.CONFIDENTIAL }, key = { it.emergencyId }) { e ->
            Surface(Modifier.fillMaxWidth().clickable { open = if (open == e.emergencyId) null else e.emergencyId }, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Ink)) { Column(Modifier.padding(12.dp)) {
                Text("Confidential follow-up from ${e.sender}", fontWeight = FontWeight.Bold); Text("Received ${time(e.receivedAt)}")
                if (open == e.emergencyId) { Text("Patient ref ${e.memberRef}"); Text(e.reason); if (e.state == AlertState.AWAITING) TextButton(onClick = { AnmAlarms.acknowledge(ctx, e.emergencyId) }) { Text("Mark as seen (sends receipt)") } else Text("✔ Seen ${time(e.acknowledgedAt ?: 0)}") } else Text("Tap to open") } } } } }

@Composable private fun Contacts() {
    var edit by remember { mutableStateOf<Pair<String, String>?>(null) }; val ctx = LocalContext.current
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf("backup" to "Backup ANM", "mo" to "Medical Officer / PHC").forEach { (k, t) -> val c = AccountStore.contact(ctx, k)
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Ink)) { Column(Modifier.padding(12.dp)) { Text(t, fontWeight = FontWeight.Bold); Text("${c.first.ifEmpty { "not set" }} · ${c.second.ifEmpty { "no number" }}")
                Row { TextButton(onClick = { edit = k to t }) { Text("Edit") }; TextButton(onClick = { if (c.second.isNotEmpty()) ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${c.second}"))) }, enabled = c.second.isNotEmpty()) { Text("Call (opens dialler)") } } } } }
        Text("Escalation only records and reminds in this version. It does not message another phone.", fontSize = 13.sp) }
    edit?.let { ContactDialog(it.first, it.second) { edit = null } } }

@Composable private fun Settings(go: (String) -> Unit) {
    val ctx = LocalContext.current; val duty by AccountStore.duty.collectAsState(); var minutes by remember { mutableIntStateOf(AccountStore.escalateAfterMinutes(ctx)) }
    var testing by remember { mutableStateOf<SirenPlayer?>(null) }; var signOut by remember { mutableStateOf(false) }; var typed by remember { mutableStateOf("") }
    val worker by AccountStore.workerId.collectAsState()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Duty availability", fontWeight = FontWeight.Bold); Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Duty.entries.forEach { d -> FilterChip(duty == d, { AccountStore.setDuty(ctx, d) }, { Text(d.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }, fontSize = 12.sp) }) } }
        Text("While not on duty, emergency referrals are still saved and shown, but the alarm does not sound. Routing to a backup phone is not implemented in this version.", fontSize = 12.sp)
        Text("Acknowledgement reminder after $minutes minutes (configurable, not a medical standard)"); Row { OutlinedButton({ minutes = (minutes - 1).coerceAtLeast(1); AccountStore.setEscalateAfterMinutes(ctx, minutes) }) { Text("−") }; Spacer(Modifier.width(8.dp)); OutlinedButton({ minutes += 1; AccountStore.setEscalateAfterMinutes(ctx, minutes) }) { Text("+") } }
        Button(onClick = { val s = testing; if (s != null) { s.stop(); testing = null } else { testing = SirenPlayer(ctx).also { it.start() } } }, Modifier.fillMaxWidth()) { Text(if (testing != null) "STOP ALARM TEST" else "ALARM TEST (plays on this phone)") }
        OutlinedButton({ go(R.CONTACTS) }, Modifier.fillMaxWidth()) { Text("Backup ANM and Medical Officer contacts") }
        OutlinedButton({ go(R.CONF) }, Modifier.fillMaxWidth()) { Text("Confidential follow-ups") }
        OutlinedButton({ go(R.LINK) }, Modifier.fillMaxWidth()) { Text("Wi-Fi Direct link and pairing") }
        Button({ go(R.NOTICE) }, Modifier.fillMaxWidth()) { Text("Send a notice to an ASHA (pop-up)") }
        Button({ go(R.SHIFT_DATA) }, Modifier.fillMaxWidth()) { Text("ASHA shift data received on this phone") }
        OutlinedButton({ go(R.SHIFT) }, Modifier.fillMaxWidth()) { Text("Import ASHA shift package (hub)") }
        Text("Signed in as $worker (ANM). The role cannot be switched here.", fontSize = 13.sp)
        OutlinedButton({ signOut = true }, Modifier.fillMaxWidth()) { Text("Sign out and reset account") } }
    if (signOut) AlertDialog(onDismissRequest = { signOut = false }, title = { Text("Sign out") }, text = { Column { Text("This removes the account and revokes every paired phone. Type SIGN OUT to confirm."); OutlinedTextField(typed, { typed = it }, singleLine = true) } },
        confirmButton = { TextButton(enabled = typed == "SIGN OUT", onClick = { AnmLinkService.stop(ctx); NetworkController.shared(ctx).resetIdentity(); signOut = false }) { Text("Sign out") } }, dismissButton = { TextButton(onClick = { signOut = false }) { Text("Cancel") } }) }
