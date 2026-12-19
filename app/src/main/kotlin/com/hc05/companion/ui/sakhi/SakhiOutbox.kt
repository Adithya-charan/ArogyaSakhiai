package com.hc05.companion.ui.sakhi

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.designsystem.SakhiIcons
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString
import com.hc05.companion.core.model.PendingSms
import com.hc05.companion.core.model.SmsDispatchStatus

/** Opens the phone's SMS app with the message filled in. The app never sends by itself. */
private fun Context.openSmsApp(sms: PendingSms): Boolean = startActivitySafely(
    Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(sms.recipientNumber)}"))
        .putExtra("sms_body", sms.messageBody)
)

/** Screen 11: messages waiting to be sent. */
@Composable
fun SakhiOutboxScreen(
    messages: List<PendingSms>,
    onBack: () -> Unit,
    onStatus: (String, SmsDispatchStatus) -> Unit,
    onDelete: (String) -> Unit
) {
    val context = LocalContext.current
    val noSmsApp = hcString(LocR.string.sk_em_no_sms_app)
    val next = messages.filter { it.status == SmsDispatchStatus.QUEUED }.minByOrNull { it.createdAtEpochMillis }
    val allSent = messages.isNotEmpty() && messages.all { it.status == SmsDispatchStatus.CONFIRMED_SENT }
    val unsent = messages.any { it.status != SmsDispatchStatus.CONFIRMED_SENT }
    val pulse = rememberLoop(1600)

    fun send(sms: PendingSms) {
        if (context.openSmsApp(sms)) onStatus(sms.id, SmsDispatchStatus.DISPATCHED_TO_APP)
        else android.widget.Toast.makeText(context, noSmsApp, android.widget.Toast.LENGTH_LONG).show()
    }

    Column(
        Modifier.fillMaxSize().background(HcColors.OutboxWash).statusBarsPadding().navigationBarsPadding()
    ) {
        SakhiTopBar(onBack = onBack, title = hcString(LocR.string.sk_outbox))
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = ScreenPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(112.dp)) {
                        Icon(
                            SakhiIcons.Envelope,
                            contentDescription = null,
                            tint = HcColors.Message,
                            modifier = Modifier.size(100.dp).align(Alignment.Center)
                        )
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(HcColors.Surface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (allSent) SakhiIcons.Check else SakhiIcons.Clock,
                                contentDescription = null,
                                tint = if (allSent) HcColors.Success else HcColors.Warning,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        hcString(
                            when {
                                allSent -> LocR.string.sk_outbox_sent
                                unsent -> LocR.string.sk_outbox_waiting
                                else -> LocR.string.sk_outbox_empty
                            }
                        ),
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center
                    )
                    if (unsent) {
                        Spacer(Modifier.height(10.dp))
                        // Four bars that step up while a message waits. They do not measure signal.
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            val lit = (pulse.value * 4).toInt()
                            repeat(4) { bar ->
                                Box(
                                    Modifier
                                        .width(9.dp)
                                        .height((10 + bar * 8).dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(if (bar <= lit) HcColors.Message else HcColors.Border)
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            hcString(LocR.string.sk_outbox_note),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
            items(messages, key = { it.id }) { sms ->
                SakhiCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        when (sms.status) {
                            SmsDispatchStatus.QUEUED -> SakhiChip(
                                hcString(LocR.string.sk_waiting),
                                SakhiIcons.Clock,
                                HcColors.Warning,
                                HcColors.WarningContainer
                            )
                            SmsDispatchStatus.DISPATCHED_TO_APP -> SakhiChip(
                                hcString(LocR.string.sk_opened),
                                SakhiIcons.Envelope,
                                HcColors.Message,
                                HcColors.MessageContainer
                            )
                            SmsDispatchStatus.CONFIRMED_SENT -> SakhiChip(
                                hcString(LocR.string.sk_sent),
                                SakhiIcons.Check,
                                HcColors.Success,
                                HcColors.SuccessContainer
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        sms.recipientNumber.ifBlank { hcString(LocR.string.sk_choose_number) },
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(sms.messageBody, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SakhiButton(
                            text = hcString(LocR.string.sk_open_sms),
                            onClick = { send(sms) },
                            style = SakhiButtonStyle.Secondary,
                            modifier = Modifier.weight(1f)
                        )
                        if (sms.status != SmsDispatchStatus.CONFIRMED_SENT) {
                            SakhiIconButton(
                                SakhiIcons.Check,
                                hcString(LocR.string.sk_mark_sent),
                                onClick = { onStatus(sms.id, SmsDispatchStatus.CONFIRMED_SENT) },
                                tint = HcColors.Success
                            )
                        }
                        SakhiIconButton(
                            SakhiIcons.Trash,
                            hcString(LocR.string.sk_delete_msg),
                            onClick = { onDelete(sms.id) },
                            tint = HcColors.TextSecondary
                        )
                    }
                }
            }
        }
        if (next != null) {
            SakhiButton(
                text = hcString(LocR.string.sk_send_next),
                onClick = { send(next) },
                style = SakhiButtonStyle.Message,
                icon = SakhiIcons.Envelope,
                modifier = Modifier.fillMaxWidth().padding(ScreenPadding)
            )
        }
    }
}
