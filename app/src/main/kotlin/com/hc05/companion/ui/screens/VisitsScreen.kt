package com.hc05.companion.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.designsystem.BadgeTone
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.designsystem.HcEmptyState
import com.hc05.companion.core.designsystem.HcFeedbackBanner
import com.hc05.companion.core.designsystem.HcFilterChip
import com.hc05.companion.core.designsystem.HcHairlineDivider
import com.hc05.companion.core.designsystem.HcIcons
import com.hc05.companion.core.designsystem.HcLoadingState
import com.hc05.companion.core.designsystem.HcModalBottomSheet
import com.hc05.companion.core.designsystem.HcMotion
import com.hc05.companion.core.designsystem.HcRadius
import com.hc05.companion.core.designsystem.HcResponsiveContainer
import com.hc05.companion.core.designsystem.HcSearchBar
import com.hc05.companion.core.designsystem.HcSegmentedControl
import com.hc05.companion.core.designsystem.HcSheetActionRow
import com.hc05.companion.core.designsystem.HcStatusBadge
import com.hc05.companion.core.designsystem.LocalHcReducedMotion
import com.hc05.companion.core.designsystem.hcPressScale
import com.hc05.companion.core.designsystem.hcRipple
import com.hc05.companion.core.designsystem.rememberDebouncedAction
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString
import com.hc05.companion.core.model.AppointmentCategory
import com.hc05.companion.core.model.AppointmentDueStatus
import com.hc05.companion.core.model.AppointmentItem
import com.hc05.companion.core.model.Household
import com.hc05.companion.core.model.VisitPriority
import com.hc05.companion.core.model.VisitStatus
import com.hc05.companion.core.model.VisitTask
import com.hc05.companion.core.model.VisitType
import com.hc05.companion.ui.common.visitStatusLabel
import com.hc05.companion.ui.common.visitStatusTone
import com.hc05.companion.ui.common.visitTypeLabel
import com.hc05.companion.ui.viewmodel.VisitFilter
import com.hc05.companion.ui.viewmodel.VisitsSectionMode
import com.hc05.companion.ui.viewmodel.VisitsUiState
import kotlinx.coroutines.delay

