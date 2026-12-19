package com.hc05.companion.ui.sakhi

import android.app.Activity
import android.view.Window
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.designsystem.HcRadius
import com.hc05.companion.core.designsystem.LocalHcReducedMotion
import com.hc05.companion.core.designsystem.SakhiIcons
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString

/** Screen side padding from DESIGN.md section 6. */
internal val ScreenPadding = 20.dp

/** Room under the last item of a tab so the round Sakhi button never covers it. */
internal val SakhiButtonClearance = 88.dp

/** Fixed colours for the two full-bleed screens; they look the same in light and dark. */
internal val DangerRed = Color(0xFFB42318)
internal val ListeningGreen = Color(0xFF04342C)
internal val BrandGreen = Color(0xFF0F6E56)
internal val InkDark = Color(0xFF1E2925)

internal enum class SakhiButtonStyle { Main, Danger, Secondary, OnRed, Dark, Caution, Message }

@Composable
internal fun SakhiButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: SakhiButtonStyle = SakhiButtonStyle.Main,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val container = when (style) {
        SakhiButtonStyle.Main -> HcColors.Primary
        SakhiButtonStyle.Danger -> HcColors.Urgent
        SakhiButtonStyle.Secondary -> HcColors.Surface
        SakhiButtonStyle.OnRed -> Color.White
        SakhiButtonStyle.Dark -> InkDark
        SakhiButtonStyle.Caution -> HcColors.Warning
        SakhiButtonStyle.Message -> HcColors.Message
    }
    val content = when (style) {
        SakhiButtonStyle.Secondary -> HcColors.TextPrimary
        SakhiButtonStyle.OnRed -> DangerRed
        SakhiButtonStyle.Dark -> Color.White
        else -> HcColors.OnPrimary
    }
    val minHeight = if (style == SakhiButtonStyle.Danger || style == SakhiButtonStyle.OnRed) 68.dp else 60.dp
    val shape = RoundedCornerShape(HcRadius.md)
    Row(
        modifier = modifier
            .heightIn(min = minHeight)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(shape)
            .background(container)
            .then(
                if (style == SakhiButtonStyle.Secondary) Modifier.border(1.dp, HcColors.Border, shape)
                else Modifier
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = MaterialTheme.typography.titleLarge, color = content, textAlign = TextAlign.Center)
    }
}

/** 48 x 48 icon button with a screen-reader label. */
@Composable
internal fun SakhiIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = HcColors.TextPrimary,
    container: Color = HcColors.Surface,
    border: Color = HcColors.Border,
    size: Dp = 48.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(container)
            .border(1.dp, border, CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(size / 2))
    }
}

/** Bordered card with no shadow. */
@Composable
internal fun SakhiCard(
    modifier: Modifier = Modifier,
    color: Color = HcColors.Surface,
    border: Color = HcColors.Border,
    onClick: (() -> Unit)? = null,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(HcRadius.lg)
    Column(
        modifier = modifier
            .clip(shape)
            .background(color)
            .border(1.dp, border, shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(padding),
        content = content
    )
}

/** Status is always icon + word, never colour alone. */
@Composable
internal fun SakhiChip(
    text: String,
    icon: ImageVector,
    color: Color,
    container: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(HcRadius.pill))
            .background(container)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
internal fun SakhiTopBar(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "",
    tint: Color = HcColors.TextPrimary,
    trailing: @Composable () -> Unit = {}
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SakhiIconButton(SakhiIcons.Back, hcString(LocR.string.sk_back), onBack)
        Text(title, style = MaterialTheme.typography.titleLarge, color = tint, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** A gentle 0..1 loop for rings and glows; stays at 0 when the phone asks for reduced motion. */
@Composable
internal fun rememberLoop(durationMillis: Int, reverse: Boolean = false): State<Float> {
    if (LocalHcReducedMotion.current) return remember { mutableFloatStateOf(0f) }
    val transition = rememberInfiniteTransition(label = "sakhi_loop")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis, easing = LinearEasing),
            repeatMode = if (reverse) RepeatMode.Reverse else RepeatMode.Restart
        ),
        label = "sakhi_loop_value"
    )
}

/** Counts dark screens, because two can overlap for a moment while one replaces the other. */
private object DarkScreens {
    var status = 0
    var navigation = 0
    var lightStatusBefore = true
    var lightNavigationBefore = true
}

/** Re-applying the bar style resets the icons, so a dark screen on show asks for light ones again. */
internal fun keepDarkScreenIcons(window: Window, lightOtherwise: Boolean) {
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    if (DarkScreens.status > 0) {
        DarkScreens.lightStatusBefore = lightOtherwise
        controller.isAppearanceLightStatusBars = false
    }
    if (DarkScreens.navigation > 0) {
        DarkScreens.lightNavigationBefore = lightOtherwise
        controller.isAppearanceLightNavigationBars = false
    }
}

/**
 * Light system-bar icons while a dark full-bleed screen is showing. [navigationToo] is for screens
 * with no app bottom bar, where the dark colour also runs behind the navigation buttons.
 */
@Composable
internal fun LightStatusBarIcons(navigationToo: Boolean = false) {
    val view = LocalView.current
    DisposableEffect(view, navigationToo) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (controller != null) {
            if (DarkScreens.status++ == 0) {
                DarkScreens.lightStatusBefore = controller.isAppearanceLightStatusBars
            }
            controller.isAppearanceLightStatusBars = false
            if (navigationToo) {
                if (DarkScreens.navigation++ == 0) {
                    DarkScreens.lightNavigationBefore = controller.isAppearanceLightNavigationBars
                }
                controller.isAppearanceLightNavigationBars = false
            }
        }
        onDispose {
            if (controller != null) {
                if (--DarkScreens.status == 0) {
                    controller.isAppearanceLightStatusBars = DarkScreens.lightStatusBefore
                }
                if (navigationToo && --DarkScreens.navigation == 0) {
                    controller.isAppearanceLightNavigationBars = DarkScreens.lightNavigationBefore
                }
            }
        }
    }
}
