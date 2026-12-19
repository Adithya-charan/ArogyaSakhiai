package com.hc05.companion.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.designsystem.BadgeTone
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.designsystem.HcConfirmDialog
import com.hc05.companion.core.designsystem.HcFilterChip
import com.hc05.companion.core.designsystem.HcHairlineDivider
import com.hc05.companion.core.designsystem.HcIcons
import com.hc05.companion.core.designsystem.HcModalBottomSheet
import com.hc05.companion.core.designsystem.HcMotion
import com.hc05.companion.core.designsystem.HcRadius
import com.hc05.companion.core.designsystem.HcResponsiveContainer
import com.hc05.companion.core.designsystem.HcSegmentedControl
import com.hc05.companion.core.designsystem.HcSheetActionRow
import com.hc05.companion.core.designsystem.HcStatusBadge
import com.hc05.companion.core.designsystem.LocalHcReducedMotion
import com.hc05.companion.core.designsystem.hcPressScale
import com.hc05.companion.core.designsystem.hcRipple
import com.hc05.companion.core.designsystem.rememberDebouncedAction
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString
import com.hc05.companion.core.model.HealthWorker
import com.hc05.companion.core.model.SmsDispatchStatus
import com.hc05.companion.core.model.ThemePreference
import com.hc05.companion.core.model.WorkerRole
import com.hc05.companion.ui.common.connectivityLabel
import com.hc05.companion.ui.viewmodel.ProfileUiState

