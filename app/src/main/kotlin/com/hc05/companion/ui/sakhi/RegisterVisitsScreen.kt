package com.hc05.companion.ui.sakhi

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.h5.MemberVisit
import com.hc05.companion.core.h5.RegisterRow
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString
import com.hc05.companion.core.h5.VisitExplainer
import com.hc05.companion.core.h5.VisitItem
import com.hc05.companion.core.h5.VisitPlanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

private const val REGISTER_FILE = "h5_register.csv"
private val H5_REFERENCE_DATE: LocalDate = LocalDate.of(2026, 10, 26)

private class RegisterVisitsState {
    var rows by mutableStateOf<List<RegisterRow>>(emptyList())
    var asOf by mutableStateOf(LocalDate.now())
    var items by mutableStateOf<List<VisitItem>>(emptyList())
    var message by mutableStateOf<RvMessage>(RvMessage.Empty)
}

/** What the card under the import button says. Kept as a kind, not text, so it follows the app language at once. */
private sealed interface RvMessage {
    data object Empty : RvMessage
    data object Planning : RvMessage
    data object NotRegister : RvMessage
    data class Summary(val members: Int, val items: Int, val date: LocalDate) : RvMessage
}

private suspend fun loadSaved(context: Context): List<RegisterRow> = withContext(Dispatchers.IO) {
    val f = File(context.filesDir, REGISTER_FILE)
    if (f.exists()) VisitPlanner.readCsv(f.readText()) else emptyList()
}

/** Daily visit list planned from an imported household register, following the VIS rules (see core:h5-engine). */
@Composable
fun RegisterVisitsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember { RegisterVisitsState() }
    val names = remember(state.rows) { state.rows.associate { it["member_id"].orEmpty() to "${it["name"].orEmpty()} - ${it["village"].orEmpty()}" } }
    val people = remember(state.rows, state.items) { VisitExplainer.byMember(state.rows, state.items, state.asOf) }

    suspend fun replan() {
        state.message = RvMessage.Planning
        state.items = withContext(Dispatchers.Default) { VisitPlanner(state.asOf).plan(state.rows) }
        state.message = RvMessage.Summary(state.rows.size, state.items.size, state.asOf)
    }

    LaunchedEffect(Unit) {
        state.rows = loadSaved(context)
        if (state.rows.isNotEmpty()) replan()
    }
    LaunchedEffect(state.asOf) { if (state.rows.isNotEmpty()) replan() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) }.orEmpty()
            }
            val rows = withContext(Dispatchers.Default) { VisitPlanner.readCsv(text) }
            if (rows.isEmpty() || "member_id" !in rows.first() || "dob" !in rows.first()) {
                state.message = RvMessage.NotRegister
            } else {
                withContext(Dispatchers.IO) { File(context.filesDir, REGISTER_FILE).writeText(text) }
                state.rows = rows
                replan()
            }
        }
    }

    Column(Modifier.fillMaxSize().background(HcColors.Background).statusBarsPadding().navigationBarsPadding()) {
        SakhiTopBar(onBack = onBack, title = hcString(LocR.string.rv_title))
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                SakhiCard(Modifier.fillMaxWidth(), onClick = { picker.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel")) }) {
                    Text(hcString(LocR.string.rv_import), style = MaterialTheme.typography.titleMedium, color = HcColors.Primary)
                    Text(
                        when (val m = state.message) {
                            RvMessage.Empty -> hcString(LocR.string.rv_hint_empty)
                            RvMessage.Planning -> hcString(LocR.string.rv_planning)
                            RvMessage.NotRegister -> hcString(LocR.string.rv_not_register)
                            is RvMessage.Summary -> hcString(LocR.string.rv_summary, m.members.toString(), m.items.toString(), m.date.toString())
                        },
                        style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DateChip(hcString(LocR.string.rv_today), state.asOf == LocalDate.now()) { state.asOf = LocalDate.now() }
                    DateChip(hcString(LocR.string.rv_h5_date), state.asOf == H5_REFERENCE_DATE) { state.asOf = H5_REFERENCE_DATE }
                }
                Text(hcString(LocR.string.rv_list_date, state.asOf.toString()), style = MaterialTheme.typography.bodySmall, color = HcColors.TextSecondary, modifier = Modifier.padding(top = 4.dp))
            }
            if (state.items.isNotEmpty()) {
                val c = state.items.groupingBy { it.status }.eachCount()
                item {
                    Text(hcString(LocR.string.rv_people, people.size.toString()), style = MaterialTheme.typography.titleMedium)
                    Text(hcString(LocR.string.rv_counts, (c["overdue"] ?: 0).toString(), (c["due_today"] ?: 0).toString(), (c["due_this_week"] ?: 0).toString()),
                        style = MaterialTheme.typography.titleSmall)
                }
                for (priority in people.map { it.priority }.distinct()) {
                    val group = people.filter { it.priority == priority }
                    item(key = "priority-$priority") {
                        Text("${priorityHeading(priority)} (${group.size})", style = MaterialTheme.typography.titleMedium,
                            color = priorityColor(priority), modifier = Modifier.padding(top = 8.dp))
                    }
                    items(group, key = { it.memberId }) { person -> PersonCard(person, names[person.memberId].orEmpty().ifBlank { person.memberId }) }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun priorityHeading(priority: Int): String = when (priority) {
    1 -> hcString(LocR.string.rv_p1)
    2 -> hcString(LocR.string.rv_p2)
    else -> hcString(LocR.string.rv_p3)
}

@Composable
private fun priorityColor(priority: Int) = when (priority) {
    1 -> HcColors.Urgent
    2 -> HcColors.Warning
    else -> HcColors.TextSecondary
}

/** One person and everything the list has for them, so a single visit can cover it all. */
@Composable
private fun PersonCard(person: MemberVisit, name: String) {
    SakhiCard(Modifier.fillMaxWidth(), padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("P${person.priority}", style = MaterialTheme.typography.titleMedium, color = priorityColor(person.priority))
            Spacer(Modifier.width(12.dp))
            Text(name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        }
        person.highRiskReasons.forEach {
            Text(hcString(LocR.string.rv_high_risk, it), style = MaterialTheme.typography.bodySmall, color = HcColors.Urgent, modifier = Modifier.padding(top = 6.dp))
        }
        person.items.forEach { e ->
            Text(e.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp))
            Text(e.whenText, style = MaterialTheme.typography.bodySmall, color = if (e.item.status == "overdue") HcColors.Urgent else HcColors.TextSecondary)
            Text(hcString(LocR.string.rv_item_line, e.item.dueItem, e.item.priority.toString(), e.rule), style = MaterialTheme.typography.labelSmall, color = HcColors.TextSecondary)
        }
    }
}

@Composable
private fun DateChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) HcColors.OnPrimary else HcColors.TextPrimary,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) HcColors.Primary else HcColors.SurfaceMuted)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    )
}
