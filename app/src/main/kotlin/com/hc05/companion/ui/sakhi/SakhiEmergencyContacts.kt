package com.hc05.companion.ui.sakhi

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString
import com.hc05.companion.emergency.ContactRole
import com.hc05.companion.emergency.EmergencyContact
import com.hc05.companion.emergency.EmergencyContactsStore
import com.hc05.companion.emergency.EmergencyContactsStore.SaveResult
import com.hc05.companion.emergency.EmergencyEventStore
import java.text.DateFormat
import java.util.Date

fun ContactRole.labelRes(): Int = when (this) {
    ContactRole.ANM -> LocR.string.sk_em_role_anm
    ContactRole.MEDICAL_OFFICER -> LocR.string.sk_em_role_mo
    ContactRole.PHC -> LocR.string.sk_em_role_phc
    ContactRole.HOSPITAL -> LocR.string.sk_em_role_hospital
}

/** Where the worker keeps the numbers and places for an emergency, and sees the emergencies saved on this phone. */
@Composable
fun SakhiEmergencyContactsScreen(
    contactsStore: EmergencyContactsStore,
    eventStore: EmergencyEventStore,
    onBack: () -> Unit
) {
    val contacts by contactsStore.contacts.collectAsStateWithLifecycle()
    val events by eventStore.events.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().background(HcColors.Background).statusBarsPadding().navigationBarsPadding().imePadding()
    ) {
        SakhiTopBar(onBack = onBack, title = hcString(LocR.string.sk_em_contacts_title))
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(hcString(LocR.string.sk_em_contacts_intro), style = MaterialTheme.typography.bodyLarge)
            ContactRole.entries.forEach { role ->
                ContactCard(role, contacts.firstOrNull { it.role == role }, contactsStore)
            }
            Spacer(Modifier.height(4.dp))
            Text(hcString(LocR.string.sk_em_history_title), style = MaterialTheme.typography.headlineSmall)
            if (events.isEmpty()) Text(hcString(LocR.string.sk_em_history_none), style = MaterialTheme.typography.bodyMedium)
            events.take(50).forEach { event ->
                SakhiCard(modifier = Modifier.fillMaxWidth(), padding = 12.dp) {
                    Text(
                        "${event.id} · ${event.sections.joinToString(", ")}",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(event.createdAt)),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        hcString(if (event.someoneTold) LocR.string.sk_em_history_told else LocR.string.sk_em_history_not_told),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (event.someoneTold) HcColors.TextSecondary else HcColors.Urgent
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ContactCard(role: ContactRole, saved: EmergencyContact?, store: EmergencyContactsStore) {
    val context = LocalContext.current
    var name by rememberSaveable(saved?.savedAt) { mutableStateOf(saved?.name.orEmpty()) }
    var number by rememberSaveable(saved?.savedAt) { mutableStateOf(saved?.number.orEmpty()) }
    var place by rememberSaveable(saved?.savedAt) { mutableStateOf(saved?.place.orEmpty()) }
    val messages = mapOf(
        SaveResult.SAVED to hcString(LocR.string.sk_em_contact_saved),
        SaveResult.BAD_NUMBER to hcString(LocR.string.sk_em_contact_bad_number),
        SaveResult.EMPTY to hcString(LocR.string.sk_em_contact_empty),
        SaveResult.STORAGE_FAILED to hcString(LocR.string.sk_em_contact_failed)
    )
    fun say(result: SaveResult) = Toast.makeText(context, messages.getValue(result), Toast.LENGTH_SHORT).show()

    SakhiCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
        Text(hcString(role.labelRes()), style = MaterialTheme.typography.titleMedium, color = HcColors.Primary)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(80) },
            label = { Text(hcString(LocR.string.sk_em_contact_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("contact_name_${role.name}")
        )
        OutlinedTextField(
            value = number,
            onValueChange = { number = it.take(24) },
            label = { Text(hcString(LocR.string.sk_em_contact_number)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth().testTag("contact_number_${role.name}")
        )
        OutlinedTextField(
            value = place,
            onValueChange = { place = it.take(200) },
            label = { Text(hcString(LocR.string.sk_em_contact_place)) },
            modifier = Modifier.fillMaxWidth().testTag("contact_place_${role.name}")
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SakhiButton(
                text = hcString(LocR.string.sk_em_contact_save),
                onClick = { say(store.save(role, name, number, place)) },
                modifier = Modifier.weight(1f)
            )
            if (saved != null) {
                SakhiButton(
                    text = hcString(LocR.string.sk_em_contact_remove),
                    onClick = { store.remove(role) },
                    style = SakhiButtonStyle.Secondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