@Composable
fun ProfileScreen(
    uiState: ProfileUiState,
    onOpenProtocolLibrary: () -> Unit,
    onOpenLanguageSettings: () -> Unit,
    onSelectTheme: (ThemePreference) -> Unit,
    onUpdateWorkerProfile: (HealthWorker) -> Unit,
    onUpdateSmsStatus: (smsId: String, status: SmsDispatchStatus) -> Unit,
    onDeleteSms: (smsId: String) -> Unit,
    onResetDemoData: () -> Unit,
    onReplayDemoOnboarding: () -> Unit = {}
) {
    val worker = uiState.worker
    var showEditWorkerSheet by remember { mutableStateOf(false) }
    var showSmsQueueSheet by remember { mutableStateOf(false) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalHcReducedMotion.current

    HcResponsiveContainer(
        modifier = Modifier
            .fillMaxSize()
            .background(HcColors.Background)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "profile_header") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = hcString(LocR.string.profile_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = HcColors.TextPrimary
                    )

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(HcRadius.lg),
                        color = HcColors.Surface,
                        border = BorderStroke(1.dp, HcColors.Border),
                        shadowElevation = 0.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            val initials = (worker?.name ?: "SD")
                                .split(" ")
                                .filter { it.isNotBlank() }
                                .take(2)
                                .joinToString("") { it.first().uppercaseChar().toString() }
                                .ifBlank { "SD" }
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .background(HcColors.ForestGreen, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = initials,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White
                                )
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = worker?.name ?: "Sunita Devi",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = HcColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${worker?.role?.name ?: "ASHA"} · ${worker?.ward ?: "Ward 4"} · ${worker?.workerCode ?: "ASHA-TG-042"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HcColors.Primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${worker?.phcName ?: "Rampur PHC"} · ${worker?.villageName ?: "Rampur Sector B"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HcColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (worker != null) {
                                val editInteraction = remember { MutableInteractionSource() }
                                OutlinedButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        showEditWorkerSheet = true
                                    },
                                    interactionSource = editInteraction,
                                    modifier = Modifier
                                        .heightIn(min = 42.dp)
                                        .hcPressScale(editInteraction, 0.96f),
                                    shape = RoundedCornerShape(HcRadius.pill),
                                    border = BorderStroke(1.dp, HcColors.BorderStrong),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Edit,
                                        contentDescription = hcString(LocR.string.action_edit),
                                        tint = HcColors.Primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = hcString(LocR.string.action_edit),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = HcColors.Primary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "profile_tools") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(HcRadius.lg),
                    color = HcColors.Surface,
                    border = BorderStroke(1.dp, HcColors.Border),
                    shadowElevation = 0.dp
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        ProfileActionRow(
                            icon = HcIcons.ProtocolManual,
                            title = hcString(LocR.string.profile_protocol_library),
                            trailingLabel = null,
                            onClick = onOpenProtocolLibrary
                        )
                        HcHairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        ProfileActionRow(
                            icon = Icons.Outlined.Language,
                            title = hcString(LocR.string.profile_language_settings),
                            trailingLabel = uiState.currentLanguage.nativeName,
                            onClick = onOpenLanguageSettings
                        )
                        HcHairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        ProfileActionRow(
                            icon = Icons.Outlined.Sms,
                            title = hcString(LocR.string.sms_queue_title),
                            trailingLabel = "${uiState.queuedSmsCount}",
                            onClick = { showSmsQueueSheet = true }
                        )
                    }
                }
            }

            item(key = "profile_appearance") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(HcRadius.lg),
                    color = HcColors.Surface,
                    border = BorderStroke(1.dp, HcColors.Border),
                    shadowElevation = 0.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = hcString(LocR.string.theme_section_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = HcColors.TextPrimary
                        )
                        HcSegmentedControl(
                            options = listOf(
                                ThemePreference.SYSTEM to hcString(LocR.string.theme_system),
                                ThemePreference.LIGHT to hcString(LocR.string.theme_light),
                                ThemePreference.DARK to hcString(LocR.string.theme_dark)
                            ),
                            selected = uiState.themePreference,
                            onSelect = onSelectTheme
                        )
                    }
                }
            }

            item(key = "profile_storage") {
                val resetInteraction = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(HcRadius.lg),
                    color = HcColors.Surface,
                    border = BorderStroke(1.dp, HcColors.Border),
                    shadowElevation = 0.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(HcColors.PrimaryContainer, CircleShape)
                                    .border(1.dp, HcColors.PrimaryBorder, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CloudOff,
                                    contentDescription = null,
                                    tint = HcColors.Primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = hcString(LocR.string.profile_storage_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = HcColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${hcString(LocR.string.offline_sheet_records, uiState.householdCount, uiState.visitCount)} · ${connectivityLabel(uiState.connectivityState)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HcColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showResetConfirmDialog = true
                            },
                            interactionSource = resetInteraction,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .hcPressScale(resetInteraction, 0.975f),
                            border = BorderStroke(1.dp, HcColors.BorderStrong),
                            shape = RoundedCornerShape(HcRadius.pill)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                tint = HcColors.TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = hcString(LocR.string.profile_reset_demo),
                                color = HcColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        AnimatedVisibility(
                            visible = uiState.resetBannerVisible,
                            enter = fadeIn(HcMotion.selectionSpec(reducedMotion)),
                            exit = fadeOut(HcMotion.tapSpec(reducedMotion))
                        ) {
                            HcStatusBadge(
                                label = hcString(LocR.string.profile_reset_done),
                                tone = BadgeTone.EMERALD
                            )
                        }
                    }
                }
            }

            item(key = "profile_version_footer") {
                val demoInteraction = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = hcString(LocR.string.profile_version_info, "1.0.0"),
                        style = MaterialTheme.typography.labelSmall,
                        color = HcColors.TextTertiary
                    )
                    Text(
                        text = " · ",
                        style = MaterialTheme.typography.labelSmall,
                        color = HcColors.TextTertiary
                    )
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(HcRadius.pill))
                            .clickable(
                                interactionSource = demoInteraction,
                                indication = hcRipple(bounded = true),
                                role = Role.Button
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onReplayDemoOnboarding()
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = hcString(LocR.string.profile_demo_replay),
                            style = MaterialTheme.typography.labelSmall,
                            color = HcColors.TextTertiary
                        )
                    }
                }
            }
        }
    }

    if (showResetConfirmDialog) {
        HcConfirmDialog(
            title = hcString(LocR.string.profile_reset_demo),
            message = hcString(LocR.string.offline_sheet_records, uiState.householdCount, uiState.visitCount),
            confirmLabel = hcString(LocR.string.action_mark_complete),
            cancelLabel = hcString(LocR.string.action_cancel),
            onConfirm = {
                showResetConfirmDialog = false
                onResetDemoData()
            },
            onDismiss = { showResetConfirmDialog = false }
        )
    }

    if (showEditWorkerSheet && worker != null) {
        EditWorkerProfileSheet(
            worker = worker,
            onDismiss = { showEditWorkerSheet = false },
            onSave = { updated ->
                onUpdateWorkerProfile(updated)
                showEditWorkerSheet = false
            }
        )
    }

    if (showSmsQueueSheet) {
        SmsQueueSheet(
            pendingSmsList = uiState.pendingSmsList,
            onDismiss = { showSmsQueueSheet = false },
            onUpdateSmsStatus = onUpdateSmsStatus,
            onDeleteSms = onDeleteSms
        )
    }
}

