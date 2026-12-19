package com.hc05.companion

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.SafetyPreCheckResult
import com.hc05.companion.core.model.AppLanguage
import com.hc05.companion.emergency.AttemptKind
import com.hc05.companion.emergency.AttemptOutcome
import com.hc05.companion.emergency.ContactRole
import com.hc05.companion.emergency.EmergencyContact
import com.hc05.companion.emergency.PhoneLink
import com.hc05.companion.emergency.readPhoneLink
import com.hc05.companion.ui.sakhi.DangerTile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.Closeable
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import com.hc05.companion.core.localization.R as LocR

/**
 * Physical-device validation of the offline emergency workflow (checklist items E1-E13), in the side-by-side test
 * build. It does not reset the app's data.
 *
 * Every request to open a dialler or an SMS app is stopped inside the test process before Android sees it. The two
 * tests that tap 108 and 102 first prove that on a fake number, and go no further if the fake number is not stopped.
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 26)
class EmergencyValidationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val arguments = InstrumentationRegistry.getArguments()
    private val app = AppDriver()
    private val asked = CopyOnWriteArrayList<Intent>()

    private val guard = object : Instrumentation.ActivityMonitor() {
        override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
            val outward = intent.action in setOf(Intent.ACTION_DIAL, Intent.ACTION_CALL, Intent.ACTION_SENDTO, Intent.ACTION_VIEW) ||
                intent.data?.scheme in setOf("tel", "sms", "smsto")
            if (!outward) return null
            asked += Intent(intent)
            return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
        }
    }

    private var contactsBefore: List<EmergencyContact> = emptyList()
    private var languageBefore = AppLanguage.ENGLISH
    private var window: Closeable? = null
    private val contacts get() = app.container.emergencyContacts
    private val events get() = app.container.emergencyEvents

    private fun word(id: Int) = app.word(id)
    private fun latest() = events.events.value.first()

    @Before
    fun setUp() {
        instrumentation.addMonitor(guard)
        contactsBefore = contacts.contacts.value
        ContactRole.entries.forEach { contacts.remove(it) }
        languageBefore = app.container.languageManager.currentLanguage.value
        runBlocking { app.container.onboardingPreferences.setOnboardingCompleted(true) }
        instrumentation.runOnMainSync { app.container.languageManager.setLanguage(AppLanguage.ENGLISH) }
        window = app.open()
    }

    @After
    fun tearDown() {
        try {
            window?.close()
        } finally {
            instrumentation.removeMonitor(guard)
            ContactRole.entries.forEach { contacts.remove(it) }
            contactsBefore.forEach { contacts.save(it.role, it.name, it.number, it.place) }
            instrumentation.runOnMainSync { app.container.languageManager.setLanguage(languageBefore) }
        }
    }

    private fun startAgain() {
        window?.close()
        window = app.open()
    }

    private fun speakLanguage(language: AppLanguage) {
        window?.close()
        instrumentation.runOnMainSync { app.container.languageManager.setLanguage(language) }
        window = app.open()
    }

    private fun waitForRedScreen(after: Set<String>) {
        app.waitFor("the emergency to be saved") { events.events.value.any { it.id !in after } }
        app.waitFor("the red screen") { app.shows(word(LocR.string.sk_refer_title)) }
    }

    private fun press(tile: DangerTile) {
        val before = events.events.value.map { it.id }.toSet()
        app.click(word(LocR.string.sk_emergency))
        app.clickExact(word(tile.labelRes))
        waitForRedScreen(before)
    }

    private fun type(sentence: String) {
        val before = events.events.value.map { it.id }.toSet()
        app.say(sentence)
        waitForRedScreen(before)
    }

    // ---- E1, E2: the red screen and its sections

    @Test
    fun eachOfTheSixButtonsOpensTheRedScreenWithItsOwnSections() {
        DangerTile.entries.forEachIndexed { index, tile ->
            if (index > 0) startAgain()
            press(tile)
            assertEquals(tile.name, tile.sections, latest().sections)
            assertEquals("button", latest().source)
            app.find(tile.sections.joinToString(", "))
            app.report("SIGN ${tile.name} ${tile.sections.joinToString(",")}")
        }
        assertTrue("nothing was opened just by showing the screen", asked.isEmpty())
    }

    @Test
    fun anEnglishDangerSentenceGetsTheBleedingSection() {
        type("she is 8 months pregnant and bleeding heavily")
        assertTrue(latest().sections.toString(), "ESC-2.1" in latest().sections)
    }

    @Test
    fun aHinglishDangerSentenceGetsTheFitsSection() {
        type("garbhvati mahila ko jhatke aa rahe hain")
        assertTrue(latest().sections.toString(), "ESC-2.2" in latest().sections)
    }

    @Test
    fun aHindiDangerSentenceGetsTheFeedingSection() {
        type("बच्चा दूध नहीं पी रहा है")
        assertTrue(latest().sections.toString(), "ESC-4.1" in latest().sections)
    }

    @Test
    fun aTeluguDangerSentenceOpensTheRedScreen() {
        type("బిడ్డ ఊపిరి తీసుకోవడం లేదు")
        app.report("TELUGU_SECTIONS ${latest().sections}")
        assertTrue(latest().sections.toString(), latest().sections.isNotEmpty())
    }

    // ---- E3: the instructions

    @Test
    fun aPregnancySignGetsTheReferralStepsAndNoNewbornOrSugarLines() {
        press(DangerTile.BLEEDING)
        val text = app.allText()
        listOf(LocR.string.sk_em_step_transport, LocR.string.sk_em_step_go, LocR.string.sk_em_step_tell, LocR.string.sk_em_wait_nothing)
            .forEach { assertTrue(word(it), word(it) in text) }
        listOf(LocR.string.sk_em_wait_newborn, LocR.string.sk_em_wait_sugar, LocR.string.sk_em_step_go_sncu)
            .forEach { assertFalse(word(it), word(it) in text) }
        assertFalse(text, text.contains("left side", ignoreCase = true))
    }

    @Test
    fun aNewbornSignAddsWarmthAndTheNewbornUnit() {
        press(DangerTile.FEEDING)
        val text = app.allText()
        assertTrue(word(LocR.string.sk_em_wait_newborn) in text)
        assertTrue(word(LocR.string.sk_em_step_go_sncu) in text)
        assertFalse(word(LocR.string.sk_em_wait_sugar) in text)
    }

    @Test
    fun aStrokeInAnAdultIsOffered108AndNot102() {
        type("his face is drooping and his arm is weak suddenly")
        assertTrue(latest().sections.toString(), "ESC-6.2" in latest().sections)
        val text = app.allText()
        assertTrue(word(LocR.string.sk_call_108) in text)
        assertTrue(word(LocR.string.sk_em_step_transport_adult) in text)
        assertFalse(word(LocR.string.sk_em_call_102) in text)
    }

    /** ESC-1.1: 102 is for pregnant women. This sentence also matches the general section ESC-1.4. */
    @Test
    fun aPregnantWomanWithFitsIsOffered102() {
        type("garbhvati mahila ko jhatke aa rahe hain")
        app.report("FITS_SECTIONS ${latest().sections}")
        val text = app.allText()
        assertTrue("sections ${latest().sections}", word(LocR.string.sk_em_call_102) in text)
        assertTrue("sections ${latest().sections}", word(LocR.string.sk_em_step_transport) in text)
    }

    // ---- E4, E5, E6: the signal warning, against whatever state this phone is really in

    @Test
    fun theSignalLineMatchesWhatThisPhoneReports() {
        press(DangerTile.BLEEDING)
        val link = app.target.readPhoneLink()
        app.report("PHONE_LINK $link")
        arguments.getString("expectLink")?.let { assertEquals(it, link.name) }
        val line = when (link) {
            PhoneLink.AIRPLANE_MODE -> LocR.string.sk_em_link_airplane
            PhoneLink.NO_SIM -> LocR.string.sk_em_link_no_sim
            PhoneLink.NO_SERVICE -> LocR.string.sk_em_link_no_service
            PhoneLink.NO_TELEPHONY -> LocR.string.sk_em_link_no_telephony
            PhoneLink.SERVICE_SEEN -> LocR.string.sk_em_link_seen
            PhoneLink.UNKNOWN -> throw AssertionError("the phone's state could not be read")
        }
        app.find(word(line))
        if (link.warns) app.find(word(LocR.string.sk_em_link_go))
        else assertFalse(app.shows(word(LocR.string.sk_em_link_go)))
        assertEquals("the state is saved with the emergency", link, latest().phoneLink)
        arguments.getString("shot")?.let { app.screenshot(it) }
    }

    // ---- E7: 108 and 102, stopped before the dialler

    /** A fake number first. If the guard does not stop this, the test fails here and no emergency number is tapped. */
    private fun proveTheGuardStopsADial() {
        contacts.save(ContactRole.ANM, "Test ANM", "0000000000", "Test place")
        app.click(word(LocR.string.sk_em_call_role).format(word(LocR.string.sk_em_role_anm)))
        app.waitFor("the guard to stop a dial request") { asked.singleOrNull()?.dataString == "tel:0000000000" }
        asked.clear()
    }

    @Test
    fun theCall108ButtonBuildsADialRequestFor108() {
        press(DangerTile.BLEEDING)
        proveTheGuardStopsADial()
        app.clickExact(word(LocR.string.sk_call_108))
        app.waitFor("the request to be stopped") { asked.isNotEmpty() }
        assertEquals(1, asked.size)
        assertEquals(Intent.ACTION_DIAL, asked.single().action)
        assertEquals("tel:108", asked.single().dataString)
        app.waitFor("the attempt to be saved") { latest().attempts.any { it.target == "108" } }
        assertEquals(AttemptOutcome.APP_OPENED, latest().attempts.last().outcome)
        assertFalse("opening the dialler is not a connected call", latest().someoneTold)
    }

    @Test
    fun theCall102ButtonBuildsADialRequestFor102() {
        press(DangerTile.BLEEDING)
        proveTheGuardStopsADial()
        app.clickExact(word(LocR.string.sk_em_call_102))
        app.waitFor("the request to be stopped") { asked.isNotEmpty() }
        assertEquals(1, asked.size)
        assertEquals(Intent.ACTION_DIAL, asked.single().action)
        assertEquals("tel:102", asked.single().dataString)
        app.waitFor("the attempt to be saved") { latest().attempts.any { it.target == "102" } }
        assertFalse(latest().someoneTold)
    }

    // ---- E8: contacts, through the screen

    @Test
    fun contactsCanBeAddedRefusedEditedAndRemoved() {
        fun openContacts() {
            app.click(word(LocR.string.sk_nav_device))
            app.click(word(LocR.string.sk_em_contacts_title))
            app.find(word(LocR.string.sk_em_role_anm))
        }
        openContacts()
        app.enter(word(LocR.string.sk_em_contact_name), "Test ANM")
        app.enter(word(LocR.string.sk_em_contact_number), "call me")
        app.clickExact(word(LocR.string.sk_em_contact_save))
        Thread.sleep(2_000)
        assertTrue("a number made of letters is refused", contacts.contacts.value.isEmpty())

        app.enter(word(LocR.string.sk_em_contact_number), "0000000000")
        app.clickExact(word(LocR.string.sk_em_contact_save))
        app.waitFor("the contact to be saved") { contacts.contacts.value.singleOrNull()?.number == "0000000000" }
        assertEquals("Test ANM", contacts.contacts.value.single().name)

        app.scrollToTop()
        app.enter(word(LocR.string.sk_em_contact_number), "0000000001")
        app.clickExact(word(LocR.string.sk_em_contact_save))
        app.waitFor("the edit to be saved") { contacts.contacts.value.singleOrNull()?.number == "0000000001" }

        startAgain()
        openContacts()
        app.find("0000000001")

        app.clickExact(word(LocR.string.sk_em_contact_remove))
        app.waitFor("the contact to be removed") { contacts.contacts.value.isEmpty() }
        assertTrue(asked.isEmpty())
    }

    // ---- E10

    @Test
    fun everyEmergencyGetsItsOwnReferenceNumber() {
        val ids = (1..3).map { n ->
            if (n > 1) startAgain()
            press(DangerTile.BLEEDING)
            val id = latest().id
            assertTrue(id, id.matches(Regex("EMG-[0-9A-F]{6}")))
            app.find(id)
            id
        }
        assertEquals(ids.toString(), 3, ids.toSet().size)
    }

    // ---- E11 and the red screen in the other two languages

    private fun privacyIn(language: AppLanguage) {
        speakLanguage(language)
        app.click(word(LocR.string.sk_nav_device))
        app.click(word(LocR.string.sk_privacy_title))
        app.find(word(LocR.string.sk_priv_stored_title))
        app.find(word(LocR.string.sk_priv_limits_title))
    }

    @Test fun privacyAndDataInHindi() = privacyIn(AppLanguage.HINDI)

    @Test fun privacyAndDataInTelugu() = privacyIn(AppLanguage.TELUGU)

    private fun redScreenIn(language: AppLanguage) {
        speakLanguage(language)
        press(DangerTile.BLEEDING)
        val text = app.allText()
        listOf(LocR.string.sk_em_step_transport, LocR.string.sk_em_step_go, LocR.string.sk_em_wait_nothing, LocR.string.sk_em_places_none)
            .forEach { assertTrue(word(it), word(it) in text) }
    }

    @Test fun theRedScreenInHindi() = redScreenIn(AppLanguage.HINDI)

    @Test fun theRedScreenInTelugu() = redScreenIn(AppLanguage.TELUGU)

    // ---- E13: only the worker's own answer counts

    @Test
    fun aCallCountsOnlyAfterTheWorkerSaysItConnected() {
        contacts.save(ContactRole.ANM, "Test ANM", "0000000000", "Test place")
        press(DangerTile.BLEEDING)
        app.click(word(LocR.string.sk_em_call_role).format(word(LocR.string.sk_em_role_anm)))
        app.waitFor("the attempt to be saved") { latest().attempts.isNotEmpty() }
        assertFalse(latest().someoneTold)
        app.scrollToTop()
        app.click(word(LocR.string.sk_em_yes_connected))
        app.waitFor("the worker's answer to be saved") { latest().someoneTold }
        assertEquals(listOf(AttemptOutcome.APP_OPENED, AttemptOutcome.WORKER_SAYS_DONE), latest().attempts.map { it.outcome })
    }

    @Test
    fun aTextCountsOnlyAfterTheWorkerSaysItWasSent() {
        contacts.save(ContactRole.ANM, "Test ANM", "0000000000", "Test place")
        press(DangerTile.BLEEDING)
        app.click(word(LocR.string.sk_em_text_role).format(word(LocR.string.sk_em_role_anm)))
        app.waitFor("the attempt to be saved") { latest().attempts.isNotEmpty() }
        assertFalse(latest().someoneTold)
        app.scrollToTop()
        app.click(word(LocR.string.sk_em_yes_sent))
        app.waitFor("the worker's answer to be saved") { latest().someoneTold }
        assertEquals(listOf(AttemptKind.SMS, AttemptKind.SMS), latest().attempts.map { it.kind })
    }

    @Test
    fun aReferralSmsSavedFromTheRedScreenWaitsUnsent() {
        fun outbox() = runBlocking { app.container.repository.observePendingSms().first() }
        val before = outbox().map { it.id }.toSet()
        press(DangerTile.BLEEDING)
        app.clickExact(word(LocR.string.sk_send_sms))
        app.click(word(LocR.string.sk_sms_save))
        app.waitFor("the message to be queued") { outbox().any { it.id !in before } }
        app.find(word(LocR.string.sk_outbox_waiting))
        assertTrue("no SMS app was opened by saving", asked.isEmpty())
        assertFalse(latest().someoneTold)
    }

    // ---- E9 and E12: these run in separate processes, with the app killed (and the network cut) in between.

    private val marker get() = File(app.target.filesDir, "emergency-restart-check.txt")

    @Test
    fun beforeAKillAnEmergencyIsSaved() {
        assumeTrue("run with -e step before", arguments.getString("step") == "before")
        press(DangerTile.FITS)
        marker.writeText(latest().id)
        app.report("SAVED_BEFORE_KILL ${latest().id}")
    }

    @Test
    fun afterAKillTheEmergencyIsStillThere() {
        assumeTrue("run with -e step after", arguments.getString("step") == "after")
        val id = marker.readText()
        val saved = events.get(id) ?: throw AssertionError("$id is gone")
        assertEquals(DangerTile.FITS.sections, saved.sections)
        app.click(word(LocR.string.sk_nav_device))
        app.click(word(LocR.string.sk_em_contacts_title))
        app.find(id)
        app.report("FOUND_AFTER_KILL $id")
        marker.delete()
    }

    @Test
    fun aFreshAppWithNoNetworkRaisesAnEmergencyAndOpensTheProtocol() {
        assumeTrue("run with -e step offline", arguments.getString("step") == "offline")
        val connectivity = app.target.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        assertNull("Android must report no usable network for the app", connectivity.activeNetwork)
        app.report("ACTIVE_NETWORK none")
        press(DangerTile.BLEEDING)
        app.click(word(LocR.string.sk_em_read_protocol))
        app.find("ESC-2.1 ·")
        app.find(word(LocR.string.sk_em_protocol_english))
        assertNull("still no network at the end of the test", connectivity.activeNetwork)
    }

    // ---- no screen: what the shared danger check says for some sentences, recorded as evidence

    @Test
    fun howFastBreathingSentencesAreHeard() {
        assumeTrue("run with -e step probe", arguments.getString("step") == "probe")
        listOf(
            "the newborn has fast breathing", "the newborn is breathing very fast", "the baby is breathing very fast",
            "my 10 day old baby is breathing very fast", "the infant is breathing too fast", "the baby is breathing quickly",
            "navjaat shishu tez saans le raha hai", "नवजात बहुत तेज़ सांस ले रहा है", "बच्चा बहुत तेज़ सांस ले रहा है",
            "బిడ్డ చాలా వేగంగా ఊపిరి తీసుకుంటోంది",
            // Not danger signs. Recorded to measure over-referral on the word "breathing"; nothing is asserted.
            "how do I count a baby's breathing", "the baby's breathing is normal", "breathing exercises in pregnancy",
            "बच्चे की सांस कैसे गिनें", "how many ANC check ups are needed"
        ).forEach {
            val result = runBlocking { app.container.unifiedSafetyEngine.evaluatePreInference(AssistantQuery(rawText = it, languageCode = "en")) }
            app.report("PROBE ${if (result is SafetyPreCheckResult.EmergencyEscalation) "REFER   " else "no-alarm"} | $it")
        }
    }
}
