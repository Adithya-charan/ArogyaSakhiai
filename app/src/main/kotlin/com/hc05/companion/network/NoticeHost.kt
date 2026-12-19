package com.hc05.companion.network

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Shows the oldest unread notice from the ANM as a pop-up over whatever screen the ASHA is on. It stays until she taps OK. */
@Composable
fun NoticeHost() {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { NoticeStore.load(ctx) }
    val all by NoticeStore.all.collectAsState()
    val n = all.firstOrNull { !it.read } ?: return
    val unread = all.count { !it.read }
    AlertDialog(
        onDismissRequest = {},
        title = { Text(if (n.important) "Important: ${n.title}" else n.title, fontWeight = FontWeight.Bold) },
        text = { Text("From ${n.from} · ${SimpleDateFormat("d MMM HH:mm", Locale.US).format(Date(n.at))}\n\n${n.body}" + if (unread > 1) "\n\n${unread - 1} more notice(s) waiting." else "") },
        confirmButton = { TextButton(onClick = { NoticeStore.markRead(ctx, n.id) }) { Text("OK, understood") } },
    )
}
