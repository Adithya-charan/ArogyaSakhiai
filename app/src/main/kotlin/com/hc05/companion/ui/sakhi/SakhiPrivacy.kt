package com.hc05.companion.ui.sakhi

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hc05.companion.BuildConfig
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString

/**
 * What this app stores and what can leave the phone. Every statement here was checked against the code; when the code
 * changes, this text has to change with it (see docs/product/PRIVACY_IMPLEMENTATION_REPORT.md for where each one comes from).
 */
@Composable
fun SakhiPrivacyScreen(onBack: () -> Unit) {
    val topics = listOfNotNull(
        LocR.string.sk_priv_stored_title to LocR.string.sk_priv_stored_body,
        LocR.string.sk_priv_leaves_title to LocR.string.sk_priv_leaves_body,
        LocR.string.sk_priv_sms_title to LocR.string.sk_priv_sms_body,
        LocR.string.sk_priv_phones_title to LocR.string.sk_priv_phones_body,
        LocR.string.sk_priv_voice_title to LocR.string.sk_priv_voice_body,
        LocR.string.sk_priv_access_title to LocR.string.sk_priv_access_body,
        LocR.string.sk_priv_remove_title to LocR.string.sk_priv_remove_body,
        LocR.string.sk_priv_limits_title to LocR.string.sk_priv_limits_body,
        (LocR.string.sk_priv_test_title to LocR.string.sk_priv_test_body).takeIf { BuildConfig.OLLAMA_DEV_ENABLED }
    )
    Column(Modifier.fillMaxSize().background(HcColors.Background).statusBarsPadding().navigationBarsPadding()) {
        SakhiTopBar(onBack = onBack, title = hcString(LocR.string.sk_privacy_title))
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            topics.forEach { (title, body) ->
                SakhiCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
                    Text(hcString(title), style = MaterialTheme.typography.titleMedium, color = HcColors.Primary)
                    Spacer(Modifier.height(6.dp))
                    Text(hcString(body), style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
