package com.hc05.companion.ui.sakhi

import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.ai.AssistantResponse
import com.hc05.companion.core.ai.RefusalCategory
import com.hc05.companion.core.h5.CareGraph
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.designsystem.LocalHcReducedMotion
import com.hc05.companion.core.designsystem.SakhiIcons
import com.hc05.companion.core.localization.LocalAppLanguage
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString
import kotlinx.coroutines.delay

/** Why there is no answer card; picks the words on the "Ask the doctor" screen. */
private enum class DoctorReason(val line: Int, val rule: Int) {
    MEDICINE(LocR.string.sk_doctor_medicine, LocR.string.sk_rule_medicine),
    DIAGNOSIS(LocR.string.sk_doctor_diagnosis, LocR.string.sk_rule_diagnosis),
    NOT_IN_BOOK(LocR.string.sk_doctor_not_in_book, LocR.string.sk_rule_book),
    UNAVAILABLE(LocR.string.sk_doctor_unavailable, LocR.string.sk_rule_unavailable)
}

/**
 * Screens 7 and 8: whatever came back for the last question. A danger sign never reaches this
 * screen; the caller shows the red "Refer now" screen for it instead.
 */
@Composable
fun SakhiResultScreen(
    question: String,
    response: AssistantResponse?,
    onBack: () -> Unit,
    onAskAgain: () -> Unit,
    onAddToVisit: () -> Unit,
    onCheckDanger: () -> Unit,
    onOption: (String) -> Unit,
    onOpenProtocol: (String) -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenFamilies: () -> Unit,
    /** The PHC number saved in Emergency contacts, or empty if none has been entered. */
    phcNumber: String
) {
    when (response) {
        is AssistantResponse.ProtocolAnswer ->
            AnswerView(question, response, onBack, onAskAgain, onAddToVisit, onCheckDanger, onOpenProtocol)
        is AssistantResponse.Clarification ->
            ClarifyView(question, response, onBack, onOption)
        is AssistantResponse.OutOfScopeRefusal -> {
            fun doctor(reason: DoctorReason): @Composable () -> Unit = { DoctorView(question, reason, phcNumber, onBack, onCheckDanger) }
            when (response.category) {
                RefusalCategory.MEDICINE -> doctor(DoctorReason.MEDICINE)()
                RefusalCategory.DIAGNOSIS -> doctor(DoctorReason.DIAGNOSIS)()
                RefusalCategory.NOT_IN_BOOK -> doctor(DoctorReason.NOT_IN_BOOK)()
                RefusalCategory.APP_PRIVACY -> ElsewhereView(
                    question, SakhiIcons.Shield, LocR.string.sk_privacy_q_title, LocR.string.sk_privacy_q_line,
                    LocR.string.sk_privacy_open, onOpenPrivacy, onBack, onCheckDanger
                )
                RefusalCategory.HOUSEHOLD_RECORD -> ElsewhereView(
                    question, SakhiIcons.Person, LocR.string.sk_records_q_title, LocR.string.sk_records_q_line,
                    LocR.string.sk_records_open, onOpenFamilies, onBack, onCheckDanger
                )
            }
        }
        else -> DoctorView(question, DoctorReason.UNAVAILABLE, phcNumber, onBack, onCheckDanger)
    }
}

@Composable
private fun QuestionBubble(question: String, crossedOut: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Text(
            question,
            style = MaterialTheme.typography.bodyLarge.copy(
                textDecoration = if (crossedOut) TextDecoration.LineThrough else TextDecoration.None
            ),
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(HcColors.PrimaryContainer)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        )
    }
}