@Composable
private fun ProfileActionRow(
    icon: ImageVector,
    title: String,
    trailingLabel: String?,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val debouncedClick = rememberDebouncedAction(onAction = onClick)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = hcRipple(bounded = true),
                role = Role.Button
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                debouncedClick()
            }
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(HcColors.PrimaryContainer, CircleShape)
                .border(1.dp, HcColors.PrimaryBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = HcColors.Primary,
                modifier = Modifier.size(20.dp)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = HcColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!trailingLabel.isNullOrBlank()) {
            Text(
                text = trailingLabel,
                style = MaterialTheme.typography.bodySmall,
                color = HcColors.TextSecondary,
                maxLines = 1
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = HcColors.TextTertiary
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditWorkerProfileSheet(
    worker: HealthWorker,
    onDismiss: () -> Unit,
    onSave: (HealthWorker) -> Unit
) {
    var name by remember(worker.id) { mutableStateOf(worker.name) }
    var role by remember(worker.id) { mutableStateOf(worker.role) }
    var workerCode by remember(worker.id) { mutableStateOf(worker.workerCode) }
    var village by remember(worker.id) { mutableStateOf(worker.villageName) }
    var subCentre by remember(worker.id) { mutableStateOf(worker.subCentre) }
    var phc by remember(worker.id) { mutableStateOf(worker.phcName) }
    var ward by remember(worker.id) { mutableStateOf(worker.ward) }
    var phone by remember(worker.id) { mutableStateOf(worker.phoneNumber) }

    HcModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Text(
                text = hcString(LocR.string.worker_edit_title),
                style = MaterialTheme.typography.titleLarge,
                color = HcColors.TextPrimary
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // The role belongs to the signed-in account and cannot be changed from the profile; use sign-out and provisioning.
                HcFilterChip(label = role.name, selected = true, onClick = {})
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(hcString(LocR.string.label_worker_name)) },
                singleLine = true,
                colors = hcTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = workerCode,
                onValueChange = { workerCode = it },
                label = { Text(hcString(LocR.string.label_worker_code)) },
                singleLine = true,
                colors = hcTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = village,
                onValueChange = { village = it },
                label = { Text(hcString(LocR.string.label_worker_village)) },
                singleLine = true,
                colors = hcTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = subCentre,
                onValueChange = { subCentre = it },
                label = { Text(hcString(LocR.string.label_worker_subcentre)) },
                singleLine = true,
                colors = hcTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = phc,
                onValueChange = { phc = it },
                label = { Text(hcString(LocR.string.label_worker_phc)) },
                singleLine = true,
                colors = hcTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = ward,
                    onValueChange = { ward = it },
                    label = { Text(hcString(LocR.string.label_worker_ward)) },
                    singleLine = true,
                    colors = hcTextFieldColors(),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(hcString(LocR.string.label_worker_phone)) },
                    singleLine = true,
                    colors = hcTextFieldColors(),
                    modifier = Modifier.weight(1.3f)
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
            HcSheetActionRow(
                cancelLabel = hcString(LocR.string.action_cancel),
                primaryLabel = hcString(LocR.string.action_save),
                primaryEnabled = name.isNotBlank(),
                onCancel = onDismiss,
                onConfirm = {
                    onSave(
                        worker.copy(
                            name = name,
                            role = role,
                            workerCode = workerCode,
                            villageName = village,
                            subCentre = subCentre,
                            phcName = phc,
                            ward = ward,
                            phoneNumber = phone
                        )
                    )
                }
            )
        }
    }
}
