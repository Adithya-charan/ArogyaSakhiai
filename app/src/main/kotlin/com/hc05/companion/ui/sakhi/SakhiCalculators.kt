package com.hc05.companion.ui.sakhi

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.ClinicalSafetyEngine
import com.hc05.companion.core.ai.DangerSignMatch
import com.hc05.companion.core.ai.SafetyPreCheckResult
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.designsystem.SakhiIcons
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.launch

private enum class BpOutcome { NONE, INVALID, NO_RULE }

/** Pregnancy week and BP check: worked out exactly, with no AI. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SakhiCalculatorsScreen(
    safetyEngine: ClinicalSafetyEngine,
    onBack: () -> Unit,
    onDanger: (seen: String, sign: DangerSignMatch) -> Unit
) {
    var lastPeriod by rememberSaveable { mutableLongStateOf(-1L) }
    var picking by remember { mutableStateOf(false) }
    var upper by rememberSaveable { mutableStateOf("") }
    var lower by rememberSaveable { mutableStateOf("") }
    var pregnant by rememberSaveable { mutableStateOf(true) }
    var outcome by remember { mutableStateOf(BpOutcome.NONE) }
    val scope = rememberCoroutineScope()

    Column(
        Modifier
            .fillMaxSize()
            .background(HcColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        SakhiTopBar(onBack = onBack, title = hcString(LocR.string.sk_calc_title))
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SakhiCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(hcString(LocR.string.sk_calc_pregnancy), style = MaterialTheme.typography.titleLarge)
                    Text(hcString(LocR.string.sk_calc_lmp), style = MaterialTheme.typography.bodyMedium)
                    SakhiButton(
                        text = if (lastPeriod < 0) hcString(LocR.string.sk_calc_pick) else formatDate(lastPeriod),
                        onClick = { picking = true },
                        style = SakhiButtonStyle.Secondary,
                        icon = SakhiIcons.Clock,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (lastPeriod >= 0) PregnancyResult(lastPeriod)
                }
            }

            SakhiCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(hcString(LocR.string.sk_calc_bp), style = MaterialTheme.typography.titleLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NumberField(upper, hcString(LocR.string.sk_calc_sys), Modifier.weight(1f)) {
                            upper = it
                            outcome = BpOutcome.NONE
                        }
                        NumberField(lower, hcString(LocR.string.sk_calc_dia), Modifier.weight(1f)) {
                            lower = it
                            outcome = BpOutcome.NONE
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = pregnant, role = Role.Checkbox) {
                                pregnant = it
                                outcome = BpOutcome.NONE
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = pregnant, onCheckedChange = null)
                        Text(
                            hcString(LocR.string.sk_calc_pregnant),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 10.dp, top = 12.dp, bottom = 12.dp)
                        )
                    }
                    val seen = "BP $upper/$lower"
                    SakhiButton(
                        text = hcString(LocR.string.sk_calc_check),
                        onClick = {
                            val facts = bloodPressureFacts(
                                upper.toIntOrNull() ?: 0,
                                lower.toIntOrNull() ?: 0,
                                pregnant
                            )
                            if (facts == null) {
                                outcome = BpOutcome.INVALID
                            } else {
                                scope.launch {
                                    val check = safetyEngine.evaluatePreInference(AssistantQuery(facts, "en"))
                                    if (check is SafetyPreCheckResult.EmergencyEscalation) {
                                        onDanger(seen, check.dangerSigns.first())
                                    } else {
                                        outcome = BpOutcome.NO_RULE
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    when (outcome) {
                        BpOutcome.NONE -> Unit
                        BpOutcome.INVALID -> Text(
                            hcString(LocR.string.sk_calc_bad_bp),
                            style = MaterialTheme.typography.titleSmall,
                            color = HcColors.Warning
                        )
                        BpOutcome.NO_RULE -> Text(
                            hcString(LocR.string.sk_calc_no_rule),
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                }
            }
        }
    }

    if (picking) {
        val state = rememberDatePickerState(initialSelectedDateMillis = lastPeriod.takeIf { it >= 0 })
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { lastPeriod = it }
                        picking = false
                    }
                ) { Text(hcString(LocR.string.sk_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { picking = false }) { Text(hcString(LocR.string.sk_cancel)) }
            }
        ) {
            DatePicker(state = state)
        }
    }
}

@Composable
private fun PregnancyResult(lastPeriod: Long) {
    // The picker gives midnight UTC, so "today" is the phone's local date expressed the same way.
    val now = System.currentTimeMillis()
    val result = pregnancyFromLastPeriod(lastPeriod, now + TimeZone.getDefault().getOffset(now))
    if (result == null) {
        Text(
            hcString(LocR.string.sk_calc_bad_date),
            style = MaterialTheme.typography.titleSmall,
            color = HcColors.Warning
        )
        return
    }
    Text(
        if (result.days == 1) {
            hcString(LocR.string.sk_calc_week_one_day, result.weeks)
        } else {
            hcString(LocR.string.sk_calc_week, result.weeks, result.days)
        },
        style = MaterialTheme.typography.headlineMedium,
        color = HcColors.Primary
    )
    Text(
        hcString(LocR.string.sk_calc_due, formatDate(result.dueDateMillis)),
        style = MaterialTheme.typography.titleMedium
    )
    val window = result.checkUp
    Text(
        when {
            window == null -> hcString(LocR.string.sk_calc_anc_none)
            result.checkUpIsNow -> hcString(LocR.string.sk_calc_anc_now, window.first, window.last)
            else -> hcString(LocR.string.sk_calc_next_anc, window.first, window.last)
        },
        style = MaterialTheme.typography.bodyLarge
    )
    Text(hcString(LocR.string.sk_calc_source), style = MaterialTheme.typography.labelSmall)
}

@Composable
private fun NumberField(value: String, label: String, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { text -> onChange(text.filter { it.isDigit() }.take(3)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier
    )
}

private fun formatDate(millis: Long): String =
    SimpleDateFormat("dd/MM/yyyy", Locale.ENGLISH)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }
        .format(Date(millis))
