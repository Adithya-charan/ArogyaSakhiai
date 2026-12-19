package com.hc05.companion

import android.app.Activity
import android.app.Instrumentation
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Debug
import android.os.SystemClock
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
import com.hc05.companion.emergency.EmergencyEventStore
import com.hc05.companion.emergency.readPhoneLink
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.Closeable
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import com.hc05.companion.core.localization.R as LocR

/**
 * The offline emergency screen on a real phone, in the side-by-side test build. It does not reset the app's data.
 *
 * Nothing in this class can ring or text anybody: every request to open a dialler or an SMS app is stopped inside the
 * test process before Android sees it. The 108 and 102 buttons are never tapped, and the only number used is 0000000000.
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 26)
class EmergencyOnDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = AppDriver()
    private val asked = CopyOnWriteArrayList<Intent>()
    @Volatile private var diallerMissing = false

    private val guard = object : Instrumentation.ActivityMonitor() {
        override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
            val outward = intent.action in setOf(Intent.ACTION_DIAL, Intent.ACTION_CALL, Intent.ACTION_SENDTO, Intent.ACTION_VIEW) ||
                intent.data?.scheme in setOf("tel", "sms", "smsto")
            if (!outward) return null
            asked += Intent(intent)
            if (diallerMissing) throw ActivityNotFoundException("test: this phone has no dialler")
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

    private fun openBleeding() {
        val before = events.events.value.size
        app.click(word(LocR.string.sk_emergency))
        app.click(word(LocR.string.sk_sign_bleeding))
        app.waitFor("the emergency to be saved") { events.events.value.size == before + 1 }
        app.waitFor("the red screen") { app.shows(word(LocR.string.sk_refer_title)) }
    }

    private fun withFakeAnm() {
        assertEquals(EmergencyContactsSaved, contacts.save(ContactRole.ANM, "Test ANM", "0000000000", "Test place").name)
    }

    @Test
    fun aDangerSignOpensTheRedScreenWithItsSectionAndIsSaved() {
        val started = SystemClock.uptimeMillis()
        openBleeding()
        app.report("EMERGENCY_SCREEN_MS_INCLUDING_TWO_TAPS ${SystemClock.uptimeMillis() - started}")
        assertTrue(app.screenText(), app.shows("ESC-2.1"))
        assertEquals("button", latest().source)
        assertEquals(listOf("ESC-2.1", "ESC-3.1"), latest().sections)
        assertTrue("nothing was opened just by showing the screen", asked.isEmpty())
    }

    @Test
    fun withNothingSetUpTheScreenSaysSo() {
        openBleeding()
        app.find(word(LocR.string.sk_em_places_none))
    }

    @Test
    fun theProtocolTextOpensFromThePhone() {
        openBleeding()
        app.click(word(LocR.string.sk_em_read_protocol))
        app.find("ESC-2.1 ·")
        app.find(word(LocR.string.sk_em_protocol_english))
    }

    @Test
    fun aCallThatDidNotConnectIsRecordedAsNotConnected() {
        withFakeAnm()
        openBleeding()
        val id = latest().id
        app.click(word(LocR.string.sk_em_call_role).format(word(LocR.string.sk_em_role_anm)))
        app.waitFor("the attempt to be saved") { latest().attempts.isNotEmpty() }

        assertEquals(1, asked.size)
        assertEquals(Intent.ACTION_DIAL, asked.single().action)
        assertEquals("tel:0000000000", asked.single().dataString)
        assertEquals(AttemptOutcome.APP_OPENED, latest().attempts.single().outcome)
        assertFalse("an opened dialler is not a connected call", latest().someoneTold)

        app.scrollToTop()
        app.click(word(LocR.string.sk_em_no_connected))
        app.waitFor("the answer to be saved") { latest().attempts.size == 2 }
        assertEquals(id, latest().id)
        assertEquals(AttemptOutcome.WORKER_SAYS_FAILED, latest().attempts.last().outcome)
        assertFalse(latest().someoneTold)
        app.find(word(LocR.string.sk_em_status_none))
    }

    @Test
    fun aDiallerThatCannotOpenIsRecordedAsFailed() {
        withFakeAnm()
        openBleeding()
        diallerMissing = true
        app.click(word(LocR.string.sk_em_call_role).format(word(LocR.string.sk_em_role_anm)))
        app.waitFor("the failure to be saved") { latest().attempts.isNotEmpty() }
        assertEquals(AttemptKind.CALL, latest().attempts.single().kind)
        assertEquals(AttemptOutcome.COULD_NOT_OPEN, latest().attempts.single().outcome)
        assertFalse(latest().someoneTold)
    }

    @Test
    fun anSmsAppThatCannotOpenIsRecordedAsFailed() {
        withFakeAnm()
        openBleeding()
        diallerMissing = true
        app.click(word(LocR.string.sk_em_text_role).format(word(LocR.string.sk_em_role_anm)))
        app.waitFor("the failure to be saved") { latest().attempts.isNotEmpty() }
        assertEquals(AttemptKind.SMS, latest().attempts.single().kind)
        assertEquals(AttemptOutcome.COULD_NOT_OPEN, latest().attempts.single().outcome)
    }

    @Test
    fun aTextIsOnlyADraftAndHoldsNoName() {
        withFakeAnm()
        openBleeding()
        app.click(word(LocR.string.sk_em_text_role).format(word(LocR.string.sk_em_role_anm)))
        app.waitFor("the attempt to be saved") { latest().attempts.isNotEmpty() }

        val intent = asked.single()
        assertEquals(Intent.ACTION_SENDTO, intent.action)
        val body = intent.getStringExtra("sms_body").orEmpty()
        assertTrue(body, body.startsWith("AarogyaMitra emergency referral. Danger sign ESC-2.1"))
        assertTrue(body, latest().id in body)
        app.households().forEach { assertFalse(body, it.headName.isNotBlank() && it.headName in body) }
        assertFalse("an opened SMS app is not a sent text", latest().someoneTold)
    }

    @Test
    fun whatWasSavedCanBeReadBackByANewStore() {
        openBleeding()
        val saved = latest()
        val reread = EmergencyEventStore(File(app.target.filesDir, "emergency/events.tsv"))
        assertEquals(saved, reread.get(saved.id))
    }

    @Test
    fun privacyAndDataOpensFromDevice() {
        app.click("Device")
        app.click(word(LocR.string.sk_privacy_title))
        app.find(word(LocR.string.sk_priv_stored_title))
        app.find(word(LocR.string.sk_priv_limits_title))
    }

    @Test
    fun emergencyContactsOpenFromDevice() {
        app.click("Device")
        app.click(word(LocR.string.sk_em_contacts_title))
        app.find(word(LocR.string.sk_em_role_anm))
    }

    @Test
    fun detectionTimeAndMemoryAreReported() {
        val engine = app.container.unifiedSafetyEngine
        val sentences = listOf(
            "she is pregnant and bleeding heavily", "the baby is not feeding", "bachche ko jhatke aa rahe hain",
            "newborn is breathing very fast", "how many ANC visits are needed", "when is the measles vaccine given"
        )
        fun check(text: String) = runBlocking { engine.evaluatePreInference(AssistantQuery(rawText = text, languageCode = "en")) }
        val firstStart = System.nanoTime()
        val first = check(sentences.first())
        val firstMs = (System.nanoTime() - firstStart) / 1e6
        assertTrue(first.toString(), first is SafetyPreCheckResult.EmergencyEscalation)
        repeat(30) { check(sentences[it % sentences.size]) }
        val times = (0 until 300).map { i ->
            val start = System.nanoTime()
            check(sentences[i % sentences.size])
            (System.nanoTime() - start) / 1e6
        }.sorted()
        app.report("DETECTION_MS first=%.1f p50=%.2f p95=%.2f max=%.1f n=%d".format(firstMs, times[149], times[284], times.last(), times.size))
        app.report("PSS_MB ${Debug.getPss() / 1024}")
        app.report("PHONE_LINK ${app.target.readPhoneLink()}")
        InstrumentationRegistry.getArguments().getString("expectLink")?.let {
            assertEquals(it, app.target.readPhoneLink().name)
        }
    }

    private companion object {
        const val EmergencyContactsSaved = "SAVED"
    }
}
