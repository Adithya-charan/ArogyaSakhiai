package com.hc05.companion.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.designsystem.BadgeTone
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.designsystem.HcHairlineDivider
import com.hc05.companion.core.designsystem.HcIconTile
import com.hc05.companion.core.designsystem.HcIcons
import com.hc05.companion.core.designsystem.HcModalBottomSheet
import com.hc05.companion.core.designsystem.HcMotion
import com.hc05.companion.core.designsystem.HcPanel
import com.hc05.companion.core.designsystem.HcRadius
import com.hc05.companion.core.designsystem.HcSheetActionRow
import com.hc05.companion.core.designsystem.HcStatusBadge
import com.hc05.companion.core.designsystem.LocalHcReducedMotion
import com.hc05.companion.core.designsystem.hcPressScale
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString
import com.hc05.companion.core.model.PendingSms
import com.hc05.companion.core.model.SmsDispatchStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmergencyReferralSheet(
    pendingSmsList: List<PendingSms>,
    onDismiss: () -> Unit,
    onSaveReferral: (
        patientName: String,
        reason: String,
        facility: String,
        transport: String,
        recipientNumber: String
    ) -> Unit,
    onUpdateSmsStatus: (smsId: String, status: SmsDispatchStatus) -> Unit,
    onDeleteSms: (smsId: String) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalHcReducedMotion.current
    var patientName by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var recipientNumber by remember { mutableStateOf("") }
    var showValidationError by remember { mutableStateOf(false) }
    val facility = hcString(LocR.string.referral_facility_default)
    val noDialer = hcString(LocR.string.sk_em_no_dialer)
    val noSmsApp = hcString(LocR.string.sk_em_no_sms_app)

    val call108Interaction = remember { MutableInteractionSource() }
    val call102Interaction = remember { MutableInteractionSource() }

    HcModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HcIconTile(
                    icon = HcIcons.EmergencyAlert,
                    tint = HcColors.Urgent,
                    containerColor = HcColors.UrgentContainer,
                    borderColor = HcColors.UrgentBorder,
                    size = 40.dp
                )
                Text(
                    text = hcString(LocR.string.referral_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = HcColors.TextPrimary
                )
            }

            // Immediate call triggers — never delayed by decorative motion
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    context.openOrSay(Intent(Intent.ACTION_DIAL, Uri.parse("tel:108")), noDialer)
                },
                interactionSource = call108Interaction,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .hcPressScale(call108Interaction, 0.975f),
                colors = ButtonDefaults.buttonColors(containerColor = HcColors.Urgent),
                shape = RoundedCornerShape(HcRadius.pill)
            ) {
                Icon(Icons.Outlined.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(hcString(LocR.string.referral_call_108), color = Color.White)
            }

            OutlinedButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    context.openOrSay(Intent(Intent.ACTION_DIAL, Uri.parse("tel:102")), noDialer)
                },
                interactionSource = call102Interaction,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .hcPressScale(call102Interaction, 0.975f),
                border = BorderStroke(1.dp, HcColors.UrgentBorder),
                shape = RoundedCornerShape(HcRadius.pill)
            ) {
                Icon(
                    Icons.Outlined.Call,
                    contentDescription = null,
                    tint = HcColors.Urgent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(hcString(LocR.string.referral_call_102), color = HcColors.Urgent)
            }

            HcPanel(
                containerColor = HcColors.Background,
                borderColor = HcColors.Border,
                contentPadding = PaddingValues(14.dp)
            ) {
                Text(
                    text = hcString(LocR.string.referral_checklist_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = HcColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = hcString(LocR.string.referral_checklist_items),
                    style = MaterialTheme.typography.bodySmall,
                    color = HcColors.TextSecondary
                )
            }

            HcHairlineDivider()

            Text(
                text = hcString(LocR.string.referral_log_title),
                style = MaterialTheme.typography.titleSmall,
                color = HcColors.TextPrimary
            )

            OutlinedTextField(
                value = patientName,
                onValueChange = {
                    patientName = it
                    if (showValidationError) showValidationError = false
                },
                label = { Text(hcString(LocR.string.referral_patient_hint)) },
                singleLine = true,
                isError = showValidationError && patientName.isBlank(),
                colors = hcTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = reason,
                onValueChange = {
                    reason = it
                    if (showValidationError) showValidationError = false
                },
                label = { Text(hcString(LocR.string.referral_reason_hint)) },
                singleLine = true,
                isError = showValidationError && reason.isBlank(),
                colors = hcTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = recipientNumber,
                onValueChange = { recipientNumber = it },
                label = { Text(hcString(LocR.string.sms_recipient_hint)) },
                singleLine = true,
                colors = hcTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            AnimatedVisibility(
                visible = showValidationError,
                enter = fadeIn(HcMotion.selectionSpec(reducedMotion)),
                exit = fadeOut(HcMotion.tapSpec(reducedMotion))
            ) {
                Text(
                    text = hcString(LocR.string.validation_required_field),
                    style = MaterialTheme.typography.bodySmall,
                    color = HcColors.Urgent
                )
            }

            HcSheetActionRow(
                cancelLabel = hcString(LocR.string.action_cancel),
                primaryLabel = hcString(LocR.string.referral_save_btn),
                onCancel = onDismiss,
                onConfirm = {
                    if (patientName.isBlank() || reason.isBlank()) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showValidationError = true
                    } else {
                        onSaveReferral(patientName, reason, facility, "108 Ambulance", recipientNumber)
                        patientName = ""
                        reason = ""
                    }
                }
            )

            HcHairlineDivider()

            Text(
                text = hcString(LocR.string.sms_queue_title),
                style = MaterialTheme.typography.titleSmall,
                color = HcColors.TextPrimary
            )

            if (pendingSmsList.isEmpty()) {
                Text(
                    text = hcString(LocR.string.sms_queue_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = HcColors.TextSecondary
                )
            } else {
                pendingSmsList.forEach { sms ->
                    PendingSmsCard(
                        sms = sms,
                        onOpenSmsApp = {
                            val smsIntent = Intent(
                                Intent.ACTION_SENDTO,
                                Uri.parse("smsto:${Uri.encode(sms.recipientNumber)}")
                            ).apply {
                                putExtra("sms_body", sms.messageBody)
                            }
                            if (context.openOrSay(smsIntent, noSmsApp)) onUpdateSmsStatus(sms.id, SmsDispatchStatus.DISPATCHED_TO_APP)
                        },
                        onMarkSent = { onUpdateSmsStatus(sms.id, SmsDispatchStatus.CONFIRMED_SENT) },
                        onDelete = { onDeleteSms(sms.id) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmsQueueSheet(
    pendingSmsList: List<PendingSms>,
    onDismiss: () -> Unit,
    onUpdateSmsStatus: (smsId: String, status: SmsDispatchStatus) -> Unit,
    onDeleteSms: (smsId: String) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val closeInteraction = remember { MutableInteractionSource() }
    val noSmsApp = hcString(LocR.string.sk_em_no_sms_app)

    HcModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HcIconTile(
                    icon = Icons.Outlined.Sms,
                    tint = HcColors.Primary,
                    containerColor = HcColors.PrimaryContainer,
                    borderColor = HcColors.PrimaryBorder,
                    size = 40.dp
                )
                Text(
                    text = hcString(LocR.string.sms_queue_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = HcColors.TextPrimary
                )
            }

            if (pendingSmsList.isEmpty()) {
                Text(
                    text = hcString(LocR.string.sms_queue_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = HcColors.TextSecondary
                )
            } else {
                pendingSmsList.forEach { sms ->
                    PendingSmsCard(
                        sms = sms,
                        onOpenSmsApp = {
                            val smsIntent = Intent(
                                Intent.ACTION_SENDTO,
                                Uri.parse("smsto:${Uri.encode(sms.recipientNumber)}")
                            ).apply {
                                putExtra("sms_body", sms.messageBody)
                            }
                            if (context.openOrSay(smsIntent, noSmsApp)) onUpdateSmsStatus(sms.id, SmsDispatchStatus.DISPATCHED_TO_APP)
                        },
                        onMarkSent = { onUpdateSmsStatus(sms.id, SmsDispatchStatus.CONFIRMED_SENT) },
                        onDelete = { onDeleteSms(sms.id) }
                    )
                }
            }

            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDismiss()
                },
                interactionSource = closeInteraction,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .hcPressScale(closeInteraction, 0.975f),
                colors = ButtonDefaults.buttonColors(containerColor = HcColors.Primary),
                shape = RoundedCornerShape(HcRadius.md)
            ) {
                Text(hcString(LocR.string.action_close), color = HcColors.OnPrimary)
            }
        }
    }
}

@Composable
private fun PendingSmsCard(
    sms: PendingSms,
    onOpenSmsApp: () -> Unit,
    onMarkSent: () -> Unit,
    onDelete: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val statusLabel = when (sms.status) {
        SmsDispatchStatus.QUEUED -> hcString(LocR.string.sms_status_queued)
        SmsDispatchStatus.DISPATCHED_TO_APP -> hcString(LocR.string.sms_status_opened)
        SmsDispatchStatus.CONFIRMED_SENT -> hcString(LocR.string.sms_status_sent)
    }
    val statusTone = when (sms.status) {
        SmsDispatchStatus.QUEUED -> BadgeTone.WARNING
        SmsDispatchStatus.DISPATCHED_TO_APP -> BadgeTone.NEUTRAL
        SmsDispatchStatus.CONFIRMED_SENT -> BadgeTone.EMERALD
    }

    HcPanel(
        containerColor = HcColors.Background,
        borderColor = HcColors.Border,
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = listOf(sms.recipientNumber, sms.recipientLabel).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.labelLarge,
                color = HcColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            HcStatusBadge(label = statusLabel, tone = statusTone)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = sms.messageBody,
            style = MaterialTheme.typography.bodySmall,
            color = HcColors.TextSecondary
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenSmsApp()
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp),
                border = BorderStroke(1.dp, HcColors.Primary),
                shape = RoundedCornerShape(HcRadius.sm),
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                Icon(Icons.Outlined.Sms, contentDescription = null, tint = HcColors.Primary, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(hcString(LocR.string.sms_send_btn), style = MaterialTheme.typography.labelMedium, color = HcColors.Primary)
            }
            if (sms.status != SmsDispatchStatus.CONFIRMED_SENT) {
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onMarkSent()
                    },
                    modifier = Modifier.heightIn(min = 44.dp),
                    border = BorderStroke(1.dp, HcColors.BorderStrong),
                    shape = RoundedCornerShape(HcRadius.sm),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(Icons.Outlined.Check, contentDescription = null, tint = HcColors.Primary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(hcString(LocR.string.sms_mark_sent_btn), style = MaterialTheme.typography.labelMedium, color = HcColors.TextPrimary)
                }
            }
            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onDelete()
                },
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = hcString(LocR.string.action_delete),
                    tint = HcColors.TextTertiary
                )
            }
        }
    }
}

/** Opens a dialler or SMS app. If the phone has none, says so and returns false instead of crashing. */
private fun android.content.Context.openOrSay(intent: Intent, failure: String): Boolean {
    val opened = runCatching { startActivity(intent) }.isSuccess
    if (!opened) android.widget.Toast.makeText(this, failure, android.widget.Toast.LENGTH_LONG).show()
    return opened
}