@Composable
private fun AnswerView(
    question: String,
    answer: AssistantResponse.ProtocolAnswer,
    onBack: () -> Unit,
    onAskAgain: () -> Unit,
    onAddToVisit: () -> Unit,
    onCheckDanger: () -> Unit,
    onOpenProtocol: (String) -> Unit
) {
    // The protocol text is English as supplied, so it is read with an English voice whatever the screen language is.
    val speaker = rememberSpeaker("en")
    val citation = answer.citations.firstOrNull()
    Column(
        Modifier.fillMaxSize().background(HcColors.Background).statusBarsPadding().navigationBarsPadding()
    ) {
        SakhiTopBar(onBack = onBack, title = hcString(LocR.string.sk_answer_title))
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuestionBubble(question)
            if (answer.mentionsDangerSign) {
                SakhiCard(
                    modifier = Modifier.fillMaxWidth(),
                    color = HcColors.UrgentContainer,
                    border = HcColors.UrgentBorder,
                    onClick = onCheckDanger,
                    padding = 12.dp
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            SakhiIcons.Warning,
                            contentDescription = null,
                            tint = HcColors.Urgent,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            hcString(LocR.string.sk_answer_mentions_danger),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            SakhiIcons.Next,
                            contentDescription = null,
                            tint = HcColors.Urgent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            SakhiCard(modifier = Modifier.fillMaxWidth()) {
                if (citation != null) {
                    Text(
                        citation.sectionTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        color = HcColors.Primary
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Text(answer.answerText, style = MaterialTheme.typography.bodyLarge)
                if (LocalAppLanguage.current.code != "en") {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        hcString(LocR.string.sk_em_protocol_english),
                        style = MaterialTheme.typography.labelSmall,
                        color = HcColors.TextSecondary
                    )
                }
                if (answer.fromProtocolTextOnly) {
                    Spacer(Modifier.height(10.dp))
                    Text(hcString(LocR.string.sk_answer_lite), style = MaterialTheme.typography.labelMedium)
                }
                answer.clinicalNotice?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = HcColors.Warning)
                }
            }
            if (citation != null) {
                SakhiCard(
                    modifier = Modifier.fillMaxWidth(),
                    color = HcColors.PrimaryContainer,
                    border = HcColors.PrimaryBorder,
                    onClick = { onOpenProtocol(citation.protocolId) },
                    padding = 12.dp
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            SakhiIcons.Book,
                            contentDescription = null,
                            tint = HcColors.Primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                listOf(citation.documentTitle.ifBlank { citation.protocolCode }, citation.sectionId)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · "),
                                style = MaterialTheme.typography.labelLarge
                            )
                            // The source label says when the text is a draft, not the official document.
                            Text(citation.sourceLabel, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            WatchForCard(answer.citations.map { it.sectionId })
            if (speaker.isReady) {
                SakhiButton(
                    text = hcString(LocR.string.sk_play),
                    onClick = { speaker.speak(answer.answerText) },
                    style = SakhiButtonStyle.Secondary,
                    icon = SakhiIcons.Speaker,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            val badges = buildList {
                add(LocR.string.sk_badge_danger)
                add(LocR.string.sk_badge_scope)
                if (citation != null) {
                    add(LocR.string.sk_badge_found)
                    add(LocR.string.sk_badge_matched)
                }
            }
            badges.chunked(2).forEachIndexed { row, pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEachIndexed { column, id -> CheckBadge(hcString(id), row * 2 + column) }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        Row(Modifier.padding(ScreenPadding), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SakhiButton(
                text = hcString(LocR.string.sk_ask_again),
                onClick = onAskAgain,
                style = SakhiButtonStyle.Secondary,
                modifier = Modifier.weight(1f)
            )
            SakhiButton(
                text = hcString(LocR.string.sk_add_visit),
                onClick = onAddToVisit,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * Danger signs for the same patient group as the answer, quoted from the protocol book. No animation:
 * opening it is one tap and the text is there.
 */
@Composable
private fun WatchForCard(citedSectionIds: List<String>) {
    val signs = remember(citedSectionIds) { runCatching { CareGraph.bundled.watchFor(citedSectionIds) }.getOrDefault(emptyList()) }
    if (signs.isEmpty()) return
    var open by rememberSaveable { mutableStateOf(false) }
    SakhiCard(
        modifier = Modifier.fillMaxWidth(),
        color = HcColors.UrgentContainer,
        border = HcColors.UrgentBorder,
        onClick = { open = !open },
        padding = 12.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(SakhiIcons.Warning, contentDescription = null, tint = HcColors.Urgent, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Text(hcString(LocR.string.sk_watch_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(
                hcString(if (open) LocR.string.sk_watch_hide else LocR.string.sk_watch_show),
                style = MaterialTheme.typography.labelLarge,
                color = HcColors.Urgent
            )
        }
        if (open) {
            signs.forEach { sign ->
                Spacer(Modifier.height(10.dp))
                Text(sign.quote, style = MaterialTheme.typography.bodyMedium)
                Text(sign.section, style = MaterialTheme.typography.labelSmall, color = HcColors.Urgent)
            }
            Spacer(Modifier.height(10.dp))
            Text(hcString(LocR.string.sk_watch_source), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun CheckBadge(label: String, index: Int) {
    val reducedMotion = LocalHcReducedMotion.current
    val scale = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        delay(150L + index * 120L)
        scale.animateTo(1f, tween(300))
    }
    Box(
        Modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
    ) {
        SakhiChip(label, SakhiIcons.Check, HcColors.Success, HcColors.SuccessContainer)
    }
}

@Composable
private fun ClarifyView(
    question: String,
    response: AssistantResponse.Clarification,
    onBack: () -> Unit,
    onOption: (String) -> Unit
) {
    Column(
        Modifier.fillMaxSize().background(HcColors.DoctorWash).statusBarsPadding().navigationBarsPadding()
    ) {
        SakhiTopBar(onBack = onBack, title = hcString(LocR.string.sk_clarify))
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuestionBubble(question)
            Text(response.question, style = MaterialTheme.typography.titleLarge)
            response.options.forEach { option ->
                SakhiButton(
                    text = option,
                    onClick = { onOption(option) },
                    style = SakhiButtonStyle.Secondary,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            val context = LocalContext.current
            val cannotDial = hcString(LocR.string.sk_em_no_dialer)
            SakhiButton(
                text = hcString(LocR.string.sk_call_108),
                onClick = {
                    if (!context.startActivitySafely(Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:108")))) {
                        android.widget.Toast.makeText(context, cannotDial, android.widget.Toast.LENGTH_LONG).show()
                    }
                },
                style = SakhiButtonStyle.Caution,
                icon = SakhiIcons.Phone,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
            )
        }
    }
}

/** A question the protocol book is the wrong place for: says where the answer is and opens that screen. */
@Composable
private fun ElsewhereView(
    question: String,
    icon: ImageVector,
    title: Int,
    line: Int,
    action: Int,
    onAction: () -> Unit,
    onBack: () -> Unit,
    onCheckDanger: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().background(HcColors.Background).statusBarsPadding().navigationBarsPadding()
    ) {
        SakhiTopBar(onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            QuestionBubble(question)
            Icon(icon, contentDescription = null, tint = HcColors.Primary, modifier = Modifier.size(88.dp))
            Text(hcString(title), style = MaterialTheme.typography.headlineMedium, color = HcColors.Primary, textAlign = TextAlign.Center)
            Text(hcString(line), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
        Column(Modifier.padding(ScreenPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SakhiButton(text = hcString(action), onClick = onAction, modifier = Modifier.fillMaxWidth())
            SakhiButton(
                text = hcString(LocR.string.sk_check_danger),
                onClick = onCheckDanger,
                style = SakhiButtonStyle.Secondary,
                icon = SakhiIcons.Warning,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun DoctorView(
    question: String,
    reason: DoctorReason,
    phcNumber: String,
    onBack: () -> Unit,
    onCheckDanger: () -> Unit
) {
    val context = LocalContext.current
    val cannotDial = hcString(LocR.string.sk_em_no_dialer)
    Column(
        Modifier.fillMaxSize().background(HcColors.DoctorWash).statusBarsPadding().navigationBarsPadding()
    ) {
        SakhiTopBar(onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (question.isNotBlank()) {
                QuestionBubble(question, crossedOut = reason != DoctorReason.UNAVAILABLE)
            }
            Icon(
                SakhiIcons.Stethoscope,
                contentDescription = null,
                tint = HcColors.Warning,
                modifier = Modifier.size(96.dp)
            )
            Text(
                hcString(LocR.string.sk_doctor_title),
                style = MaterialTheme.typography.headlineLarge,
                color = HcColors.Warning
            )
            Text(hcString(reason.line), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(hcString(reason.rule), style = MaterialTheme.typography.labelMedium)
        }
        Column(Modifier.padding(ScreenPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SakhiButton(
                text = hcString(LocR.string.sk_call_phc),
                // With no saved number the dialler opens empty, for her to pick the contact.
                onClick = {
                    val dial = if (phcNumber.isBlank()) Intent(Intent.ACTION_DIAL) else Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + android.net.Uri.encode(phcNumber)))
                    if (!context.startActivitySafely(dial)) android.widget.Toast.makeText(context, cannotDial, android.widget.Toast.LENGTH_LONG).show()
                },
                style = SakhiButtonStyle.Caution,
                icon = SakhiIcons.Phone,
                modifier = Modifier.fillMaxWidth()
            )
            SakhiButton(
                text = hcString(LocR.string.sk_check_danger),
                onClick = onCheckDanger,
                style = SakhiButtonStyle.Secondary,
                icon = SakhiIcons.Warning,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
