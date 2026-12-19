package com.hc05.companion.anm

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.database.HcDatabase
import com.hc05.companion.core.database.entity.ReceivedShiftEntity
import com.hc05.companion.core.database.entity.ReceivedShiftRecordEntity
import com.hc05.companion.core.p2p.Json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TYPES = listOf("HOUSEHOLD" to "Households", "HOUSEHOLD_MEMBER" to "Members", "VISIT" to "Visits", "APPOINTMENT" to "Appointments", "REFERRAL" to "Referrals")

/**
 * The ANM's copy of what an ASHA sent over the direct link. It is stored on this phone (Room), so it stays readable offline.
 * Read-only: nothing here is sent anywhere or altered.
 */
@Composable
fun ReceivedShiftsScreen() {
    val ctx = LocalContext.current; val dao = remember { HcDatabase.getInstance(ctx).shiftDao() }
    var shifts by remember { mutableStateOf<List<ReceivedShiftEntity>>(emptyList()) }
    var open by remember { mutableStateOf<String?>(null) }
    // New data arrives in the background while this screen is open, so it is re-read every few seconds.
    LaunchedEffect(Unit) { while (true) { shifts = withContext(Dispatchers.IO) { dao.receivedShifts() }; delay(3000) } }
    val current = shifts.firstOrNull { it.shiftKey == open }
    if (current == null) ShiftList(shifts) { open = it } else ShiftDetail(current, dao) { open = null }
}

private fun at(ms: Long) = SimpleDateFormat("d MMM yyyy HH:mm", Locale.US).format(Date(ms))

@Composable
private fun ShiftList(shifts: List<ReceivedShiftEntity>, onOpen: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("ASHA shift data", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Records an ASHA sent straight to this phone over the direct link. They are stored here and work without any network.", style = MaterialTheme.typography.bodySmall) }
        if (shifts.isEmpty()) item { Text("Nothing received yet. On the ASHA phone open the direct link screen and tap \"Send all shift data to the ANM phone\".") }
        items(shifts) { s ->
            Card(Modifier.fillMaxWidth().clickable { onOpen(s.shiftKey) }) { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${s.senderWorkerId} · shift ${s.shiftDate}", fontWeight = FontWeight.Bold)
                Text("Received ${at(s.receivedAt)} · ${s.total} records")
                Text("${s.households} households · ${s.members} members · ${s.visits} visits · ${s.appointments} appointments · ${s.referrals} referrals", style = MaterialTheme.typography.bodySmall)
            } }
        }
    }
}

@Composable
private fun ShiftDetail(s: ReceivedShiftEntity, dao: com.hc05.companion.core.database.dao.ShiftDao, onBack: () -> Unit) {
    var type by remember { mutableStateOf("HOUSEHOLD") }
    var rows by remember { mutableStateOf<List<ReceivedShiftRecordEntity>>(emptyList()) }
    var expanded by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(s.shiftKey, type) { rows = withContext(Dispatchers.IO) { dao.receivedRecords(s.shiftKey, type) } }
    fun count(t: String) = when (t) { "HOUSEHOLD" -> s.households; "HOUSEHOLD_MEMBER" -> s.members; "VISIT" -> s.visits; "APPOINTMENT" -> s.appointments; else -> s.referrals }
    LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { TextButton(onBack) { Text("‹ All shifts") }
            Text("${s.senderWorkerId} · ${s.shiftDate}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Received ${at(s.receivedAt)} · ${s.total} records · ${s.shiftId}", style = MaterialTheme.typography.bodySmall) }
        item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TYPES.take(3).forEach { (t, label) -> FilterChip(type == t, { type = t; expanded = null }, { Text("$label ${count(t)}", maxLines = 1) }) } } }
        item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TYPES.drop(3).forEach { (t, label) -> FilterChip(type == t, { type = t; expanded = null }, { Text("$label ${count(t)}", maxLines = 1) }) } } }
        if (rows.isEmpty()) item { Text("No records of this kind.") }
        items(rows, key = { it.entityType + "/" + it.entityId }) { r ->
            Card(Modifier.fillMaxWidth().clickable { expanded = if (expanded == r.entityId) null else r.entityId }) { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(r.title, fontWeight = FontWeight.SemiBold)
                if (expanded == r.entityId) detailLines(r.detail).forEach { (k, v) -> Text("$k: $v", style = MaterialTheme.typography.bodySmall) }
                else Text("Tap for details", style = MaterialTheme.typography.bodySmall)
            } }
        }
    }
}

/** The record's stored fields as readable lines; empty and technical fields are left out. */
private fun detailLines(json: String): List<Pair<String, String>> = runCatching {
    @Suppress("UNCHECKED_CAST") (Json.parse(json) as Map<String, Any?>).mapNotNull { (k, v) ->
        val text = when (v) { null -> ""; is Boolean -> if (v) "yes" else "no"; else -> v.toString() }
        if (text.isBlank() || k.endsWith("_local_id")) null else k.replace('_', ' ').replaceFirstChar { it.uppercase() } to text
    }
}.getOrDefault(emptyList())
