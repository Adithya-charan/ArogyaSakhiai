package com.hc05.companion.ui.vaani

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.designsystem.SakhiIcons
import com.hc05.companion.core.localization.hcString
import com.hc05.companion.ui.sakhi.Mood
import com.hc05.companion.ui.sakhi.SakhiButton
import com.hc05.companion.ui.sakhi.SakhiButtonStyle
import com.hc05.companion.ui.sakhi.SakhiChip
import com.hc05.companion.ui.sakhi.SakhiFace
import com.hc05.companion.ui.sakhi.SakhiIconButton
import com.hc05.companion.ui.voice.WakeWord
import com.hc05.companion.core.localization.R as LocR

/** The round button that opens Sakhi from any screen: her face, or a mic if the face is hidden. */
@Composable
internal fun VaaniButton(
    showFace: Boolean,
    urgent: Boolean,
    waking: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) = Box(modifier) {
    val label = hcString(LocR.string.vn_open_mic)
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(if (showFace) HcColors.PrimaryContainer else HcColors.Primary)
            .border(2.dp, HcColors.Primary, CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        if (showFace) {
            SakhiFace(mood = if (urgent) Mood.CONCERNED else Mood.HAPPY, talking = false, size = 52.dp)
        } else {
            Icon(SakhiIcons.Mic, contentDescription = null, tint = HcColors.OnPrimary, modifier = Modifier.size(28.dp))
        }
    }
    // The microphone is open for the wake word: say so on the button itself.
    if (waking) {
        val listening = hcString(LocR.string.vn_wake_on)
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(20.dp)
                .clip(CircleShape)
                .background(HcColors.Warning)
                .border(2.dp, HcColors.Surface, CircleShape)
                .semantics { contentDescription = listening },
            contentAlignment = Alignment.Center
        ) {
            Icon(SakhiIcons.Mic, contentDescription = null, tint = HcColors.Surface, modifier = Modifier.size(12.dp))
        }
    }
}

