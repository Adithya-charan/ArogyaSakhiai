package com.hc05.companion

import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.SafetyPreCheckResult
import com.hc05.companion.core.ai.runtime.ProtocolDrivenSafetyEngine
import com.hc05.companion.ui.sakhi.PracticeSchedule
import com.hc05.companion.ui.sakhi.Review
import com.hc05.companion.ui.sakhi.bloodPressureFacts
import com.hc05.companion.ui.sakhi.pregnancyFromLastPeriod
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val DAY = 86_400_000L
private const val TODAY = 20_000 * DAY

class FieldMathTest {

    @Test
    fun pregnancyWeek_dueDateAndCheckUpWindow() {
        val thirtyWeeks = pregnancyFromLastPeriod(TODAY - 213 * DAY, TODAY)!!
        assertEquals(30, thirtyWeeks.weeks)
        assertEquals(3, thirtyWeeks.days)
        assertEquals(TODAY + 67 * DAY, thirtyWeeks.dueDateMillis)
        assertEquals(28..34, thirtyWeeks.checkUp)
        assertTrue(thirtyWeeks.checkUpIsNow)

        val thirteenWeeks = pregnancyFromLastPeriod(TODAY - 91 * DAY, TODAY)!!
        assertEquals(14..26, thirteenWeeks.checkUp)
        assertFalse(thirteenWeeks.checkUpIsNow)

        assertNull(pregnancyFromLastPeriod(TODAY - 41 * 7 * DAY, TODAY)!!.checkUp)
        assertNull(pregnancyFromLastPeriod(TODAY + DAY, TODAY))
        assertNull(pregnancyFromLastPeriod(TODAY - 400 * DAY, TODAY))
    }

    @Test
    fun bloodPressure_isJudgedByTheSafetyEngine() = runBlocking {
        val engine = ProtocolDrivenSafetyEngine(hasVerifiedCorpusProvider = { true })
        suspend fun refers(upper: Int, lower: Int): Boolean =
            engine.evaluatePreInference(AssistantQuery(bloodPressureFacts(upper, lower, true)!!, "en")) is
                SafetyPreCheckResult.EmergencyEscalation

        assertTrue(refers(150, 95))
        assertTrue(refers(140, 90))
        assertFalse(refers(118, 76))
        assertNull(bloodPressureFacts(80, 120, true))
        assertNull(bloodPressureFacts(0, 0, false))
    }

    @Test
    fun missedCase_comesBackAfterTwoDaysThenSeven() {
        val missed = PracticeSchedule.afterAnswer(null, correct = false, nowMillis = TODAY)!!
        assertEquals(Review(1, TODAY + 2 * DAY), missed)
        assertEquals(missed, PracticeSchedule.afterAnswer(missed, correct = true, nowMillis = TODAY + DAY))

        val second = PracticeSchedule.afterAnswer(missed, correct = true, nowMillis = TODAY + 2 * DAY)!!
        assertEquals(Review(2, TODAY + 9 * DAY), second)
        assertNull(PracticeSchedule.afterAnswer(second, correct = true, nowMillis = TODAY + 9 * DAY))

        val plan = mapOf(4 to missed)
        assertEquals(1, PracticeSchedule.nextCase(0, 6, plan, TODAY + DAY))
        assertEquals(4, PracticeSchedule.nextCase(0, 6, plan, TODAY + 2 * DAY))
        assertEquals(plan, PracticeSchedule.decode(PracticeSchedule.encode(plan)))
    }
}
