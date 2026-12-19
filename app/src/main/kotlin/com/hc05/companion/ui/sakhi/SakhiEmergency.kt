package com.hc05.companion.ui.sakhi

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.hc05.companion.emergency.AttemptKind
import com.hc05.companion.emergency.AttemptOutcome
import com.hc05.companion.emergency.ContactRole
import com.hc05.companion.emergency.EmergencyAttempt
import com.hc05.companion.emergency.EmergencyContact
import com.hc05.companion.emergency.EmergencyEvent
import com.hc05.companion.emergency.EmergencyMessage
import com.hc05.companion.emergency.EscGuide
import com.hc05.companion.emergency.PhoneLink
import com.hc05.companion.emergency.awaitingAnswer
import java.text.DateFormat
import java.util.Date
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.designsystem.HcModalBottomSheet
import com.hc05.companion.core.designsystem.LocalHcReducedMotion
import com.hc05.companion.core.designsystem.SakhiIcons
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString
import com.hc05.companion.core.model.VisitTask
import kotlinx.coroutines.delay

/** The six one-tap emergency buttons from DESIGN.md screen 4, with the ESC sections each one is about. */
enum class DangerTile(
    val labelRes: Int,
    val icon: ImageVector,
    val sections: List<String>
) {
    BLEEDING(LocR.string.sk_sign_bleeding, SakhiIcons.Drop, listOf("ESC-2.1", "ESC-3.1")),
    FITS(LocR.string.sk_sign_fits, SakhiIcons.Bolt, listOf("ESC-2.2", "ESC-3.3")),
    HEADACHE(LocR.string.sk_sign_headache, SakhiIcons.EyeOff, listOf("ESC-2.3", "ESC-3.3")),
    FEEDING(LocR.string.sk_sign_feeding, SakhiIcons.BottleOff, listOf("ESC-4.1")),
    BREATHING(LocR.string.sk_sign_breathing, SakhiIcons.Wind, listOf("ESC-4.2")),
    FEVER(LocR.string.sk_sign_fever, SakhiIcons.Thermometer, listOf("ESC-4.3"))
}

/** Everything the red screen needs about one emergency. */
data class ReferInfo(
    /** The id this emergency is saved under on the phone. */
    val eventId: String,
    /** Where it was noticed: typed, voice, button or calculator. */
    val source: String,
    /** What the worker typed, said or tapped. Shown on this phone only; it never goes into a message. */
    val seen: String,
    /** ESC sections to cite. Never empty: see [EscGuide.citations]. */
    val sections: List<String>,
    val babyHint: Boolean,
    val ruleText: String
)

