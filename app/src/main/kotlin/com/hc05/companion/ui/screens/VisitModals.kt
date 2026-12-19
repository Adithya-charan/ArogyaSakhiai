package com.hc05.companion.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.designsystem.HcFilterChip
import com.hc05.companion.core.designsystem.HcHairlineDivider
import com.hc05.companion.core.designsystem.HcModalBottomSheet
import com.hc05.companion.core.designsystem.HcRadius
import com.hc05.companion.core.designsystem.HcSheetActionRow
import com.hc05.companion.core.designsystem.hcPressScale
import com.hc05.companion.core.designsystem.hcRipple
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString
import com.hc05.companion.core.model.Household
import com.hc05.companion.core.model.VisitPriority
import com.hc05.companion.core.model.VisitStatus
import com.hc05.companion.core.model.VisitTask
import com.hc05.companion.core.model.VisitType
import com.hc05.companion.ui.common.visitStatusLabel
import com.hc05.companion.ui.common.visitTypeLabel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordVisitSheet(
    visit: VisitTask,
    onDismiss: () -> Unit,
    onSave: (status: VisitStatus, bp: String, tempC: String, notes: String) -> Unit,
    onReschedule: ((daysAhead: Int, reason: String) -> Unit)? = null
) {
    val reasons = listOf(
        hcString(LocR.string.vn_missed_away),
        hcString(LocR.string.vn_missed_refused),
        hcString(LocR.string.vn_missed_unreachable),
        hcString(LocR.string.vn_missed_other)
    )
    var reason by remember(visit.id) { mutableStateOf(0) }
    var daysAhead by remember(visit.id) { mutableStateOf(1) }
    var selectedStatus by remember(visit.id) {
        mutableStateOf(
            if (visit.status == VisitStatus.PENDING) VisitStatus.COMPLETED else visit.status
        )
    }
    var bp by remember(visit.id) { mutableStateOf(visit.recordedBp) }
    var tempC by remember(visit.id) { mutableStateOf(visit.recordedTempC) }
    var notes by remember(visit.id) { mutableStateOf(visit.clinicalNotes) }

    HcModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Text(
                text = hcString(LocR.string.record_visit_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                color = HcColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${visit.memberName} · ${visit.householdId} (${visit.householdHeadName})",
                style = MaterialTheme.typography.bodyMedium,
                color = HcColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${visitTypeLabel(visit.visitType)} · ${visit.scheduledDateLabel} · ${visit.scheduledTimeLabel}",
                style = MaterialTheme.typography.labelMedium,
                color = HcColors.Primary
            )
            if (visit.reasonSummary.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = visit.reasonSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = HcColors.TextPrimary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(HcColors.SurfaceSubtle, RoundedCornerShape(HcRadius.sm))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            HcHairlineDivider()
            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = hcString(LocR.string.label_outcome),
                style = MaterialTheme.typography.labelLarge,
                color = HcColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    VisitStatus.COMPLETED,
                    VisitStatus.REFERRED,
                    VisitStatus.RESCHEDULED,
                    VisitStatus.PENDING
                ).forEach { status ->
                    HcFilterChip(
                        label = visitStatusLabel(status),
                        selected = selectedStatus == status,
                        onClick = { selectedStatus = status }
                    )
                }
            }

            if (selectedStatus == VisitStatus.RESCHEDULED && onReschedule != null) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(hcString(LocR.string.vn_missed_why), style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    reasons.forEachIndexed { index, label ->
                        HcFilterChip(label = label, selected = reason == index, onClick = { reason = index })
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(hcString(LocR.string.vn_missed_when), style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        1 to LocR.string.vn_when_tomorrow,
                        3 to LocR.string.vn_when_three_days,
                        7 to LocR.string.vn_when_week
                    ).forEach { (days, label) ->
                        HcFilterChip(label = hcString(label), selected = daysAhead == days, onClick = { daysAhead = days })
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = bp,
                    onValueChange = { bp = it },
                    label = { Text(hcString(LocR.string.label_bp_optional)) },
                    placeholder = { Text("118/76") },
                    singleLine = true,
                    colors = hcTextFieldColors(),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = tempC,
                    onValueChange = { tempC = it },
                    label = { Text(hcString(LocR.string.label_temp_optional)) },
                    placeholder = { Text("36.8") },
                    singleLine = true,
                    colors = hcTextFieldColors(),
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(hcString(LocR.string.label_field_notes)) },
                minLines = 3,
                maxLines = 4,
                colors = hcTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(18.dp))
            HcSheetActionRow(
                cancelLabel = hcString(LocR.string.action_cancel),
                primaryLabel = hcString(LocR.string.action_save_visit),
                onCancel = onDismiss,
                onConfirm = {
                    if (selectedStatus == VisitStatus.RESCHEDULED && onReschedule != null) {
                        val why = listOf(reasons[reason], notes.removePrefix(visit.clinicalNotes).trim())
                        onReschedule(daysAhead, why.filter { it.isNotBlank() }.joinToString(": "))
                    } else {
                        onSave(selectedStatus, bp, tempC, notes)
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewVisitSheet(
    households: List<Household>,
    onDismiss: () -> Unit,
    onCreate: (
        household: Household,
        memberName: String,
        visitType: VisitType,
        priority: VisitPriority,
        reason: String
    ) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var selectedHousehold by remember(households) { mutableStateOf(households.firstOrNull()) }
    var memberName by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf(VisitType.GENERAL_FOLLOWUP) }
    var selectedPriority by remember { mutableStateOf(VisitPriority.SCHEDULED) }
    var reason by remember { mutableStateOf("") }

    HcModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Text(
                text = hcString(LocR.string.new_visit_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                color = HcColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = hcString(LocR.string.label_select_household),
                style = MaterialTheme.typography.labelLarge,
                color = HcColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                households.forEach { hh ->
                    val selected = hh.id == selectedHousehold?.id
                    val interaction = remember(hh.id) { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .hcPressScale(interaction, 0.96f)
                            .clip(RoundedCornerShape(HcRadius.sm))
                            .background(if (selected) HcColors.PrimaryContainer else HcColors.Background)
                            .border(
                                1.dp,
                                if (selected) HcColors.Primary else HcColors.Border,
                                RoundedCornerShape(HcRadius.sm)
                            )
                            .clickable(
                                interactionSource = interaction,
                                indication = hcRipple(bounded = true),
                                role = Role.Tab
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedHousehold = hh
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = hh.id,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) HcColors.Primary else HcColors.TextSecondary
                        )
                        Text(
                            text = hh.headName,
                            style = MaterialTheme.typography.labelLarge,
                            color = HcColors.TextPrimary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            OutlinedTextField(
                value = memberName,
                onValueChange = { memberName = it },
                label = { Text(hcString(LocR.string.label_member_name)) },
                singleLine = true,
                colors = hcTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = hcString(LocR.string.label_visit_type),
                style = MaterialTheme.typography.labelLarge,
                color = HcColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VisitType.entries.forEach { type ->
                    HcFilterChip(
                        label = visitTypeLabel(type),
                        selected = selectedType == type,
                        onClick = { selectedType = type }
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = hcString(LocR.string.label_priority),
                style = MaterialTheme.typography.labelLarge,
                color = HcColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HcFilterChip(
                    label = hcString(LocR.string.filter_urgent),
                    selected = selectedPriority == VisitPriority.URGENT,
                    onClick = { selectedPriority = VisitPriority.URGENT }
                )
                HcFilterChip(
                    label = hcString(LocR.string.filter_due_today),
                    selected = selectedPriority == VisitPriority.SCHEDULED,
                    onClick = { selectedPriority = VisitPriority.SCHEDULED }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = reason,
                onValueChange = { reason = it },
                label = { Text(hcString(LocR.string.label_reason)) },
                minLines = 2,
                colors = hcTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(18.dp))
            HcSheetActionRow(
                cancelLabel = hcString(LocR.string.action_cancel),
                primaryLabel = hcString(LocR.string.action_save_visit),
                primaryEnabled = selectedHousehold != null,
                onCancel = onDismiss,
                onConfirm = {
                    val hh = selectedHousehold ?: return@HcSheetActionRow
                    onCreate(hh, memberName, selectedType, selectedPriority, reason)
                }
            )
        }
    }
}

@Composable
fun hcTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = HcColors.Primary,
    unfocusedBorderColor = HcColors.BorderStrong,
    focusedLabelColor = HcColors.Primary,
    cursorColor = HcColors.Primary,
    focusedTextColor = HcColors.TextPrimary,
    unfocusedTextColor = HcColors.TextPrimary
)
