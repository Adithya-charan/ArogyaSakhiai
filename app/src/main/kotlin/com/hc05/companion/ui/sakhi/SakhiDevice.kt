package com.hc05.companion.ui.sakhi

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.nativeengine.ModelInstallState
import com.hc05.companion.core.ai.runtime.ProtocolDrivenSafetyEngine
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.designsystem.SakhiIcons
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class MemoryUse(val appMb: Int, val shareOfPhone: Float)

private fun readMemory(context: Context): MemoryUse {
    val appKb = Debug.getPss()
    val info = ActivityManager.MemoryInfo()
    (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
    val share = if (info.totalMem > 0) appKb * 1024f / info.totalMem else 0f
    return MemoryUse(appMb = (appKb / 1024).toInt(), shareOfPhone = share)
}

/** Screen 12: only numbers measured on this phone are shown; nothing is estimated. */
@Composable
fun SakhiDeviceScreen(
    modelState: ModelInstallState,
    lastAnswerMillis: Long?,
    usingDevComputer: Boolean,
    safetyEngine: ProtocolDrivenSafetyEngine,
    batterySaver: Boolean,
    onBatterySaver: (Boolean) -> Unit,
    bigText: Boolean,
    onBigText: (Boolean) -> Unit,
    onHouseholds: () -> Unit,
    onProtocols: () -> Unit,
    onProfile: () -> Unit,
    onAiModel: () -> Unit,
    onCare: () -> Unit,
    onRegisterVisits: () -> Unit = {},
    onOfflineNetwork: () -> Unit = {},
    onShiftSync: () -> Unit = {},
    onHubAsk: () -> Unit = {},
    onEmergencyContacts: () -> Unit = {},
    onPrivacy: () -> Unit = {}
) {
    val context = LocalContext.current
    val memory = remember(modelState, lastAnswerMillis) { readMemory(context) }
    val dangerCheckMillis by produceState<Double?>(initialValue = null, safetyEngine) {
        value = withContext(Dispatchers.Default) {
            safetyEngine.evaluatePreInference(AssistantQuery(rawText = "heavy bleeding", languageCode = "en"))
            safetyEngine.lastEvaluationLatencyMs
        }
    }
    val installed = modelState as? ModelInstallState.Installed

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(HcColors.Background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = ScreenPadding, end = ScreenPadding, top = ScreenPadding, bottom = SakhiButtonClearance),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(hcString(LocR.string.sk_device_title), style = MaterialTheme.typography.headlineLarge)
        if (usingDevComputer) {
            SakhiChip(
                hcString(LocR.string.sk_device_dev_badge),
                SakhiIcons.Warning,
                HcColors.Warning,
                HcColors.WarningContainer
            )
        } else {
            SakhiChip(
                hcString(LocR.string.sk_device_badge),
                SakhiIcons.Shield,
                HcColors.Success,
                HcColors.SuccessContainer
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Gauge(
                label = hcString(LocR.string.sk_gauge_model),
                value = installed?.let { hcString(LocR.string.sk_unit_mb, (it.sizeBytes / 1_048_576L).toInt()) }
                    ?: hcString(LocR.string.sk_not_installed),
                fraction = if (installed != null) 1f else 0f,
                modifier = Modifier.weight(1f)
            )
            Gauge(
                label = hcString(LocR.string.sk_gauge_memory),
                value = hcString(LocR.string.sk_unit_mb, memory.appMb),
                fraction = memory.shareOfPhone,
                modifier = Modifier.weight(1f)
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Gauge(
                label = hcString(LocR.string.sk_gauge_danger),
                value = dangerCheckMillis?.let {
                    hcString(LocR.string.sk_unit_ms, String.format(Locale.US, "%.1f", it))
                } ?: "…",
                fraction = if (dangerCheckMillis != null) 1f else 0f,
                modifier = Modifier.weight(1f)
            )
            Gauge(
                label = hcString(LocR.string.sk_gauge_answer),
                value = lastAnswerMillis?.let {
                    if (it < 1000) {
                        hcString(LocR.string.sk_unit_ms, it.toString())
                    } else {
                        hcString(LocR.string.sk_unit_s, String.format(Locale.US, "%.1f", it / 1000.0))
                    }
                } ?: hcString(LocR.string.sk_not_measured),
                fraction = if (lastAnswerMillis != null) 1f else 0f,
                modifier = Modifier.weight(1f)
            )
        }
        Text(hcString(LocR.string.sk_measured_note), style = MaterialTheme.typography.labelSmall)

        SettingSwitch(
            title = hcString(LocR.string.sk_battery_saver),
            description = hcString(LocR.string.sk_battery_saver_desc),
            checked = batterySaver,
            onCheckedChange = onBatterySaver
        )
        SettingSwitch(
            title = hcString(LocR.string.sk_big_text),
            description = hcString(LocR.string.sk_big_text_desc),
            checked = bigText,
            onCheckedChange = onBigText
        )

        Spacer(Modifier.height(4.dp))
        DeviceLink(SakhiIcons.Phone, hcString(LocR.string.sk_em_contacts_title), onEmergencyContacts)
        DeviceLink(SakhiIcons.Shield, hcString(LocR.string.sk_privacy_title), onPrivacy)
        DeviceLink(SakhiIcons.House, hcString(LocR.string.sk_households), onHouseholds)
        DeviceLink(SakhiIcons.Book, hcString(LocR.string.sk_protocol_book), onProtocols)
        DeviceLink(SakhiIcons.Person, hcString(LocR.string.sk_profile_cd), onProfile)
        DeviceLink(SakhiIcons.Gauge, hcString(LocR.string.sk_ai_model), onAiModel)
        DeviceLink(SakhiIcons.Clock, hcString(LocR.string.sk_care), onCare)
        DeviceLink(SakhiIcons.Clock, "Daily visit list (register)", onRegisterVisits)
        DeviceLink(SakhiIcons.Clock, "Offline healthcare network", onOfflineNetwork)
        DeviceLink(SakhiIcons.Clock, "End of shift: send records to ANM hub", onShiftSync)
        DeviceLink(SakhiIcons.Clock, "Ask the ANM hub (local AI)", onHubAsk)
    }
}

@Composable
private fun Gauge(label: String, value: String, fraction: Float, modifier: Modifier = Modifier) {
    SakhiCard(modifier = modifier, padding = 12.dp) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Ring(fraction = fraction, color = HcColors.Primary, size = 100.dp) {
                Text(
                    value,
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(10.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    SakhiCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
        Row(
            modifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(description, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = checked, onCheckedChange = null)
        }
    }
}

@Composable
private fun DeviceLink(icon: ImageVector, label: String, onClick: () -> Unit) {
    SakhiCard(modifier = Modifier.fillMaxWidth(), onClick = onClick, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = HcColors.Primary, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(14.dp))
            Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Icon(SakhiIcons.Next, contentDescription = null, tint = HcColors.TextSecondary, modifier = Modifier.size(18.dp))
        }
    }
}
