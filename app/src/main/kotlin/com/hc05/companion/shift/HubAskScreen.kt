package com.hc05.companion.shift

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.h5.H5Engine
import com.hc05.companion.core.p2p.HubClient
import com.hc05.companion.network.NetworkController
import java.util.concurrent.Executors

private val io = Executors.newSingleThreadExecutor()

/**
 * Ask Sakhi with the ANM hub's local AI. The on-device engine always answers first for danger signs and out-of-scope questions
 * (the hub's model is never asked about those). For ordinary protocol questions the hub is tried when it is reachable; its reply
 * is shown with the source it names. When the hub cannot be reached the answer is the on-device protocol answer, labelled as such.
 */
@Composable
fun HubAskScreen() {
    val ctx = LocalContext.current; val net = remember { NetworkController.shared(ctx) }; val store = remember { HubPairingStore(ctx) }
    val engine = remember { H5Engine() }
    LaunchedEffect(Unit) { net.start() }
    val identity by net.identity.collectAsState()
    var q by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    var label by remember { mutableStateOf("") }; var answer by remember { mutableStateOf("") }; var cites by remember { mutableStateOf("") }; var urgent by remember { mutableStateOf(false) }

    fun ask() {
        val question = q.trim(); if (question.length < 2) return
        busy = true; answer = ""; label = ""; urgent = false
        io.execute {
            val local = engine.answer(question)
            if (local.escalate || local.refused || local.stage != "retrieval") {
                urgent = local.escalate; label = "On this phone (safety rules and protocol book, no AI model)"; answer = local.answerText; cites = local.citedSectionIds.joinToString(", "); busy = false; return@execute
            }
            val p = store.load(); val me = identity
            val hub = if (p != null && me != null) runCatching { val c = HubClient(p.url, p.certSha256, 20000); c.ask(c.login(me), question) }.getOrNull() else null
            if (hub != null && hub["answer"] is String) {
                label = (hub["source_label"] as? String) ?: "Hub answer"; answer = hub["answer"] as String
                cites = ((hub["cited_section_ids"] as? List<*>)?.joinToString(", ") ?: "")
            } else {
                label = if (p == null) "On this phone (not paired with a hub)" else "On this phone (the hub could not be reached)"
                answer = local.answerText; cites = local.citedSectionIds.joinToString(", ")
            }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Ask the hub", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Danger signs and out-of-scope questions are always answered by this phone's safety rules. Other questions go to the ANM hub's local AI when it is reachable, and fall back to this phone's protocol book when it is not.", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(q, { q = it }, label = { Text("Your question") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { ask() }, enabled = !busy && q.trim().length >= 2) { Text("Ask") }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (answer.isNotBlank()) Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Source: $label", fontWeight = FontWeight.Bold, color = if (urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            Text(answer); if (cites.isNotBlank()) Text("Protocol sections: $cites", style = MaterialTheme.typography.bodySmall)
        } }
    }
}
