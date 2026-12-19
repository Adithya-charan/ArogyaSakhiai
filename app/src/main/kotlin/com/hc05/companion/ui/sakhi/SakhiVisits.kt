package com.hc05.companion.ui.sakhi

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import com.hc05.companion.core.ai.runtime.voice.VaaniFilter
import com.hc05.companion.core.designsystem.HcFilterChip
import com.hc05.companion.core.model.HouseholdMember
import com.hc05.companion.core.model.localEpochDay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.hc05.companion.ui.vaani.nameRes
import com.hc05.companion.ui.vaani.toVaani
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.designsystem.HcModalBottomSheet
import com.hc05.companion.core.designsystem.SakhiIcons
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString
import com.hc05.companion.core.model.Household
import com.hc05.companion.core.model.VisitPriority
import com.hc05.companion.core.model.VisitStatus
import com.hc05.companion.core.model.VisitTask
import com.hc05.companion.core.model.VisitType
import com.hc05.companion.ui.screens.RecordVisitSheet
import com.hc05.companion.ui.viewmodel.VisitsUiState

internal enum class DueTone { URGENT, OVERDUE, DUE_TODAY, UPCOMING }

internal fun VisitTask.isDone(): Boolean =
    status == VisitStatus.COMPLETED || status == VisitStatus.REFERRED

/** The short date stored with a rescheduled visit, in the same English as the other labels. */
internal fun dueDateLabel(millis: Long): String = SimpleDateFormat("d MMM", Locale.ENGLISH).format(Date(millis))

/** A chosen due day decides; the older visits only carry a label. */
internal fun VisitTask.isOverdue(): Boolean = dueEpochDay?.let { it < localEpochDay() }
    ?: (scheduledDateLabel.contains("overdue", ignoreCase = true) ||
        scheduledDateLabel.contains("yesterday", ignoreCase = true))

internal fun VisitTask.isUpcoming(): Boolean = dueEpochDay?.let { it > localEpochDay() } ?: false

internal fun VisitTask.tone(): DueTone = when {
    isUpcoming() -> DueTone.UPCOMING
    priority == VisitPriority.URGENT -> DueTone.URGENT
    isOverdue() -> DueTone.OVERDUE
    else -> DueTone.DUE_TODAY
}

/** The order this screen lists visits in; "the second one" said to Sakhi means this order. */
internal fun visitScreenOrder(visits: List<VisitTask>): List<VisitTask> = visits.sortedWith(
    compareBy<VisitTask> { it.isDone() }
        .thenBy { it.tone().ordinal }
        .thenBy { it.dueOrder }
)

private fun VisitType.icon(): ImageVector = when (this) {
    VisitType.ANC_CHECKUP -> SakhiIcons.Pregnant
    VisitType.HBNC_NEWBORN -> SakhiIcons.Baby
    VisitType.IMMUNISATION -> SakhiIcons.Syringe
    VisitType.GENERAL_FOLLOWUP -> SakhiIcons.Stethoscope
    VisitType.NUTRITION_CHECK -> SakhiIcons.Heart
    VisitType.POSTNATAL_CARE -> SakhiIcons.HeartPulse
}

private val TODAY_FILTERS = listOf(
    VaaniFilter.ALL, VaaniFilter.PREGNANCY, VaaniFilter.NEWBORN, VaaniFilter.IMMUNISATION,
    VaaniFilter.HYPERTENSION, VaaniFilter.DIABETES, VaaniFilter.OVERDUE
)

