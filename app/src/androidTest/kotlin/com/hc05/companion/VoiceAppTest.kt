package com.hc05.companion

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hc05.companion.core.model.AppLanguage
import com.hc05.companion.core.model.ThemePreference
import com.hc05.companion.core.model.VisitStatus
import com.hc05.companion.core.model.localEpochDay
import com.hc05.companion.ui.sakhi.visitScreenOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.hc05.companion.core.localization.R as LocR

internal const val EXPECTED_AFTER_RESTART = "voice_expected_after_restart"

/** Voice commands against the real screens and database, typed into Sakhi's box. */
@RunWith(AndroidJUnit4::class)
class VoiceAppTest {
    private val app = AppDriver()

    @Test
    fun browsingFollowsTheSpecExample() {
        app.freshApp().use {
            val second = visitScreenOrder(app.visits())[1]
            app.say("Show me today's visits.")
            app.waitFor("the visit list") { app.shows(visitScreenOrder(app.visits()).first().memberName) }
            app.say("Show only overdue ones.")
            app.say("Show all.")
            app.say("Open the second record.")
            app.waitFor("household ${second.householdId}") {
                app.shows(second.householdId) && app.shows(second.householdHeadName)
            }
            app.say("Go back.")
            app.waitFor("the visit list again") { app.shows(visitScreenOrder(app.visits()).first().memberName) }

            app.say("कुटुंब नहीं, परिवार रजिस्टर खोलो")
            app.waitFor("the household register") { app.shows("HH-101") }
            app.say("లక్ష్మి కుటుంబం తెరవండి")
            app.waitFor("Lakshmi's page") { app.shows("HH-103") && app.shows("Lakshmi Narayana") }
        }
    }

    @Test
    fun voiceChangesReachTheDatabase() {
        app.freshApp().use {
            val today = localEpochDay()
            fun visit(id: String) = app.visits().first { it.id == id }

            app.say("record BP 128 over 82 for Kavitha")
            assertEquals("saved before yes", "", visit("V-201").recordedBp)
            app.confirm("yes")
            app.waitFor("the reading to be stored") { visit("V-201").recordedBp == "128/82" }

            app.say("कविता की विजिट पूरी करो")
            assertEquals(VisitStatus.PENDING, visit("V-201").status)
            app.confirm("हाँ")
            app.waitFor("the visit to be completed") { visit("V-201").status == VisitStatus.COMPLETED }

            val before = app.visits().count { it.householdId == "HH-103" }
            app.say("schedule a follow up for Lakshmi next week")
            app.confirm("yes")
            app.waitFor("the follow-up a week away") {
                val lakshmi = app.visits().filter { it.householdId == "HH-103" }
                lakshmi.size == before + 1 && lakshmi.any { it.dueEpochDay == today + 7 }
            }

            app.say("స్వాతి విజిట్ రేపటికి వాయిదా వేయండి")
            app.confirm("అవును")
            app.waitFor("Swathi's visit moved to tomorrow") { visit("V-203").dueEpochDay == today + 1 }

            app.say("डार्क मोड चालू करो")
            app.confirm("हाँ")
            app.waitFor("the dark theme") { app.container.themePreferences.themePreference.value == ThemePreference.DARK }

            app.say("change language to Telugu")
            app.confirm("yes")
            app.waitFor("Telugu") { app.container.languageManager.currentLanguage.value == AppLanguage.TELUGU }
            app.waitFor("the app in Telugu") { app.shows(app.word(LocR.string.vn_close)) }

            app.target.getSharedPreferences(EXPECTED_AFTER_RESTART, Context.MODE_PRIVATE).edit()
                .putLong("day", today)
                .putInt("lakshmiVisits", before + 1)
                .commit()
        }
    }

    @Test
    fun sayingNoSavesNothing() {
        app.freshApp().use {
            val before = app.visits()
            app.say("mark Kavitha's visit as done")
            app.confirm("no")
            app.say("record BP 150 over 95 for Diya")
            app.say("open outbox")
            app.say("yes")
            assertEquals(before, app.visits())
        }
    }

    @Test
    fun aDangerSignOpensTheReferralAndAMedicineQuestionIsRefused() {
        app.freshApp().use {
            app.say("she is bleeding heavily")
            app.waitFor("the emergency referral") { app.shows("108") }
            app.back()
            app.say("which antibiotic should I give the child")
            app.waitFor("the refusal") { app.shows("PHC") }
            assertTrue("a dose was shown", !app.screenText().contains(" mg"))
        }
    }
}
