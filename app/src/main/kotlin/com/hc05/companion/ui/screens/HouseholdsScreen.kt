package com.hc05.companion.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.designsystem.BadgeTone
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.designsystem.HcEmptyState
import com.hc05.companion.core.designsystem.HcFilterChip
import com.hc05.companion.core.designsystem.HcHairlineDivider
import com.hc05.companion.core.designsystem.HcIcons
import com.hc05.companion.core.designsystem.HcLoadingState
import com.hc05.companion.core.designsystem.HcModalBottomSheet
import com.hc05.companion.core.designsystem.HcMotion
import com.hc05.companion.core.designsystem.HcRadius
import com.hc05.companion.core.designsystem.HcResponsiveContainer
import com.hc05.companion.core.designsystem.HcSearchBar
import com.hc05.companion.core.designsystem.HcSheetActionRow
import com.hc05.companion.core.designsystem.HcStatusBadge
import com.hc05.companion.core.designsystem.LocalHcReducedMotion
import com.hc05.companion.core.designsystem.hcPressScale
import com.hc05.companion.core.designsystem.hcRipple
import com.hc05.companion.core.designsystem.rememberDebouncedAction
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString
import com.hc05.companion.core.model.Household
import com.hc05.companion.core.model.RiskLevel
import com.hc05.companion.ui.common.riskLevelLabel
import com.hc05.companion.ui.viewmodel.HouseholdFilter
import com.hc05.companion.ui.viewmodel.HouseholdsUiState

@Composable
fun HouseholdsScreen(
    uiState: HouseholdsUiState,
    onFilterChange: (HouseholdFilter) -> Unit,
    onSearchChange: (String) -> Unit,
    onOpenHouseholdDetail: (String) -> Unit,
    onAddHousehold: (
        headName: String,
        hamletOrWard: String,
        landmark: String,
        riskLevel: RiskLevel,
        hasPregnantMember: Boolean,
        hasInfantMember: Boolean,
        notes: String
    ) -> Unit
) {
    var showAddSheet by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val addBtnInteraction = remember { MutableInteractionSource() }
    val debouncedAdd = rememberDebouncedAction { showAddSheet = true }

    HcResponsiveContainer(
        modifier = Modifier
            .fillMaxSize()
            .background(HcColors.Background)
    ) {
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = hcString(LocR.string.households_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = HcColors.TextPrimary
                        )
                        Text(
                            text = hcString(LocR.string.households_subtitle, uiState.totalCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = HcColors.TextSecondary
                        )
                    }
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
                            text = hcString(LocR.string.action_add_household),
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }

                HcSearchBar(
                    query = uiState.searchQuery,
                    onQueryChange = onSearchChange,
                    placeholder = hcString(LocR.string.households_search_hint),
                    clearContentDescription = hcString(LocR.string.assistant_clear)
                )

                val chipScroll = rememberScrollState()
                LaunchedEffect(uiState.selectedFilter) {
                    withFrameNanos { }
                    // The two condition chips sit at the far end of the row.
                    val atEnd = uiState.selectedFilter >= HouseholdFilter.HYPERTENSION
                    chipScroll.animateScrollTo(if (atEnd) chipScroll.maxValue else 0)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(chipScroll),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HcFilterChip(
                        label = hcString(LocR.string.filter_all),
                        selected = uiState.selectedFilter == HouseholdFilter.ALL,
                        onClick = { onFilterChange(HouseholdFilter.ALL) }
                    )
                    HcFilterChip(
                        label = hcString(LocR.string.filter_high_risk),
                        selected = uiState.selectedFilter == HouseholdFilter.HIGH_RISK,
                        onClick = { onFilterChange(HouseholdFilter.HIGH_RISK) }
                    )
                    HcFilterChip(
                        label = hcString(LocR.string.filter_anc),
                        selected = uiState.selectedFilter == HouseholdFilter.ANC,
                        onClick = { onFilterChange(HouseholdFilter.ANC) }
                    )
                    HcFilterChip(
                        label = hcString(LocR.string.filter_infant),
                        selected = uiState.selectedFilter == HouseholdFilter.INFANT,
                        onClick = { onFilterChange(HouseholdFilter.INFANT) }
                    )
                    HcFilterChip(
                        label = hcString(LocR.string.vn_f_hypertension),
                        selected = uiState.selectedFilter == HouseholdFilter.HYPERTENSION,
                        onClick = { onFilterChange(HouseholdFilter.HYPERTENSION) }
                    )
                    HcFilterChip(
                        label = hcString(LocR.string.vn_f_diabetes),
                        selected = uiState.selectedFilter == HouseholdFilter.DIABETES,
                        onClick = { onFilterChange(HouseholdFilter.DIABETES) }
                    )
                }
            }

            HcHairlineDivider()

            when {
                uiState.isLoading -> {
                    HcLoadingState(message = hcString(LocR.string.loading_records))
                }
                uiState.households.isEmpty() -> {
                    HcEmptyState(
                        icon = if (uiState.searchQuery.isNotBlank()) Icons.Outlined.SearchOff else HcIcons.HouseholdsGroup,
                        title = hcString(LocR.string.empty_households_title),
                        description = hcString(LocR.string.empty_households_desc),
                        actionLabel = when {
                            uiState.searchQuery.isNotBlank() -> hcString(LocR.string.search_clear_action)
                            uiState.selectedFilter != HouseholdFilter.ALL -> hcString(LocR.string.filter_reset_action)
                            else -> null
                        },
                        onActionClick = when {
                            uiState.searchQuery.isNotBlank() -> { { onSearchChange("") } }
                            uiState.selectedFilter != HouseholdFilter.ALL -> { { onFilterChange(HouseholdFilter.ALL) } }
                            else -> null
                        }
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(HcColors.Surface),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        itemsIndexed(
                            items = uiState.households,
                            key = { _, item -> item.id }
                        ) { index, household ->
                            HouseholdDirectoryRow(
                                household = household,
                                onClick = { onOpenHouseholdDetail(household.id) }
                            )
                            if (index < uiState.households.lastIndex) {
                                HcHairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                        }
                        item(key = "hh_bottom_divider") {
                            HcHairlineDivider()
                        }
                    }
                }
            }
        }
    }

    if (showAddSheet) {
        AddHouseholdSheet(
            onDismiss = { showAddSheet = false },
            onSave = { head, ward, landmark, risk, anc, infant, notes ->
                onAddHousehold(head, ward, landmark, risk, anc, infant, notes)
                showAddSheet = false
            }
        )
    }
}

