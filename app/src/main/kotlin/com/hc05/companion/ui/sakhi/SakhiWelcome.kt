package com.hc05.companion.ui.sakhi

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.designsystem.LocalHcReducedMotion
import com.hc05.companion.core.designsystem.SakhiIcons
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString
import com.hc05.companion.core.model.AppLanguage
import kotlinx.coroutines.delay

/** Screen 1. With [onStart] null it is the short cold-launch splash. */
@Composable
fun SakhiSplash(onStart: (() -> Unit)?, modifier: Modifier = Modifier) {
    LightStatusBarIcons(navigationToo = true)
    val ripple = rememberLoop(1500)
    val beat = rememberLoop(700, reverse = true)
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BrandGreen)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(ScreenPadding),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val progress = ripple.value
                listOf(progress, (progress + 0.5f) % 1f).forEach { p ->
                    drawCircle(
                        color = Color.White.copy(alpha = 0.35f * (1f - p)),
                        radius = size.minDimension / 2f * (0.5f + 0.5f * p),
                        style = Stroke(width = 3.dp.toPx())
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(112.dp)
                    .graphicsLayer {
                        val scale = 1f + 0.05f * beat.value
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(RoundedCornerShape(30.dp))
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Icon(SakhiIcons.HeartPulse, contentDescription = null, tint = BrandGreen, modifier = Modifier.size(68.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(hcString(LocR.string.app_name), style = MaterialTheme.typography.headlineLarge, color = Color.White)
        Spacer(Modifier.height(6.dp))
        Text(
            hcString(LocR.string.sk_splash_friend),
            style = MaterialTheme.typography.bodyLarge,
            color = Color.White,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) { index ->
                Box(
                    Modifier
                        .size(9.dp)
                        .graphicsLayer {
                            alpha = 0.4f + 0.6f * if (((ripple.value * 3).toInt() % 3) == index) 1f else 0f
                        }
                        .background(Color.White, CircleShape)
                )
            }
        }
        Spacer(Modifier.weight(1f))
        SakhiChip(
            text = hcString(LocR.string.sk_splash_offline),
            icon = SakhiIcons.WifiOff,
            color = Color.White,
            container = Color.White.copy(alpha = 0.16f)
        )
        Spacer(Modifier.height(16.dp))
        if (onStart != null) {
            SakhiButton(
                text = hcString(LocR.string.sk_start),
                onClick = onStart,
                style = SakhiButtonStyle.Secondary,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            Spacer(Modifier.height(60.dp))
        }
    }
}

/** First run: splash, then language (screens 1 and 2). */
@Composable
fun SakhiWelcomeFlow(
    onSelectLanguage: (AppLanguage) -> Unit,
    onComplete: () -> Unit
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    if (step == 0) {
        SakhiSplash(onStart = { step = 1 })
    } else {
        LanguagePick(
            onPick = {
                onSelectLanguage(it)
                onComplete()
            }
        )
    }
}

@Composable
private fun LanguagePick(onPick: (AppLanguage) -> Unit) {
    val reducedMotion = LocalHcReducedMotion.current
    val choices = remember {
        listOf(
            Triple(AppLanguage.ENGLISH, "A", Color(0xFF8A5300)),
            Triple(AppLanguage.HINDI, "अ", Color(0xFF3C3489)),
            Triple(AppLanguage.TELUGU, "అ", Color(0xFF0F6E56))
        )
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(HcColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(ScreenPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(32.dp))
        Icon(SakhiIcons.Translate, contentDescription = null, tint = HcColors.Primary, modifier = Modifier.size(52.dp))
        Text(hcString(LocR.string.sk_lang_title), style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(12.dp))
        choices.forEachIndexed { index, (language, letter, color) ->
            val slide = remember { Animatable(if (reducedMotion) 0f else 1f) }
            LaunchedEffect(Unit) {
                delay(index * 120L)
                slide.animateTo(0f, tween(300))
            }
            SakhiCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        translationY = slide.value * 80f
                        alpha = 1f - slide.value
                    },
                onClick = { onPick(language) }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(60.dp).clip(RoundedCornerShape(16.dp)).background(color),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(letter, style = MaterialTheme.typography.headlineMedium, color = Color.White)
                    }
                    Spacer(Modifier.width(16.dp))
                    Text(language.nativeName, style = MaterialTheme.typography.headlineSmall)
                }
            }
        }
        Text(
            hcString(LocR.string.sk_lang_note),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
    }
}
