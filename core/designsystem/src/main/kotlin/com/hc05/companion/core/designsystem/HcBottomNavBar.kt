package com.hc05.companion.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class HcBottomNavItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector
)

@Composable
fun HcBottomNavBar(
    items: List<HcBottomNavItem>,
    selectedRoute: String,
    onItemSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return

    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalHcReducedMotion.current
    val density = LocalDensity.current
    val selectedIndex = items.indexOfFirst { it.route == selectedRoute }.coerceAtLeast(0)

    val pillWidthDp = 56.dp
    val pillWidthPx = remember(density) { with(density) { pillWidthDp.toPx() } }
    var rowWidthPx by remember { mutableIntStateOf(0) }

    val indicatorX = remember { Animatable(0f) }
    var hasSnappedInitial by remember { mutableIntStateOf(-1) }

    LaunchedEffect(selectedIndex, rowWidthPx, items.size, reducedMotion) {
        if (rowWidthPx <= 0) return@LaunchedEffect
        val slotWidth = rowWidthPx.toFloat() / items.size.toFloat()
        val targetX = (slotWidth * selectedIndex) + ((slotWidth - pillWidthPx) * 0.5f)
        if (hasSnappedInitial == -1 || reducedMotion) {
            indicatorX.snapTo(targetX)
            hasSnappedInitial = selectedIndex
        } else {
            indicatorX.animateTo(
                targetValue = targetX,
                animationSpec = HcMotion.componentSpec(false)
            )
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = HcColors.Surface,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp
    ) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            HcHairlineDivider()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp)
                    .onSizeChanged { size ->
                        if (size.width != rowWidthPx) {
                            rowWidthPx = size.width
                        }
                    }
            ) {
                // Single GPU-translated active pill indicator (zero Measure/Layout recalculations per frame)
                if (rowWidthPx > 0) {
                    Box(
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .graphicsLayer { translationX = indicatorX.value }
                            .width(pillWidthDp)
                            .height(30.dp)
                            .background(HcColors.PrimaryContainer, RoundedCornerShape(HcRadius.pill))
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 62.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items.forEach { item ->
                        val selected = item.route == selectedRoute
                        val contentColor by animateColorAsState(
                            targetValue = if (selected) HcColors.PrimaryDark else HcColors.TextTertiary,
                            animationSpec = HcMotion.selectionSpec(reducedMotion),
                            label = "hc_nav_content_${item.route}"
                        )
                        val interactionSource = remember(item.route) { MutableInteractionSource() }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp)
                                .hcPressScale(interactionSource, pressedScale = 0.95f)
                                .clip(RoundedCornerShape(HcRadius.md))
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = hcRipple(bounded = true),
                                    role = Role.Tab,
                                    onClick = {
                                        if (!selected) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onItemSelected(item.route)
                                        }
                                    }
                                )
                                .padding(horizontal = 2.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(pillWidthDp)
                                    .height(30.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (selected) item.selectedIcon else item.icon,
                                    contentDescription = item.label,
                                    tint = contentColor,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = contentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
