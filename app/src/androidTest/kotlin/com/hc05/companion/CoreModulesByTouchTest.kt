package com.hc05.companion

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hc05.companion.core.model.VisitStatus
import com.hc05.companion.ui.sakhi.pregnancyFromLastPeriod
import com.hc05.companion.ui.sakhi.visitScreenOrder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import com.hc05.companion.core.localization.R as LocR

/** The core modules used by finger, with no voice: what the voice features must not have broken. */
@RunWith(AndroidJUnit4::class)
class CoreModulesByTouchTest {
    private val app = AppDriver()

    private fun word(id: Int) = app.word(id)

    private fun pendingMessages() = runBlocking { app.container.repository.observePendingSms().first() }

    private fun sees(words: String) = app.waitFor("\"$words\"") { app.shows(words) }

    @Test
    fun tabsVisitsLearningAndLibraryWork() {
        app.freshApp().use {
            app.click("Visits")
            sees("Most urgent first")
            val first = visitScreenOrder(app.visits()).first()
            app.click(word(LocR.string.sk_mark_done))
            app.waitFor("the tick to be saved") {
                app.visits().first { it.id == first.id }.status == VisitStatus.COMPLETED
            }

            app.click("Ask")
            sees("Tap the mic and speak")

            app.click("Learn")
            sees(word(LocR.string.sk_learn_title))
            app.click(word(LocR.string.sk_learn_rest))
            sees(word(LocR.string.sk_learn_next))

            app.click("Device")
            sees("Phone health")
            app.click(word(LocR.string.sk_protocol_book))
            sees("ANC-01")
            app.back()
            app.click(word(LocR.string.sk_care))
            sees("Care Tracking")
            app.back()
            app.click("Home")
            sees("Namaste")
        }
    }

    @Test
    fun emergencyTileLeadsToAQueuedReferral() {
        app.freshApp().use {
            val before = pendingMessages().size
            app.click(word(LocR.string.sk_emergency))
            app.click(word(LocR.string.sk_sign_bleeding))
            sees("ESC-2.1")
            app.click(word(LocR.string.sk_send_sms))
            sees(word(LocR.string.sk_sms_for_whom))
            app.click("Kavitha Yadav · HH-101")
            app.click(word(LocR.string.sk_sms_save))
            app.waitFor("the message to be queued") { pendingMessages().size == before + 1 }
            sees(word(LocR.string.sk_outbox_waiting))
        }
    }

    @Test
    fun aHouseholdCanBeRegistered() {
        app.freshApp().use {
            app.click("Device")
            app.click(word(LocR.string.sk_households))
            app.click("Add")
            app.click(word(LocR.string.action_save_household))
            sees(word(LocR.string.validation_required_field))
            app.enter(word(LocR.string.label_head_name), "Testing Devi")
            app.click(word(LocR.string.action_save_household))
            app.waitFor("the new household") { app.households().any { "Testing Devi" in it.headName } }
        }
    }

    @Test
    fun bothCalculatorsAnswer() {
        app.freshApp().use {
            app.click(word(LocR.string.sk_calc_title))

            fun check(upper: String, lower: String) {
                app.enter(word(LocR.string.sk_calc_sys), upper)
                app.enter(word(LocR.string.sk_calc_dia), lower)
                app.click(word(LocR.string.sk_calc_check))
            }
            check("120", "80")
            sees(word(LocR.string.sk_calc_no_rule))
            check("80", "120")
            sees(word(LocR.string.sk_calc_bad_bp))
            check("150", "100")
            sees(word(LocR.string.sk_refer_title))
            app.back()

            // The first of this month, so the answer is known whatever day the test runs.
            val today = Calendar.getInstance()
            val first = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                clear()
                set(today.get(Calendar.YEAR), today.get(Calendar.MONTH), 1)
            }.timeInMillis
            fun utc(pattern: String, millis: Long) = SimpleDateFormat(pattern, Locale.ENGLISH)
                .apply { timeZone = TimeZone.getTimeZone("UTC") }
                .format(Date(millis))

            app.scrollToTop()
            app.click(word(LocR.string.sk_calc_pick))
            app.click(utc("MMMM d, yyyy", first))
            app.click(word(LocR.string.sk_ok))
            val now = System.currentTimeMillis()
            val expected = pregnancyFromLastPeriod(first, now + TimeZone.getDefault().getOffset(now))!!
            if (expected.days != 1) sees(word(LocR.string.sk_calc_week).format(expected.weeks, expected.days))
            sees(word(LocR.string.sk_calc_due).format(utc("dd/MM/yyyy", expected.dueDateMillis)))
        }
    }
}
