package com.hc05.companion.ui.sakhi

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.hc05.companion.core.designsystem.LocalHcReducedMotion
import com.hc05.companion.core.designsystem.SakhiIcons
import com.hc05.companion.core.localization.LocalAppLanguage
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString
import kotlinx.coroutines.delay

private val Mint = Color(0xFF7FE0BD)

/** Screen 6: voice first, typing always possible. */
@Composable
fun SakhiAskScreen(
    isProcessing: Boolean,
    onSubmit: (String) -> Unit,
    onCancel: () -> Unit
) {
    LightStatusBarIcons()
    val context = LocalContext.current
    val language = LocalAppLanguage.current
    val speech = remember(context) { OfflineSpeech(context) }
    var listening by remember { mutableStateOf(false) }
    var transcribing by remember { mutableStateOf(false) }
    var heard by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<VoiceProblem?>(null) }
    var level by remember { mutableFloatStateOf(0f) }
    var typed by rememberSaveable { mutableStateOf("") }

    // Leaving the screen or the app closes the microphone.
    LifecycleResumeEffect(speech) {
        onPauseOrDispose {
            speech.stop()
            listening = false
            transcribing = false
            level = 0f
        }
    }

    fun submit(text: String) {
        if (text.isBlank() || isProcessing) return
        typed = ""
        onSubmit(text.trim())
    }

    fun startListening() {
        heard = ""
        problem = null
        transcribing = false
        listening = true
        speech.start(
            languageCode = language.code,
            onPartial = { if (it.isNotBlank()) heard = it },
            onFinal = {
                listening = false
                transcribing = false
                level = 0f
                if (it.isBlank()) {
                    problem = VoiceProblem.NOT_HEARD
                } else {
                    heard = it
                    submit(it)
                }
            },
            onLevel = { level = it },
            onProcessing = {
                listening = false
                transcribing = true
                level = 0f
            },
            onError = { code ->
                listening = false
                transcribing = false
                level = 0f
                problem = VoiceProblem.of(code)
            }
        )
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startListening() else problem = VoiceProblem.MIC_DENIED
    }

    fun toggleMic() {
        when {
            isProcessing -> onCancel()
            listening -> if (!speech.finish()) {
                speech.stop()
                listening = false
                level = 0f
                if (heard.isNotBlank()) submit(heard)
            }
            !speech.isAvailable -> problem = VoiceProblem.OTHER
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED -> startListening()
            else -> permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Hear -> Safe? -> Book -> Answer light up in order while a question is being worked on.
    var stage by remember { mutableIntStateOf(0) }
    val reducedMotion = LocalHcReducedMotion.current
    LaunchedEffect(isProcessing, listening) {
        if (isProcessing) {
            for (next in 2..4) {
                stage = next
                if (!reducedMotion) delay(180)
            }
        } else {
            stage = if (listening) 1 else 0
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(ListeningGreen).statusBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(ScreenPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SakhiChip(
                hcString(LocR.string.sk_lang_offline, language.nativeName),
                SakhiIcons.WifiOff,
                Color.White,
                Color.White.copy(alpha = 0.14f)
            )
            Text(
                hcString(
                    when {
                        listening -> LocR.string.sk_listening
                        transcribing -> LocR.string.vn_thinking
                        isProcessing -> LocR.string.sk_checking
                        else -> LocR.string.sk_tap_mic
                    }
                ),
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White,
                textAlign = TextAlign.Center,
                // TalkBack reads the new state out when it changes.
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            SoundBars(level = level, active = listening)
            val message = when (problem) {
                VoiceProblem.MIC_DENIED -> hcString(LocR.string.vn_mic_denied)
                VoiceProblem.MIC_DID_NOT_OPEN -> hcString(LocR.string.sk_mic_did_not_open)
                VoiceProblem.LANGUAGE_NOT_ON_PHONE -> hcString(LocR.string.sk_voice_language_missing, language.nativeName)
                VoiceProblem.OTHER -> hcString(LocR.string.sk_voice_unavailable)
                VoiceProblem.NOT_HEARD -> hcString(LocR.string.sk_not_heard)
                null -> heard
            }
            if (message.isNotBlank()) {
                Text(
                    message,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            if (problem == VoiceProblem.MIC_DENIED) {
                // After a second refusal Android stops showing its own dialog, so the way back is settings.
                SakhiButton(
                    text = hcString(LocR.string.sk_open_phone_settings),
                    onClick = {
                        context.startActivitySafely(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        )
                    },
                    style = SakhiButtonStyle.Secondary,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StepTile(SakhiIcons.Mic, hcString(LocR.string.sk_step_hear), stage >= 1, Modifier.weight(1f))
                StepTile(SakhiIcons.Shield, hcString(LocR.string.sk_step_safe), stage >= 2, Modifier.weight(1f))
                StepTile(SakhiIcons.Book, hcString(LocR.string.sk_step_book), stage >= 3, Modifier.weight(1f))
                StepTile(SakhiIcons.Check, hcString(LocR.string.sk_step_answer), stage >= 4, Modifier.weight(1f))
            }
            OutlinedTextField(
                value = typed,
                onValueChange = { typed = it.take(300) },
                // The theme's text styles carry a dark colour that would override the field's colours.
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White),
                placeholder = {
                    Text(hcString(LocR.string.sk_type_hint), color = Color.White.copy(alpha = 0.75f))
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit(typed) }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.5f),
                    cursorColor = Color.White,
                    focusedPlaceholderColor = Color.White.copy(alpha = 0.75f),
                    unfocusedPlaceholderColor = Color.White.copy(alpha = 0.75f)
                ),
                modifier = Modifier.fillMaxWidth()
            )
            if (typed.isNotBlank()) {
                SakhiButton(
                    text = hcString(LocR.string.sk_ask_action),
                    onClick = { submit(typed) },
                    style = SakhiButtonStyle.Secondary,
                    enabled = !isProcessing,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                listOf(LocR.string.sk_ex_vaccine, LocR.string.sk_ex_ors, LocR.string.sk_ex_anc).forEach { id ->
                    val example = hcString(id)
                    Text(
                        example,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable(role = Role.Button) { submit(example) }
                            .heightIn(min = 48.dp)
                            .padding(14.dp)
                    )
                }
            }
        }
        val showStop = listening || isProcessing
        val label = hcString(if (showStop) LocR.string.sk_stop else LocR.string.sk_tap_ask)
        Box(
            modifier = Modifier
                .padding(bottom = 16.dp)
                .size(76.dp)
                .clip(CircleShape)
                .background(Color.White)
                .clickable(role = Role.Button, onClickLabel = label) { toggleMic() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (showStop) SakhiIcons.Stop else SakhiIcons.Mic,
                contentDescription = label,
                tint = ListeningGreen,
                modifier = Modifier.size(36.dp)
            )
        }
    }
}

@Composable
private fun SoundBars(level: Float, active: Boolean) {
    // The animation only exists while the microphone is open, so an idle screen costs nothing.
    val wave = if (active) rememberLoop(900) else remember { mutableFloatStateOf(0f) }
    Canvas(Modifier.width(220.dp).height(64.dp)) {
        val slot = size.width / 12f
        repeat(12) { index ->
            val swing = kotlin.math.abs(kotlin.math.sin((wave.value + index / 12f) * 2f * Math.PI.toFloat()))
            val fraction = if (active) 0.15f + 0.85f * swing * (0.25f + 0.75f * level) else 0.12f
            val barHeight = size.height * fraction
            drawRoundRect(
                color = Mint,
                topLeft = Offset(index * slot + slot * 0.25f, (size.height - barHeight) / 2f),
                size = Size(slot * 0.5f, barHeight),
                cornerRadius = CornerRadius(slot * 0.25f)
            )
        }
    }
}

@Composable
private fun StepTile(
    icon: ImageVector,
    label: String,
    lit: Boolean,
    modifier: Modifier = Modifier
) {
    val content = if (lit) ListeningGreen else Color.White
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (lit) Mint else Color.White.copy(alpha = 0.10f))
            .padding(vertical = 10.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = content, textAlign = TextAlign.Center)
    }
}
