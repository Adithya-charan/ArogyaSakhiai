package com.hc05.companion

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hc05.companion.core.model.AppLanguage
import com.hc05.companion.core.model.ThemePreference
import com.hc05.companion.core.model.VisitStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Run in its own `am instrument` call after VoiceAppTest.voiceChangesReachTheDatabase, so the app's
 * process has been stopped in between:
 *   adb shell am instrument -w -e class com.hc05.companion.VoiceAfterRestartTest -e afterRestart true ...
 */
@RunWith(AndroidJUnit4::class)
class VoiceAfterRestartTest {

    @Test
    fun whatWasSavedByVoiceIsStillThere() {
        val arguments = androidx.test.platform.app.InstrumentationRegistry.getArguments()
        assumeTrue("only meaningful after a restart", arguments.getString("afterRestart") == "true")
        val app = AppDriver()
        val expected = app.target.getSharedPreferences(EXPECTED_AFTER_RESTART, Context.MODE_PRIVATE)
        val today = expected.getLong("day", -1)
        assertTrue("run voiceChangesReachTheDatabase first", today > 0)

        app.open().use {
            val visits = app.visits()
            val kavitha = visits.first { it.id == "V-201" }
            assertEquals("128/82", kavitha.recordedBp)
            assertEquals(VisitStatus.COMPLETED, kavitha.status)
            assertEquals(today + 1, visits.first { it.id == "V-203" }.dueEpochDay)
            val lakshmi = visits.filter { it.householdId == "HH-103" }
            assertEquals(expected.getInt("lakshmiVisits", -1), lakshmi.size)
            assertTrue(lakshmi.any { it.dueEpochDay == today + 7 })
            assertEquals(AppLanguage.TELUGU, app.container.languageManager.currentLanguage.value)
            assertEquals(ThemePreference.DARK, app.container.themePreferences.themePreference.value)
        }
    }
}
