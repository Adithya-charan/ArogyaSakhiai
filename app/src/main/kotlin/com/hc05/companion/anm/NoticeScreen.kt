package com.hc05.companion.anm

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.p2p.NoticePayload
import com.hc05.companion.network.NetworkController

/** ANM: write a short notice or suggestion and send it to a paired ASHA phone, where it appears as a pop-up. */
@Composable
fun NoticeScreen() {
    val ctx = LocalContext.current; val net = remember { NetworkController.shared(ctx) }
    LaunchedEffect(Unit) { net.start() }
    val snap by net.snapshot.collectAsState(); val busy by net.busy.collectAsState(); val result by net.result.collectAsState(); val status by net.noticeSend.collectAsState()
    val ashas = snap.trusted.filter { it.second.contains("(ASHA)") }
    var pick by remember { mutableStateOf<String?>(null) }; var title by remember { mutableStateOf("") }; var body by remember { mutableStateOf("") }; var important by remember { mutableStateOf(false) }
    val chosen = pick?.takeIf { p -> ashas.any { it.first == p } } ?: ashas.firstOrNull()?.first
    val ok = chosen != null && title.trim().isNotEmpty() && body.trim().isNotEmpty() && busy.isEmpty()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Send a notice to an ASHA", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("A suggestion, reminder or notice. It appears as a pop-up on the ASHA's phone the next time her phone connects to this one. Do not write a patient's name or phone number.", style = MaterialTheme.typography.bodySmall)
        if (ashas.isEmpty()) Text("No ASHA phone is paired yet. Pair over the Wi-Fi Direct link first (More, Wi-Fi Direct link and pairing).", color = MaterialTheme.colorScheme.error)
        ashas.forEach { a -> Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { RadioButton(selected = chosen == a.first, onClick = { pick = a.first }); Text("To ${a.second}") } }
        OutlinedTextField(title, { title = it.take(NoticePayload.MAX_TITLE) }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(body, { body = it.take(NoticePayload.MAX_BODY) }, label = { Text("Message") }, minLines = 4, modifier = Modifier.fillMaxWidth())
        Text("${body.length}/${NoticePayload.MAX_BODY}", style = MaterialTheme.typography.bodySmall)
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Switch(important, { important = it }); Spacer(Modifier.width(8.dp)); Text("Mark as important") }
        Button(enabled = ok, onClick = { net.sendNoticeFor(chosen!!, title, body, important); title = ""; body = ""; important = false }, modifier = Modifier.fillMaxWidth()) { Text("Send notice") }
        if (busy.isNotEmpty()) Text("Working: $busy…")
        if (status.isNotEmpty()) Text(status, fontWeight = FontWeight.SemiBold)
        if (result.isNotEmpty()) Text(result, style = MaterialTheme.typography.bodySmall)
    }
}