@Composable
fun VisitsScreen(
    uiState: VisitsUiState,
    onSectionModeChange: (VisitsSectionMode) -> Unit,
    onFilterChange: (VisitFilter) -> Unit,
    onCareCategoryChange: (AppointmentCategory?) -> Unit,
    onSearchChange: (String) -> Unit,
    onRecordVisit: (visitId: String, status: VisitStatus, bp: String, tempC: String, notes: String) -> Unit,
    onUndoVisit: (VisitTask) -> Unit = {},
    onScheduleVisit: (
        household: Household,
        memberName: String,
        visitType: VisitType,
        priority: VisitPriority,
        reason: String
    ) -> Unit,
    onToggleCareCompleted: (appointmentId: String) -> Unit,
    onAddCareMilestone: (
        householdId: String,
        beneficiaryName: String,
        category: AppointmentCategory,
        title: String,
        dueDateLabel: String,
        dueTimeLabel: String,
        locationLabel: String,
        notes: String
    ) -> Unit,
    onOpenHouseholdDetail: (String) -> Unit
) {
    var activeVisitForModal by remember { mutableStateOf<VisitTask?>(null) }
    var showNewVisitSheet by remember { mutableStateOf(false) }
    var showNewCareSheet by remember { mutableStateOf(false) }
    var undoSnapshotBanner by remember { mutableStateOf<VisitTask?>(null) }

    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalHcReducedMotion.current
    val addBtnInteraction = remember { MutableInteractionSource() }
    val debouncedAdd = rememberDebouncedAction {
        if (uiState.sectionMode == VisitsSectionMode.DAILY_VISITS) {
            showNewVisitSheet = true
        } else {
            showNewCareSheet = true
        }
    }

    LaunchedEffect(undoSnapshotBanner) {
        if (undoSnapshotBanner != null) {
            delay(4_500L)
            undoSnapshotBanner = null
        }
    }

    HcResponsiveContainer(
        modifier = Modifier
            .fillMaxSize()
            .background(HcColors.Background)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = hcString(LocR.string.visits_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = HcColors.TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                debouncedAdd()
                            },
                            interactionSource = addBtnInteraction,
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .hcPressScale(addBtnInteraction, 0.96f),
                            colors = ButtonDefaults.buttonColors(containerColor = HcColors.ForestGreen),
                            shape = RoundedCornerShape(HcRadius.pill),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (uiState.sectionMode == VisitsSectionMode.DAILY_VISITS) {
                                    hcString(LocR.string.action_add_visit)
                                } else {
                                    hcString(LocR.string.action_add_care_milestone)
                                },
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Unified Tonal Mode Switch with GPU-translated thumb
                    HcSegmentedControl(
                        options = listOf(
                            VisitsSectionMode.DAILY_VISITS to hcString(LocR.string.nav_visits),
                            VisitsSectionMode.CARE_TRACKING to hcString(LocR.string.section_care_tracking)
                        ),
                        selected = uiState.sectionMode,
                        onSelect = onSectionModeChange
                    )

                    HcSearchBar(
                        query = uiState.searchQuery,
                        onQueryChange = onSearchChange,
                        placeholder = hcString(LocR.string.visits_search_hint),
                        clearContentDescription = hcString(LocR.string.assistant_clear)
                    )

                    if (uiState.sectionMode == VisitsSectionMode.DAILY_VISITS) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HcFilterChip(
                                label = "${hcString(LocR.string.filter_all)} (${uiState.totalCount})",
                                selected = uiState.selectedFilter == VisitFilter.ALL,
                                onClick = { onFilterChange(VisitFilter.ALL) }
                            )
                            HcFilterChip(
                                label = "${hcString(LocR.string.filter_due_today)} (${uiState.pendingCount})",
                                selected = uiState.selectedFilter == VisitFilter.PENDING,
                                onClick = { onFilterChange(VisitFilter.PENDING) }
                            )
                            HcFilterChip(
                                label = "${hcString(LocR.string.filter_urgent)} (${uiState.urgentCount})",
                                selected = uiState.selectedFilter == VisitFilter.URGENT,
                                onClick = { onFilterChange(VisitFilter.URGENT) }
                            )
                            HcFilterChip(
                                label = "${hcString(LocR.string.filter_completed)} (${uiState.completedCount})",
                                selected = uiState.selectedFilter == VisitFilter.COMPLETED,
                                onClick = { onFilterChange(VisitFilter.COMPLETED) }
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HcFilterChip(
                                label = hcString(LocR.string.filter_all),
                                selected = uiState.selectedCareCategory == null,
                                onClick = { onCareCategoryChange(null) }
                            )
                            HcFilterChip(
                                label = hcString(LocR.string.care_cat_anc),
                                selected = uiState.selectedCareCategory == AppointmentCategory.ANC,
                                onClick = { onCareCategoryChange(AppointmentCategory.ANC) }
                            )
                            HcFilterChip(
                                label = hcString(LocR.string.care_cat_immunisation),
                                selected = uiState.selectedCareCategory == AppointmentCategory.IMMUNISATION,
                                onClick = { onCareCategoryChange(AppointmentCategory.IMMUNISATION) }
                            )
                            HcFilterChip(
                                label = hcString(LocR.string.care_cat_chronic),
                                selected = uiState.selectedCareCategory == AppointmentCategory.CHRONIC_CARE,
                                onClick = { onCareCategoryChange(AppointmentCategory.CHRONIC_CARE) }
                            )
                        }
                    }
                }

                HcHairlineDivider()

                when {
                    uiState.isLoading -> {
                        HcLoadingState(message = hcString(LocR.string.loading_records))
                    }
                    uiState.sectionMode == VisitsSectionMode.DAILY_VISITS && uiState.visits.isEmpty() -> {
                        when {
                            uiState.searchQuery.isNotBlank() -> HcEmptyState(
                                icon = Icons.Outlined.SearchOff,
                                title = hcString(LocR.string.empty_visits_title),
                                description = hcString(LocR.string.empty_visits_desc),
                                actionLabel = hcString(LocR.string.search_clear_action),
                                onActionClick = { onSearchChange("") }
                            )
                            (uiState.selectedFilter == VisitFilter.PENDING || uiState.selectedFilter == VisitFilter.URGENT) &&
                                uiState.totalCount > 0 &&
                                uiState.pendingCount == 0 -> HcEmptyState(
                                icon = Icons.Outlined.CheckCircle,
                                title = hcString(LocR.string.all_visits_done_title),
                                description = hcString(LocR.string.all_visits_done_desc),
                                tint = HcColors.Primary,
                                containerColor = HcColors.PrimaryContainer,
                                borderColor = HcColors.PrimaryBorder,
                                actionLabel = hcString(LocR.string.filter_reset_action),
                                onActionClick = { onFilterChange(VisitFilter.ALL) }
                            )
                            else -> HcEmptyState(
                                icon = Icons.Outlined.EventAvailable,
                                title = hcString(LocR.string.empty_visits_title),
                                description = hcString(LocR.string.empty_visits_desc),
                                actionLabel = if (uiState.selectedFilter != VisitFilter.ALL) {
                                    hcString(LocR.string.filter_reset_action)
                                } else null,
                                onActionClick = if (uiState.selectedFilter != VisitFilter.ALL) {
                                    { onFilterChange(VisitFilter.ALL) }
                                } else null
                            )
                        }
                    }
                    uiState.sectionMode == VisitsSectionMode.CARE_TRACKING && uiState.appointments.isEmpty() -> {
                        HcEmptyState(
                            icon = if (uiState.searchQuery.isNotBlank()) Icons.Outlined.SearchOff else Icons.Outlined.EventAvailable,
                            title = hcString(LocR.string.empty_visits_title),
                            description = hcString(LocR.string.empty_visits_desc),
                            actionLabel = when {
                                uiState.searchQuery.isNotBlank() -> hcString(LocR.string.search_clear_action)
                                uiState.selectedCareCategory != null -> hcString(LocR.string.filter_reset_action)
                                else -> null
                            },
                            onActionClick = when {
                                uiState.searchQuery.isNotBlank() -> { { onSearchChange("") } }
                                uiState.selectedCareCategory != null -> { { onCareCategoryChange(null) } }
                                else -> null
                            }
                        )
                    }
                    uiState.sectionMode == VisitsSectionMode.DAILY_VISITS -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(HcColors.Surface),
                            contentPadding = PaddingValues(bottom = if (undoSnapshotBanner != null) 88.dp else 24.dp)
                        ) {
                            itemsIndexed(
                                items = uiState.visits,
                                key = { _, item -> item.id }
                            ) { index, visit ->
                                VisitScheduleRow(
                                    visit = visit,
                                    onOpenHousehold = { onOpenHouseholdDetail(visit.householdId) },
                                    onRecordClick = { activeVisitForModal = visit }
                                )
                                if (index < uiState.visits.lastIndex) {
                                    HcHairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                }
                            }
                            item(key = "visits_bottom_divider") {
                                HcHairlineDivider()
                            }
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(HcColors.Surface),
                            contentPadding = PaddingValues(bottom = 24.dp)
                        ) {
                            itemsIndexed(
                                items = uiState.appointments,
                                key = { _, item -> item.id }
                            ) { index, apt ->
                                CareTrackingRow(
                                    appointment = apt,
                                    onOpenHousehold = { onOpenHouseholdDetail(apt.householdId) },
                                    onToggleDone = { onToggleCareCompleted(apt.id) }
                                )
                                if (index < uiState.appointments.lastIndex) {
                                    HcHairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                }
                            }
                            item(key = "care_bottom_divider") {
                                HcHairlineDivider()
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = undoSnapshotBanner != null,
                enter = slideInVertically(HcMotion.componentSpec(reducedMotion)) { it } +
                    fadeIn(HcMotion.selectionSpec(reducedMotion)),
                exit = slideOutVertically(HcMotion.buttonSpec(reducedMotion)) { it } +
                    fadeOut(HcMotion.tapSpec(reducedMotion)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                undoSnapshotBanner?.let { snapshot ->
                    HcFeedbackBanner(
                        message = hcString(LocR.string.visit_recorded_banner, snapshot.memberName),
                        undoLabel = hcString(LocR.string.action_undo),
                        onUndo = {
                            onUndoVisit(snapshot)
                            undoSnapshotBanner = null
                        }
                    )
                }
            }
        }
    }

    activeVisitForModal?.let { visit ->
        RecordVisitSheet(
            visit = visit,
            onDismiss = { activeVisitForModal = null },
            onSave = { status, bp, tempC, notes ->
                val prior = visit
                onRecordVisit(visit.id, status, bp, tempC, notes)
                activeVisitForModal = null
                undoSnapshotBanner = prior
            }
        )
    }

    if (showNewVisitSheet) {
        NewVisitSheet(
            households = uiState.households,
            onDismiss = { showNewVisitSheet = false },
            onCreate = { household, memberName, type, priority, reason ->
                onScheduleVisit(household, memberName, type, priority, reason)
                showNewVisitSheet = false
            }
        )
    }

    if (showNewCareSheet) {
        AddCareMilestoneSheet(
            households = uiState.households,
            onDismiss = { showNewCareSheet = false },
            onSave = { hhId, name, cat, title, date, time, location, notes ->
                onAddCareMilestone(hhId, name, cat, title, date, time, location, notes)
                showNewCareSheet = false
            }
        )
    }
}

