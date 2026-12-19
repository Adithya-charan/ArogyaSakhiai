package com.hc05.companion.ui.sakhi

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.designsystem.SakhiIcons
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString
import com.hc05.companion.core.model.ConnectivityState
import com.hc05.companion.core.model.VisitPriority
import com.hc05.companion.ui.viewmodel.HomeUiState

/** Screen 3: the big mic, the Emergency button and three shortcuts. */
@Composable
fun SakhiHomeScreen(
    state: HomeUiState,
    onAsk: () -> Unit,
    onEmergency: () -> Unit,
    onVisits: () -> Unit,
    onLearn: () -> Unit,
    onOutbox: () -> Unit,
    onProfile: () -> Unit,
    onCalculators: () -> Unit
) {
    val firstName = state.worker?.name?.trim()?.substringBefore(' ').orEmpty()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(HcColors.Background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = ScreenPadding, end = ScreenPadding, top = 12.dp, bottom = SakhiButtonClearance),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    hcString(LocR.string.sk_greeting, firstName),
                    style = MaterialTheme.typography.headlineSmall
                )
                Spacer(Modifier.height(6.dp))
                ConnectivityChip(state.connectivityState)
            }
            Spacer(Modifier.width(8.dp))
            SakhiIconButton(SakhiIcons.Person, hcString(LocR.string.sk_profile_cd), onProfile)
        }

        MicButton(onAsk)
        Text(hcString(LocR.string.sk_tap_ask), style = MaterialTheme.typography.titleLarge)

        SakhiButton(
            text = hcString(LocR.string.sk_emergency),
            onClick = onEmergency,
            style = SakhiButtonStyle.Danger,
            icon = SakhiIcons.Warning,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HomeTile(SakhiIcons.House, hcString(LocR.string.sk_nav_visits), state.remainingCount, onVisits, Modifier.weight(1f))
            HomeTile(SakhiIcons.Cap, hcString(LocR.string.sk_nav_learn), 0, onLearn, Modifier.weight(1f))
            HomeTile(SakhiIcons.Envelope, hcString(LocR.string.sk_outbox), state.queuedSmsCount, onOutbox, Modifier.weight(1f))
        }

        SakhiButton(
            text = hcString(LocR.string.sk_calc_title),
            onClick = onCalculators,
            style = SakhiButtonStyle.Secondary,
            icon = SakhiIcons.Gauge,
            modifier = Modifier.fillMaxWidth()
        )

        val first = state.prioritisedVisits.firstOrNull()
        if (first != null) {
            val urgent = first.priority == VisitPriority.URGENT
            val tone = if (urgent) HcColors.Urgent else HcColors.Primary
            SakhiCard(
                modifier = Modifier.fillMaxWidth(),
                color = if (urgent) HcColors.UrgentContainer else HcColors.PrimaryContainer,
                border = if (urgent) HcColors.UrgentBorder else HcColors.PrimaryBorder,
                onClick = onVisits
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(SakhiIcons.Person, contentDescription = null, tint = tone, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            hcString(LocR.string.sk_first, first.memberName),
                            style = MaterialTheme.typography.titleMedium,
                            color = tone
                        )
                        Text(
                            hcString(if (urgent) LocR.string.sk_urgent else LocR.string.sk_due_today) +
                                " · " + first.reasonSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = HcColors.TextPrimary
                        )
                    }
                    Icon(SakhiIcons.Next, contentDescription = null, tint = tone, modifier = Modifier.size(20.dp))
                }
            }
        } else if (!state.isLoading) {
            SakhiChip(
                hcString(LocR.string.sk_all_done),
                SakhiIcons.Check,
                HcColors.Success,
                HcColors.SuccessContainer
            )
        }
    }
}

@Composable
internal fun ConnectivityChip(connectivity: ConnectivityState) {
    when (connectivity) {
        ConnectivityState.OFFLINE -> SakhiChip(
            hcString(LocR.string.sk_offline),
            SakhiIcons.WifiOff,
            HcColors.TextSecondary,
            HcColors.SurfaceMuted
        )
        ConnectivityState.LIMITED -> SakhiChip(
            hcString(LocR.string.sk_2g),
            SakhiIcons.Check,
            HcColors.Success,
            HcColors.SuccessContainer
        )
        ConnectivityState.ONLINE_LOCAL_FIRST -> SakhiChip(
            hcString(LocR.string.sk_online),
            SakhiIcons.Check,
            HcColors.Success,
            HcColors.SuccessContainer
        )
    }
}

@Composable
private fun MicButton(onClick: () -> Unit) {
    val ripple = rememberLoop(1500)
    val color = HcColors.Primary
    val label = hcString(LocR.string.sk_tap_ask)
    Box(Modifier.size(200.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val p = ripple.value
            drawCircle(color.copy(alpha = 0.14f), radius = size.minDimension / 2f * 0.9f)
            drawCircle(
                color.copy(alpha = 0.22f * (1f - p)),
                radius = size.minDimension / 2f * (0.8f + 0.2f * p)
            )
        }
        Box(
            modifier = Modifier
                .size(160.dp)
                .clip(CircleShape)
                .background(color)
                .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(SakhiIcons.Mic, contentDescription = label, tint = HcColors.OnPrimary, modifier = Modifier.size(64.dp))
        }
    }
}

@Composable
private fun HomeTile(
    icon: ImageVector,
    label: String,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Each label is one word, so it shrinks to fit its tile instead of breaking in the middle.
    var shrink by remember(label, LocalDensity.current.fontScale) { mutableFloatStateOf(1f) }
    val style = MaterialTheme.typography.labelLarge
    SakhiCard(modifier = modifier.fillMaxHeight().heightIn(min = 104.dp), onClick = onClick, padding = 6.dp) {
        Spacer(Modifier.height(4.dp))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, tint = HcColors.Primary, modifier = Modifier.size(34.dp))
            Spacer(Modifier.height(6.dp))
            Text(
                label,
                style = style.copy(fontSize = style.fontSize * shrink),
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                onTextLayout = { if (it.didOverflowWidth && shrink > 0.6f) shrink -= 0.05f }
            )
            if (count > 0) {
                Text(count.toString(), style = MaterialTheme.typography.titleLarge, color = HcColors.Primary)
            }
        }
    }
}