@Composable
internal fun VaaniPanel(
    controller: VaaniController,
    online: Boolean,
    showFace: Boolean,
    onShowFace: (Boolean) -> Unit,
    wakeEnabled: Boolean,
    onWakeEnabled: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var typed by rememberSaveable { mutableStateOf("") }
    val state = controller.state

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) controller.startListening() else controller.refuseMicrophone()
    }

    fun toggleMic() {
        when {
            state == SakhiState.LISTENING -> controller.stopListening()
            !controller.canListen -> controller.startListening()
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED -> controller.startListening()
            else -> permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun micGranted() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

    val wakeAvailable = remember(context) { WakeWord.isPackaged(context) }
    // The permission can be taken away in the phone's settings; the switch must not claim to listen then.
    var micAllowed by remember { mutableStateOf(micGranted()) }
    LifecycleResumeEffect(Unit) {
        micAllowed = micGranted()
        onPauseOrDispose {}
    }
    val wakePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micAllowed = granted
        if (granted) onWakeEnabled(true) else controller.refuseMicrophone()
    }

    fun toggleWake(on: Boolean) {
        if (on && !micGranted()) wakePermission.launch(Manifest.permission.RECORD_AUDIO) else onWakeEnabled(on)
    }

    fun send() {
        if (typed.isBlank()) return
        controller.submit(typed)
        typed = ""
    }

    BackHandler { controller.close() }

    val shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(HcColors.Surface)
            .border(1.dp, HcColors.BorderStrong, shape)
            // A tap on the panel's blank space must not reach the screen behind it.
            .pointerInput(Unit) { detectTapGestures {} }
            .navigationBarsPadding()
            .imePadding()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showFace) {
                SakhiFace(
                    mood = when (state) {
                        SakhiState.EMERGENCY -> Mood.CONCERNED
                        SakhiState.SPEAKING -> Mood.HAPPY
                        else -> Mood.NEUTRAL
                    },
                    talking = state == SakhiState.SPEAKING,
                    size = 56.dp
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    hcString(
                        when (state) {
                            SakhiState.IDLE -> LocR.string.vn_idle
                            SakhiState.LISTENING -> LocR.string.vn_listening
                            SakhiState.THINKING -> LocR.string.vn_thinking
                            SakhiState.SPEAKING -> LocR.string.vn_speaking
                            SakhiState.CONFIRMING -> LocR.string.vn_confirming
                            SakhiState.ASKING -> LocR.string.vn_asking
                            SakhiState.EMERGENCY -> LocR.string.vn_emergency
                        }
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val languageLabel = hcString(LocR.string.vn_listen_language)
                    Text(
                        hcString(languageNameRes(controller.listenLanguage)),
                        style = MaterialTheme.typography.labelLarge,
                        color = HcColors.Primary,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(HcColors.PrimaryContainer)
                            .clickable(role = Role.Button, onClickLabel = languageLabel) { controller.nextListenLanguage() }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                    if (!online) {
                        SakhiChip(
                            hcString(LocR.string.sk_offline),
                            SakhiIcons.WifiOff,
                            HcColors.TextSecondary,
                            HcColors.SurfaceMuted
                        )
                    }
                }
            }
            SakhiIconButton(
                SakhiIcons.EyeOff,
                hcString(if (showFace) LocR.string.vn_hide_face else LocR.string.vn_show_face),
                onClick = { onShowFace(!showFace) },
                size = 40.dp
            )
            SakhiIconButton(
                SakhiIcons.Back,
                hcString(LocR.string.vn_close),
                onClick = controller::close,
                modifier = Modifier.rotate(-90f),
                size = 40.dp
            )
        }

        if (controller.heard.isNotBlank()) {
            Text(
                hcString(LocR.string.vn_you_said) + ": " + controller.heard,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        controller.notice?.let {
            Text(hcString(it), style = MaterialTheme.typography.bodyMedium, color = HcColors.Warning)
        }
        if (controller.answer.isNotBlank()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 130.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(HcColors.PrimaryContainer)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                Text(
                    controller.answer,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }

        if (controller.reply?.status == com.hc05.companion.core.ai.runtime.voice.VaaniStatus.CONFIRM) {
            // The same words a worker would say, so tapping and speaking take one path.
            val language = controller.reply?.language ?: "en"
            val words = context.inLanguage(language)
            val yes = words.getString(LocR.string.vn_yes)
            val no = words.getString(LocR.string.vn_no)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SakhiButton(
                    text = hcString(LocR.string.vn_yes),
                    onClick = { controller.submit(yes) },
                    icon = SakhiIcons.Check,
                    modifier = Modifier.weight(1f)
                )
                SakhiButton(
                    text = hcString(LocR.string.vn_no),
                    onClick = { controller.submit(no) },
                    style = SakhiButtonStyle.Secondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = typed,
                onValueChange = { typed = it },
                placeholder = { Text(hcString(LocR.string.vn_type_hint), style = MaterialTheme.typography.bodyLarge, color = HcColors.TextSecondary) },
                textStyle = MaterialTheme.typography.bodyLarge,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                modifier = Modifier.weight(1f)
            )
            if (typed.isNotBlank()) {
                SakhiIconButton(SakhiIcons.Next, hcString(LocR.string.vn_send), ::send)
            }
            if (state == SakhiState.SPEAKING) {
                SakhiIconButton(SakhiIcons.Stop, hcString(LocR.string.vn_stop), controller::stopSpeaking)
            } else if (controller.answer.isNotBlank()) {
                SakhiIconButton(SakhiIcons.Speaker, hcString(LocR.string.vn_repeat), controller::repeat)
            }
            val listening = state == SakhiState.LISTENING
            SakhiIconButton(
                icon = if (listening) SakhiIcons.Stop else SakhiIcons.Mic,
                label = hcString(if (listening) LocR.string.vn_mic_stop else LocR.string.vn_mic),
                onClick = ::toggleMic,
                modifier = Modifier.scale(1f + controller.level * 0.15f),
                tint = HcColors.OnPrimary,
                container = if (listening) HcColors.Urgent else HcColors.Primary,
                border = if (listening) HcColors.Urgent else HcColors.Primary,
                size = 56.dp
            )
        }

        // Shown when nothing else is going on, to keep a conversation uncluttered.
        if (wakeAvailable && controller.answer.isBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = wakeEnabled && micAllowed, role = Role.Switch, onValueChange = ::toggleWake),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(hcString(LocR.string.vn_wake_label), style = MaterialTheme.typography.labelLarge)
                    Text(
                        hcString(LocR.string.vn_wake_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = HcColors.TextSecondary
                    )
                }
                Switch(checked = wakeEnabled && micAllowed, onCheckedChange = null)
            }
        }
    }
}