/** Screen 9: today's visits, most urgent first. */
@Composable
fun SakhiTodayScreen(
    state: VisitsUiState,
    members: List<HouseholdMember>,
    filter: VaaniFilter,
    onFilter: (VaaniFilter) -> Unit,
    onRecord: (visitId: String, status: VisitStatus, bp: String, tempC: String, notes: String) -> Unit,
    onReschedule: (visitId: String, daysAhead: Int, reason: String) -> Unit,
    onOpenCare: () -> Unit
) {
    var editing by remember { mutableStateOf<VisitTask?>(null) }
    val ordered = remember(state.visits) { visitScreenOrder(state.visits) }
    val shown = remember(ordered, members, filter) {
        val byFamily = members.groupBy { it.householdId }
        ordered.filter { it.toVaani(byFamily[it.householdId].orEmpty()).matches(filter) }
    }
    // Visits moved to a later day do not count against today.
    val today = ordered.filterNot { !it.isDone() && it.isUpcoming() }
    val done = today.count { it.isDone() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(HcColors.Background).statusBarsPadding(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = ScreenPadding, top = ScreenPadding, end = ScreenPadding, bottom = SakhiButtonClearance
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(hcString(LocR.string.sk_today), style = MaterialTheme.typography.headlineLarge)
                    Text(hcString(LocR.string.sk_today_sub), style = MaterialTheme.typography.bodyMedium)
                }
                ProgressRing(done = done, total = today.size)
            }
        }
        if (!state.isLoading && done == today.size) {
            item {
                SakhiCard(
                    modifier = Modifier.fillMaxWidth(),
                    color = HcColors.SuccessContainer,
                    border = HcColors.Success
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(SakhiIcons.Check, null, tint = HcColors.Success, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(hcString(LocR.string.sk_all_done), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        item {
            val chips = TODAY_FILTERS + listOfNotNull(filter.takeIf { it !in TODAY_FILTERS })
            val chipState = rememberLazyListState()
            // A filter chosen by voice may be off-screen.
            LaunchedEffect(filter) { chipState.animateScrollToItem(chips.indexOf(filter).coerceAtLeast(0)) }
            LazyRow(state = chipState, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(chips) { choice ->
                    HcFilterChip(
                        label = hcString(choice.nameRes),
                        selected = filter == choice,
                        onClick = { onFilter(choice) }
                    )
                }
            }
        }
        if (!state.isLoading && shown.isEmpty() && filter != VaaniFilter.ALL) {
            item { Text(hcString(LocR.string.vn_no_visits_filter), style = MaterialTheme.typography.bodyLarge) }
        }
        items(shown, key = { it.id }) { visit ->
            VisitCard(
                visit = visit,
                onOpen = { editing = visit },
                onToggle = {
                    val next = if (visit.isDone()) VisitStatus.PENDING else VisitStatus.COMPLETED
                    onRecord(visit.id, next, visit.recordedBp, visit.recordedTempC, visit.clinicalNotes)
                }
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToneChip(DueTone.URGENT)
                ToneChip(DueTone.OVERDUE)
                ToneChip(DueTone.DUE_TODAY)
            }
        }
        item {
            SakhiButton(
                text = hcString(LocR.string.sk_care),
                onClick = onOpenCare,
                style = SakhiButtonStyle.Secondary,
                icon = SakhiIcons.Clock,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    editing?.let { visit ->
        RecordVisitSheet(
            visit = visit,
            onDismiss = { editing = null },
            onSave = { status, bp, tempC, notes ->
                onRecord(visit.id, status, bp, tempC, notes)
                editing = null
            },
            onReschedule = { daysAhead, reason ->
                onReschedule(visit.id, daysAhead, reason)
                editing = null
            }
        )
    }
}

@Composable
private fun ToneChip(tone: DueTone) {
    when (tone) {
        DueTone.URGENT -> SakhiChip(
            hcString(LocR.string.sk_urgent),
            SakhiIcons.Warning,
            HcColors.Urgent,
            HcColors.UrgentContainer
        )
        DueTone.OVERDUE -> SakhiChip(
            hcString(LocR.string.sk_overdue),
            SakhiIcons.Clock,
            HcColors.Warning,
            HcColors.WarningContainer
        )
        // Upcoming visits show their date on the card instead of a legend chip.
        DueTone.UPCOMING -> Unit
        DueTone.DUE_TODAY -> SakhiChip(
            hcString(LocR.string.sk_due_today),
            SakhiIcons.Clock,
            HcColors.Success,
            HcColors.SuccessContainer
        )
    }
}

@Composable
private fun VisitCard(visit: VisitTask, onOpen: () -> Unit, onToggle: () -> Unit) {
    val done = visit.isDone()
    val tone = visit.tone()
    val color: Color = when {
        done -> HcColors.Success
        tone == DueTone.URGENT -> HcColors.Urgent
        tone == DueTone.OVERDUE -> HcColors.Warning
        else -> HcColors.Primary
    }
    SakhiCard(
        modifier = Modifier.fillMaxWidth(),
        border = if (!done && tone == DueTone.URGENT) HcColors.UrgentBorder else HcColors.Border,
        onClick = onOpen,
        padding = 12.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(color.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(visit.visitType.icon(), null, tint = color, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(visit.memberName, style = MaterialTheme.typography.titleMedium)
                val word = if (!done && tone == DueTone.UPCOMING) {
                    visit.scheduledDateLabel
                } else {
                    hcString(
                        when {
                            done -> LocR.string.sk_done
                            tone == DueTone.URGENT -> LocR.string.sk_urgent
                            tone == DueTone.OVERDUE -> LocR.string.sk_overdue
                            else -> LocR.string.sk_due_today
                        }
                    )
                }
                Text("$word · ${visit.householdId}", style = MaterialTheme.typography.labelMedium, color = color)
                Text(visit.reasonSummary, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.width(8.dp))
            val toggleLabel = hcString(if (done) LocR.string.sk_mark_not_done else LocR.string.sk_mark_done)
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (done) HcColors.Success else HcColors.Surface)
                    .border(2.dp, if (done) HcColors.Success else HcColors.BorderStrong, CircleShape)
                    .clickable(role = Role.Checkbox, onClickLabel = toggleLabel, onClick = onToggle),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    SakhiIcons.Check,
                    contentDescription = toggleLabel,
                    tint = if (done) HcColors.OnPrimary else HcColors.TextSecondary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun ProgressRing(done: Int, total: Int) {
    val fraction by animateFloatAsState(
        targetValue = if (total == 0) 0f else done.toFloat() / total,
        animationSpec = tween(400),
        label = "visit_progress"
    )
    Ring(fraction = fraction, color = HcColors.Primary, size = 76.dp) {
        Text(hcString(LocR.string.sk_progress, done, total), style = MaterialTheme.typography.labelMedium)
    }
}

/** A ring gauge with a value in the middle; used for visit progress and phone health. */
@Composable
internal fun Ring(
    fraction: Float,
    color: Color,
    size: Dp,
    content: @Composable () -> Unit
) {
    val track = HcColors.Border
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round)
            val inset = stroke.width / 2f
            val arcSize = androidx.compose.ui.geometry.Size(this.size.width - stroke.width, this.size.height - stroke.width)
            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
            drawArc(track, -90f, 360f, useCenter = false, topLeft = topLeft, size = arcSize, style = stroke)
            if (fraction > 0f) {
                drawArc(
                    color,
                    -90f,
                    360f * fraction.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = stroke
                )
            }
        }
        content()
    }
}

/** Used by "Add to visit": which family is this question about? */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseholdPickSheet(
    households: List<Household>,
    onDismiss: () -> Unit,
    onPick: (Household) -> Unit
) {
    HcModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(hcString(LocR.string.sk_sms_for_whom), style = MaterialTheme.typography.headlineSmall)
            households.forEach { household ->
                SakhiCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onPick(household) },
                    padding = 12.dp
                ) {
                    Text("${household.headName} · ${household.id}", style = MaterialTheme.typography.bodyLarge)
                    Text(household.hamletOrWard, style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