@Composable
private fun HouseholdDirectoryRow(
    household: Household,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val debouncedClick = rememberDebouncedAction(onAction = onClick)
    val isHighRisk = household.riskLevel == RiskLevel.HIGH

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = hcRipple(bounded = true),
                role = Role.Button
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                debouncedClick()
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(
                    color = if (isHighRisk) HcColors.UrgentContainer else HcColors.PrimaryContainer,
                    shape = CircleShape
                )
                .border(
                    1.dp,
                    if (isHighRisk) HcColors.UrgentBorder else HcColors.PrimaryBorder,
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = HcIcons.HomeWorkspace,
                contentDescription = null,
                tint = if (isHighRisk) HcColors.Urgent else HcColors.Primary,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = household.headName,
                style = MaterialTheme.typography.titleMedium,
                color = HcColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${household.id} · ${hcString(LocR.string.members_count, household.totalMembers)}",
                style = MaterialTheme.typography.bodySmall,
                color = HcColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isHighRisk) {
            HcStatusBadge(
                label = riskLevelLabel(household.riskLevel),
                tone = BadgeTone.URGENT,
                showDot = false
            )
        } else if (household.hasPregnantMember) {
            HcStatusBadge(
                label = hcString(LocR.string.filter_anc),
                tone = BadgeTone.EMERALD,
                showDot = false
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
private fun AddHouseholdSheet(
    onDismiss: () -> Unit,
    onSave: (
        headName: String,
        hamletOrWard: String,
        landmark: String,
        riskLevel: RiskLevel,
        hasPregnantMember: Boolean,
        hasInfantMember: Boolean,
        notes: String
    ) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalHcReducedMotion.current
    var headName by remember { mutableStateOf("") }
    var ward by remember { mutableStateOf("Ward 4") }
    var landmark by remember { mutableStateOf("") }
    var riskLevel by remember { mutableStateOf(RiskLevel.LOW) }
    var hasPregnant by remember { mutableStateOf(false) }
    var hasInfant by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }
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
                text = hcString(LocR.string.household_new_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                color = HcColors.TextPrimary
            )

            OutlinedTextField(
                value = headName,
                onValueChange = {
                    headName = it
                    if (showError) showError = false
                },
                label = { Text(hcString(LocR.string.label_head_name)) },
                singleLine = true,
                isError = showError && headName.isBlank(),
                colors = hcTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = ward,
                onValueChange = { ward = it },
                label = { Text(hcString(LocR.string.label_hamlet_ward)) },
                singleLine = true,
                colors = hcTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = landmark,
                onValueChange = { landmark = it },
                label = { Text(hcString(LocR.string.label_landmark)) },
                singleLine = true,
                colors = hcTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = hcString(LocR.string.label_risk_level),
                style = MaterialTheme.typography.labelLarge,
                color = HcColors.TextPrimary
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RiskLevel.entries.forEach { level ->
                    HcFilterChip(
                        label = riskLevelLabel(level),
                        selected = riskLevel == level,
                        onClick = { riskLevel = level }
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable(role = Role.Checkbox) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        hasPregnant = !hasPregnant
                    }
                ) {
                    Checkbox(
                        checked = hasPregnant,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            hasPregnant = it
                        },
                        colors = CheckboxDefaults.colors(checkedColor = HcColors.Primary)
                    )
                    Text(hcString(LocR.string.filter_anc), style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(modifier = Modifier.width(16.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable(role = Role.Checkbox) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        hasInfant = !hasInfant
                    }
                ) {
                    Checkbox(
                        checked = hasInfant,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            hasInfant = it
                        },
                        colors = CheckboxDefaults.colors(checkedColor = HcColors.Primary)
                    )
                    Text(hcString(LocR.string.filter_infant), style = MaterialTheme.typography.bodyMedium)
                }
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(hcString(LocR.string.label_field_notes)) },
                minLines = 2,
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
                primaryLabel = hcString(LocR.string.action_save_household),
                onCancel = onDismiss,
                onConfirm = {
                    if (headName.isBlank()) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showError = true
                    } else {
                        onSave(headName, ward, landmark, riskLevel, hasPregnant, hasInfant, notes)
                    }
                }
            )
        }
    }
}