@Composable
fun SakhiEmergencyScreen(onBack: () -> Unit, onPick: (DangerTile, String) -> Unit, onContacts: () -> Unit) {
    val shake = rememberLoop(1200)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(HcColors.EmergencyWash)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        SakhiTopBar(onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                SakhiIcons.Warning,
                contentDescription = null,
                tint = HcColors.Urgent,
                modifier = Modifier.size(52.dp).graphicsLayer {
                    val p = shake.value
                    rotationZ = if (p < 0.3f) {
                        kotlin.math.sin(p / 0.3f * 6f * Math.PI).toFloat() * 7f
                    } else {
                        0f
                    }
                }
            )
            Text(hcString(LocR.string.sk_emergency_title), style = MaterialTheme.typography.headlineMedium)

            DangerTile.entries.chunked(2).forEachIndexed { row, tiles ->
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    tiles.forEachIndexed { column, tile ->
                        val label = hcString(tile.labelRes)
                        PopIn(index = row * 2 + column, modifier = Modifier.weight(1f).fillMaxHeight()) {
                            SakhiCard(
                                modifier = Modifier.fillMaxSize().heightIn(min = 132.dp),
                                color = HcColors.UrgentContainer,
                                border = HcColors.UrgentBorder,
                                onClick = { onPick(tile, label) },
                                padding = 12.dp
                            ) {
                                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        tile.icon,
                                        contentDescription = null,
                                        tint = HcColors.Urgent,
                                        modifier = Modifier.size(52.dp)
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.titleMedium,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }
            SakhiButton(
                text = hcString(LocR.string.sk_em_contacts_title),
                onClick = onContacts,
                style = SakhiButtonStyle.Secondary,
                icon = SakhiIcons.Phone,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(ScreenPadding),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(SakhiIcons.Shield, contentDescription = null, tint = HcColors.Primary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text(hcString(LocR.string.sk_emergency_footer), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun PopIn(index: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val reducedMotion = LocalHcReducedMotion.current
    val scale = remember { Animatable(if (reducedMotion) 1f else 0.7f) }
    LaunchedEffect(Unit) {
        delay(index * 60L)
        scale.animateTo(1f, tween(300))
    }
    Box(
        modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
    ) { content() }
}

/**
 * Screen 5: the red screen. Everything on it comes from the phone: the danger-sign section, the lines of ESC-1.1 and
 * ESC-1.3, the numbers the worker saved, and the record of what has been tried. Nothing here waits for a network.
 */
@Composable
fun SakhiReferScreen(
    info: ReferInfo,
    link: PhoneLink,
    contacts: List<EmergencyContact>,
    /** The saved record of this emergency, or null if it could not be saved. */
    event: EmergencyEvent?,
    workerCode: String,
    /** Title and text of a protocol section, or null if the protocol book cannot be opened. Called off the main thread. */
    sectionText: suspend (String) -> Pair<String, String>?,
    onAttempt: (AttemptKind, String, AttemptOutcome) -> Unit,
    onBack: () -> Unit,
    onSendSms: () -> Unit,
    onContacts: () -> Unit,
    onSaveForPairedPhone: () -> Unit
) {
    LightStatusBarIcons(navigationToo = true)
    val context = LocalContext.current
    val noDialer = hcString(LocR.string.sk_em_no_dialer)
    val noSmsApp = hcString(LocR.string.sk_em_no_sms_app)

    fun call(target: String, number: String) {
        val opened = context.startActivitySafely(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))))
        onAttempt(AttemptKind.CALL, target, if (opened) AttemptOutcome.APP_OPENED else AttemptOutcome.COULD_NOT_OPEN)
        if (!opened) Toast.makeText(context, noDialer, Toast.LENGTH_LONG).show()
    }

    fun text(target: String, number: String) {
        val opened = context.startActivitySafely(
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number)))
                .putExtra("sms_body", EmergencyMessage.body(info.eventId, info.sections, workerCode))
        )
        onAttempt(AttemptKind.SMS, target, if (opened) AttemptOutcome.APP_OPENED else AttemptOutcome.COULD_NOT_OPEN)
        if (!opened) Toast.makeText(context, noSmsApp, Toast.LENGTH_LONG).show()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DangerRed)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = ScreenPadding, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PulsingWarning()
                Text(
                    hcString(LocR.string.sk_refer_title),
                    style = MaterialTheme.typography.displayMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                if (info.seen.isNotBlank()) {
                    Text(info.seen, style = MaterialTheme.typography.titleLarge, color = Color.White, textAlign = TextAlign.Center)
                }
                Text(
                    hcString(LocR.string.sk_em_danger_sign, info.sections.joinToString(", ")),
                    style = MaterialTheme.typography.labelLarge,
                    color = DangerRed,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White)
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                )

                PhoneLinkNotice(link)
                event?.awaitingAnswer()?.let { attempt -> HowDidItGo(attempt, onAttempt) }

                RedGroup(source = EscGuide.REFER_IMMEDIATELY) {
                    Step(
                        SakhiIcons.Ambulance,
                        hcString(if (EscGuide.offers102(info.sections)) LocR.string.sk_em_step_transport else LocR.string.sk_em_step_transport_adult)
                    )
                    Step(SakhiIcons.Bed, hcString(LocR.string.sk_em_step_go))
                    if (EscGuide.namesSncu(info.sections)) Step(SakhiIcons.Baby, hcString(LocR.string.sk_em_step_go_sncu))
                    if (EscGuide.namesNrc(info.sections)) Step(SakhiIcons.Baby, hcString(LocR.string.sk_em_step_go_nrc))
                    Step(SakhiIcons.Person, hcString(LocR.string.sk_em_step_tell))
                }

                RedGroup(title = hcString(LocR.string.sk_em_while_waiting), source = EscGuide.WHILE_WAITING) {
                    if (EscGuide.isNewborn(info.sections, info.babyHint)) Step(SakhiIcons.Baby, hcString(LocR.string.sk_em_wait_newborn))
                    if (EscGuide.isLowSugar(info.sections)) Step(SakhiIcons.Drop, hcString(LocR.string.sk_em_wait_sugar))
                    Step(SakhiIcons.Warning, hcString(LocR.string.sk_em_wait_nothing))
                }

                ProtocolText(info.sections, sectionText)
                SavedPlaces(contacts, onContacts, call = ::call, text = ::text)
                WhoHasBeenTold(event)

                RedButton(hcString(LocR.string.sk_em_sync_btn), SakhiIcons.Person, onSaveForPairedPhone)

                Text(
                    if (event != null) hcString(LocR.string.sk_em_saved_as, info.eventId) else hcString(LocR.string.sk_em_not_saved),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Text(hcString(LocR.string.sk_em_limit), style = MaterialTheme.typography.labelMedium, color = Color.White, textAlign = TextAlign.Center)
                if (info.ruleText.isNotBlank()) {
                    Text(
                        hcString(LocR.string.sk_rule_matched, info.ruleText),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.8f),
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
            Box(Modifier.padding(horizontal = ScreenPadding, vertical = 10.dp)) {
                SakhiIconButton(
                    SakhiIcons.Back,
                    hcString(LocR.string.sk_back),
                    onBack,
                    tint = Color.White,
                    container = Color.White.copy(alpha = 0.14f),
                    border = Color.White.copy(alpha = 0.3f)
                )
            }
        }
        // Calling is always one tap away, whatever is scrolled into view.
        Column(
            Modifier.padding(horizontal = ScreenPadding, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SakhiButton(
                    text = hcString(LocR.string.sk_call_108),
                    onClick = { call("108", "108") },
                    style = SakhiButtonStyle.OnRed,
                    icon = SakhiIcons.Phone,
                    modifier = Modifier.weight(1f)
                )
                if (EscGuide.offers102(info.sections)) {
                    SakhiButton(
                        text = hcString(LocR.string.sk_em_call_102),
                        onClick = { call("102", "102") },
                        style = SakhiButtonStyle.OnRed,
                        icon = SakhiIcons.Phone,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            SakhiButton(
                text = hcString(LocR.string.sk_send_sms),
                onClick = onSendSms,
                style = SakhiButtonStyle.Dark,
                icon = SakhiIcons.Envelope,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun PulsingWarning() {
    val pulse = rememberLoop(1400)
    Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val p = pulse.value
            drawCircle(
                Color.White.copy(alpha = 0.5f * (1f - p)),
                radius = size.minDimension / 2f * (0.66f + 0.34f * p),
                style = Stroke(width = 4.dp.toPx())
            )
        }
        Box(Modifier.size(64.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
            Icon(SakhiIcons.Warning, contentDescription = null, tint = DangerRed, modifier = Modifier.size(36.dp))
        }
    }
}

@Composable
private fun PhoneLinkNotice(link: PhoneLink) {
    val message = when (link) {
        PhoneLink.AIRPLANE_MODE -> LocR.string.sk_em_link_airplane
        PhoneLink.NO_SIM -> LocR.string.sk_em_link_no_sim
        PhoneLink.NO_SERVICE -> LocR.string.sk_em_link_no_service
        PhoneLink.NO_TELEPHONY -> LocR.string.sk_em_link_no_telephony
        PhoneLink.SERVICE_SEEN -> LocR.string.sk_em_link_seen
        PhoneLink.UNKNOWN -> return
    }
    if (link.warns) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(hcString(message), style = MaterialTheme.typography.titleMedium, color = DangerRed)
            Text(hcString(LocR.string.sk_em_link_go), style = MaterialTheme.typography.titleMedium, color = DangerRed)
        }
    } else {
        Text(hcString(message), style = MaterialTheme.typography.labelMedium, color = Color.White, textAlign = TextAlign.Center)
    }
}

@Composable
private fun targetName(target: String): String = when (ContactRole.entries.firstOrNull { it.name == target }) {
    ContactRole.ANM -> hcString(LocR.string.sk_em_role_anm)
    ContactRole.MEDICAL_OFFICER -> hcString(LocR.string.sk_em_role_mo)
    ContactRole.PHC -> hcString(LocR.string.sk_em_role_phc)
    ContactRole.HOSPITAL -> hcString(LocR.string.sk_em_role_hospital)
    null -> target
}

/** Android cannot tell this app whether a call connected or a text went, so the worker is asked. */
@Composable
private fun HowDidItGo(attempt: EmergencyAttempt, onAttempt: (AttemptKind, String, AttemptOutcome) -> Unit) {
    val isCall = attempt.kind == AttemptKind.CALL
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            hcString(if (isCall) LocR.string.sk_em_asked_connect else LocR.string.sk_em_asked_sent, targetName(attempt.target)),
            style = MaterialTheme.typography.titleMedium,
            color = DangerRed
        )
        SakhiButton(
            text = hcString(if (isCall) LocR.string.sk_em_yes_connected else LocR.string.sk_em_yes_sent),
            onClick = { onAttempt(attempt.kind, attempt.target, AttemptOutcome.WORKER_SAYS_DONE) },
            style = SakhiButtonStyle.Secondary,
            modifier = Modifier.fillMaxWidth()
        )
        SakhiButton(
            text = hcString(if (isCall) LocR.string.sk_em_no_connected else LocR.string.sk_em_no_sent),
            onClick = { onAttempt(attempt.kind, attempt.target, AttemptOutcome.WORKER_SAYS_FAILED) },
            style = SakhiButtonStyle.Secondary,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** A block of white-on-red rows, with the protocol section its words come from. */
@Composable
private fun RedGroup(source: String, title: String? = null, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (title != null) Text(title, style = MaterialTheme.typography.titleLarge, color = Color.White)
        content()
        Text(hcString(LocR.string.sk_em_from, source), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
    }
}

@Composable
private fun Step(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(14.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, color = Color.White)
    }
}

@Composable
private fun RedButton(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier.fillMaxWidth()) {
    Row(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .border(1.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            .heightIn(min = 52.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.titleSmall, color = Color.White, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ProtocolText(sections: List<String>, sectionText: suspend (String) -> Pair<String, String>?) {
    var open by rememberSaveable { mutableStateOf(false) }
    RedButton(
        hcString(if (open) LocR.string.sk_em_hide_protocol else LocR.string.sk_em_read_protocol),
        SakhiIcons.Book,
        { open = !open }
    )
    if (!open) return
    val loaded by produceState<List<Pair<String, Pair<String, String>?>>?>(null, sections) {
        value = withContext(Dispatchers.Default) { sections.map { it to sectionText(it) } }
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        loaded?.forEach { (id, text) ->
            if (text == null) {
                Text(hcString(LocR.string.sk_em_protocol_unavailable), style = MaterialTheme.typography.bodyMedium, color = DangerRed)
            } else {
                Text("$id · ${text.first}", style = MaterialTheme.typography.titleSmall, color = DangerRed)
                Text(text.second.trim(), style = MaterialTheme.typography.bodyMedium, color = HcColors.TextPrimary)
            }
        }
        if (loaded?.any { it.second != null } == true) {
            Text(hcString(LocR.string.sk_em_protocol_english), style = MaterialTheme.typography.labelSmall, color = HcColors.TextSecondary)
        }
    }
}

@Composable
private fun SavedPlaces(
    contacts: List<EmergencyContact>,
    onContacts: () -> Unit,
    call: (String, String) -> Unit,
    text: (String, String) -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(hcString(LocR.string.sk_em_places_title), style = MaterialTheme.typography.titleLarge, color = Color.White)
        if (contacts.isEmpty()) {
            Text(hcString(LocR.string.sk_em_places_none), style = MaterialTheme.typography.bodyLarge, color = Color.White)
        }
        contacts.forEach { contact ->
            val role = targetName(contact.role.name)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(listOf(role, contact.name).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.titleMedium, color = Color.White)
                if (contact.place.isNotBlank()) Text(contact.place, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                if (contact.dialable) {
                    Text(contact.number, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RedButton(hcString(LocR.string.sk_em_call_role, role), SakhiIcons.Phone, { call(contact.role.name, contact.number) }, Modifier.weight(1f))
                        RedButton(hcString(LocR.string.sk_em_text_role, role), SakhiIcons.Envelope, { text(contact.role.name, contact.number) }, Modifier.weight(1f))
                    }
                }
                Text(
                    hcString(LocR.string.sk_em_place_entered, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(contact.savedAt))),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.8f)
                )
            }
        }
        RedButton(hcString(LocR.string.sk_em_places_add), SakhiIcons.Phone, onContacts)
    }
}

@Composable
private fun WhoHasBeenTold(event: EmergencyEvent?) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(hcString(LocR.string.sk_em_status_title), style = MaterialTheme.typography.titleLarge, color = Color.White)
        val attempts = event?.attempts.orEmpty()
        if (event?.someoneTold != true) {
            Text(hcString(LocR.string.sk_em_status_none), style = MaterialTheme.typography.bodyLarge, color = Color.White)
        }
        attempts.forEach { attempt ->
            Text(attemptLine(attempt), style = MaterialTheme.typography.bodyMedium, color = Color.White)
        }
    }
}

@Composable
private fun attemptLine(attempt: EmergencyAttempt): String {
    val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(attempt.at))
    val call = attempt.kind == AttemptKind.CALL
    val id = when (attempt.outcome) {
        AttemptOutcome.APP_OPENED -> if (call) LocR.string.sk_em_st_call_opened else LocR.string.sk_em_st_sms_opened
        AttemptOutcome.COULD_NOT_OPEN -> if (call) LocR.string.sk_em_st_call_no_app else LocR.string.sk_em_st_sms_no_app
        AttemptOutcome.WORKER_SAYS_DONE -> if (call) LocR.string.sk_em_st_call_done else LocR.string.sk_em_st_sms_done
        AttemptOutcome.WORKER_SAYS_FAILED -> if (call) LocR.string.sk_em_st_call_failed else LocR.string.sk_em_st_sms_failed
        AttemptOutcome.QUEUED_FOR_SYNC -> return hcString(LocR.string.sk_em_st_queued, time)
    }
    return hcString(id, time, targetName(attempt.target))
}

/** Picks who the referral message is about before it is queued. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReferralMessageSheet(
    visits: List<VisitTask>,
    /** The ANM's number from Emergency contacts, if one was entered. The worker can change it. */
    initialNumber: String,
    onDismiss: () -> Unit,
    onQueue: (householdId: String, patientName: String, number: String) -> Unit
) {
    var selected by remember { mutableIntStateOf(-1) }
    var number by remember { mutableStateOf(initialNumber) }
    val notListed = hcString(LocR.string.sk_sms_not_listed)
    HcModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(hcString(LocR.string.sk_sms_for_whom), style = MaterialTheme.typography.headlineSmall)
            val choices = visits.map { "${it.memberName} · ${it.householdId}" } + notListed
            choices.forEachIndexed { index, label ->
                // The last row is "not listed", stored as -1.
                val value = if (index == visits.size) -1 else index
                SakhiCard(
                    modifier = Modifier.fillMaxWidth(),
                    border = if (selected == value) HcColors.Primary else HcColors.Border,
                    onClick = { selected = value },
                    padding = 8.dp
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selected == value, onClick = { selected = value })
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            OutlinedTextField(
                value = number,
                onValueChange = { text -> number = text.filter { it.isDigit() || it == '+' }.take(15) },
                label = { Text(hcString(LocR.string.sk_sms_number)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth()
            )
            SakhiButton(
                text = hcString(LocR.string.sk_sms_save),
                onClick = {
                    val visit = visits.getOrNull(selected)
                    onQueue(visit?.householdId.orEmpty(), visit?.memberName ?: notListed, number)
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