@Composable
private fun VisitScheduleRow(
    visit: VisitTask,
    onOpenHousehold: () -> Unit,
    onRecordClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val debouncedOpen = rememberDebouncedAction(onAction = onOpenHousehold)
    val debouncedRecord = rememberDebouncedAction(onAction = onRecordClick)
    val isUrgentPending = visit.priority == VisitPriority.URGENT && visit.status == VisitStatus.PENDING
    val isDone = visit.status == VisitStatus.COMPLETED

    val iconTint = when {
        isUrgentPending -> HcColors.Urgent
        isDone -> HcColors.Primary
        else -> HcColors.TextSecondary
    }
    val iconBg = when {
        isUrgentPending -> HcColors.UrgentContainer
        isDone -> HcColors.PrimaryContainer
        else -> HcColors.SurfaceSubtle
    }
    val iconBorder = when {
        isUrgentPending -> HcColors.UrgentBorder
        isDone -> HcColors.PrimaryBorder
        else -> HcColors.Border
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = hcRipple(bounded = true),
                role = Role.Button
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                debouncedOpen()
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .background(iconBg, CircleShape)
                .border(1.dp, iconBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isDone) Icons.Outlined.CheckCircle else Icons.Outlined.Schedule,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = visit.memberName,
                style = MaterialTheme.typography.titleMedium,
                color = HcColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isUrgentPending) {
                    HcStatusBadge(
                        label = hcString(LocR.string.filter_urgent),
                        tone = BadgeTone.URGENT,
                        showDot = false
                    )
                } else if (visit.status != VisitStatus.PENDING) {
                    HcStatusBadge(
                        label = visitStatusLabel(visit.status),
                        tone = visitStatusTone(visit.status),
                        showDot = false
                    )
                }
                Text(
                    text = "${visitTypeLabel(visit.visitType)} · ${visit.scheduledTimeLabel}",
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
                debouncedRecord()
            },
            modifier = Modifier.heightIn(min = 44.dp),
            border = BorderStroke(1.dp, if (isDone) HcColors.BorderStrong else HcColors.PrimaryBorder),
            shape = RoundedCornerShape(HcRadius.pill),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                text = hcString(LocR.string.action_record_visit),
                style = MaterialTheme.typography.labelLarge,
                color = if (isDone) HcColors.TextSecondary else HcColors.Primary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CareTrackingRow(
    appointment: AppointmentItem,
    onOpenHousehold: () -> Unit,
    onToggleDone: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val debouncedOpen = rememberDebouncedAction(onAction = onOpenHousehold)
    val debouncedToggle = rememberDebouncedAction(cooldownMs = 250L, onAction = onToggleDone)
    val icon = when (appointment.category) {
        AppointmentCategory.IMMUNISATION -> HcIcons.VaccineVial
        AppointmentCategory.ANC -> HcIcons.MaternalHeart
        AppointmentCategory.CHRONIC_CARE -> Icons.Outlined.MonitorHeart
    }

    val bgColor = if (appointment.isCompleted) HcColors.SurfaceSubtle else HcColors.PrimaryContainer
    val borderColor = if (appointment.isCompleted) HcColors.Border else HcColors.PrimaryBorder

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = hcRipple(bounded = true),
                role = Role.Button
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                debouncedOpen()
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .background(bgColor, CircleShape)
                .border(1.dp, borderColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (appointment.isCompleted) Icons.Outlined.Check else icon,
                contentDescription = null,
                tint = if (appointment.isCompleted) HcColors.TextSecondary else HcColors.Primary,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = appointment.beneficiaryName,
                style = MaterialTheme.typography.titleMedium.copy(
                    textDecoration = if (appointment.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                ),
                color = if (appointment.isCompleted) HcColors.TextTertiary else HcColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${appointment.title} · ${appointment.dueDateLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = HcColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val dueStatus = appointment.dueStatus()
            if (dueStatus != AppointmentDueStatus.COMPLETED) {
                val (badgeLabel, badgeTone) = when (dueStatus) {
                    AppointmentDueStatus.OVERDUE -> "Overdue" to BadgeTone.URGENT
                    AppointmentDueStatus.DUE_TODAY -> "Due Today" to BadgeTone.WARNING
                    AppointmentDueStatus.UPCOMING -> "Upcoming" to BadgeTone.NEUTRAL
                    AppointmentDueStatus.COMPLETED -> "Done" to BadgeTone.EMERALD
                }
                HcStatusBadge(label = badgeLabel, tone = badgeTone, showDot = false)
            }
        }
        OutlinedButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                debouncedToggle()
            },
            modifier = Modifier.heightIn(min = 44.dp),
            border = BorderStroke(1.dp, if (appointment.isCompleted) HcColors.BorderStrong else HcColors.PrimaryBorder),
            shape = RoundedCornerShape(HcRadius.pill),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Text(
                text = if (appointment.isCompleted) {
                    hcString(LocR.string.care_completed_label)
                } else {
                    hcString(LocR.string.care_mark_done)
                },
                style = MaterialTheme.typography.labelLarge,
                color = if (appointment.isCompleted) HcColors.TextSecondary else HcColors.Primary,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddCareMilestoneSheet(
    households: List<Household>,
    onDismiss: () -> Unit,
    onSave: (
        householdId: String,
        beneficiaryName: String,
        category: AppointmentCategory,
        title: String,
        dueDateLabel: String,
        dueTimeLabel: String,
        locationLabel: String,
        notes: String
    ) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalHcReducedMotion.current
    var selectedHousehold by remember(households) { mutableStateOf(households.firstOrNull()) }
    var beneficiaryName by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(AppointmentCategory.ANC) }
    var title by remember { mutableStateOf("") }
    var dueDate by remember { mutableStateOf("Tomorrow") }
    var dueTime by remember { mutableStateOf("10:00 AM") }
    var location by remember { mutableStateOf("Sub-Centre Ward 4") }
    var showError by remember { mutableStateOf(false) }

    HcModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = hcString(LocR.string.action_add_care_milestone),
                style = MaterialTheme.typography.titleLarge,
                color = HcColors.TextPrimary
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                households.forEach { hh ->
                    HcFilterChip(
                        label = "${hh.id} · ${hh.headName}",
                        selected = hh.id == selectedHousehold?.id,
                        onClick = { selectedHousehold = hh }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HcFilterChip(
                    label = hcString(LocR.string.care_cat_anc),
                    selected = category == AppointmentCategory.ANC,
                    onClick = { category = AppointmentCategory.ANC }
                )
                HcFilterChip(
                    label = hcString(LocR.string.care_cat_immunisation),
                    selected = category == AppointmentCategory.IMMUNISATION,
                    onClick = { category = AppointmentCategory.IMMUNISATION }
                )
                HcFilterChip(
                    label = hcString(LocR.string.care_cat_chronic),
                    selected = category == AppointmentCategory.CHRONIC_CARE,
                    onClick = { category = AppointmentCategory.CHRONIC_CARE }
                )
            }

            OutlinedTextField(
                value = beneficiaryName,
                onValueChange = {
                    beneficiaryName = it
                    if (showError) showError = false
                },
                label = { Text(hcString(LocR.string.label_member_name)) },
                singleLine = true,
                isError = showError && beneficiaryName.isBlank(),
                colors = hcTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = title,
                onValueChange = {
                    title = it
                    if (showError) showError = false
                },
                label = { Text(hcString(LocR.string.label_reason)) },
                singleLine = true,
                isError = showError && title.isBlank(),
                colors = hcTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = dueDate,
                    onValueChange = { dueDate = it },
                    label = { Text(hcString(LocR.string.label_date)) },
                    singleLine = true,
                    colors = hcTextFieldColors(),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = dueTime,
                    onValueChange = { dueTime = it },
                    label = { Text(hcString(LocR.string.label_time)) },
                    singleLine = true,
                    colors = hcTextFieldColors(),
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = location,
                onValueChange = { location = it },
                label = { Text(hcString(LocR.string.label_facility_location)) },
                singleLine = true,
                colors = hcTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            AnimatedVisibility(
                visible = showError,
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
                primaryLabel = hcString(LocR.string.action_save),
                onCancel = onDismiss,
                onConfirm = {
                    val hhId = selectedHousehold?.id ?: "HH-101"
                    if (beneficiaryName.isBlank() || title.isBlank()) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showError = true
                    } else {
                        onSave(hhId, beneficiaryName, category, title, dueDate, dueTime, location, "")
                    }
                }
            )
        }
    }
}
