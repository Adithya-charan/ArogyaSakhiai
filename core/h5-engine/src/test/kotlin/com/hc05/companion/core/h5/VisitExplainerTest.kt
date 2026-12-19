package com.hc05.companion.core.h5

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

class VisitExplainerTest {
    private val today: LocalDate = LocalDate.of(2026, 10, 26)

    private fun official(): List<RegisterRow>? =
        listOfNotNull(System.getenv("H5_DATA"), "../../h5_data/H5_Frontline_Health_Worker_Companion")
            .map { File(it, "data/household_register.csv") }.firstOrNull { it.exists() }
            ?.let { VisitPlanner.readCsv(it.readText()) }

    private fun item(code: String, status: String, due: LocalDate) = VisitItem("M1", code, status, due)
    private fun say(code: String, status: String, due: LocalDate, row: RegisterRow = emptyMap()) = VisitExplainer.whenText(item(code, status, due), row, today)

    @Test fun groupingLosesNothingAddsNothingAndChangesNoPriority() {
        val rows = official(); assumeTrue("hackathon register not available (set H5_DATA)", rows != null)
        val items = VisitPlanner(today).plan(rows!!)
        val before = items.map { it.copy() }
        val grouped = VisitExplainer.byMember(rows, items, today)
        assertEquals(before.toSet(), grouped.flatMap { m -> m.items.map { it.item } }.toSet())
        assertEquals(before.size, grouped.sumOf { it.items.size })
        assertEquals("the planner's own list is untouched", before, items)
    }

    @Test fun peopleWithAPriorityOneItemComeFirst() {
        val rows = official(); assumeTrue(rows != null)
        val grouped = VisitExplainer.byMember(rows!!, VisitPlanner(today).plan(rows), today)
        assertEquals(grouped.map { it.priority }.sorted(), grouped.map { it.priority })
    }

    @Test fun theReasonsShownAgreeWithThePriorityOnEveryRowOfTheOfficialRegister() {
        val rows = official(); assumeTrue(rows != null)
        var urgent = 0; var routine = 0
        for (member in VisitExplainer.byMember(rows!!, VisitPlanner(today).plan(rows), today)) {
            for (e in member.items.filter { it.item.status != "due_this_week" }) {
                assertEquals("${member.memberId} ${e.item.dueItem}: priority ${e.item.priority}, reasons ${member.highRiskReasons}", e.item.priority == 1, member.highRiskReasons.isNotEmpty())
                if (e.item.priority == 1) urgent++ else routine++
            }
        }
        assertTrue("the register should exercise both cases", urgent > 0 && routine > 0)
    }

    @Test fun everyItemOnTheOfficialListHasAPlainNameAndARule() {
        val rows = official(); assumeTrue(rows != null)
        for (code in VisitPlanner(today).plan(rows!!).map { it.dueItem }.distinct()) {
            assertNotEquals("no plain name for $code", code, VisitExplainer.title(code))
            assertTrue(VisitExplainer.rule(code).startsWith("VIS-"))
        }
    }

    @Test fun names() {
        assertEquals("Pentavalent vaccine, dose 2", VisitExplainer.title("Penta-2"))
        assertEquals("Pneumococcal vaccine (PCV), booster", VisitExplainer.title("PCV-B"))
        assertEquals("Polio drops (OPV), booster", VisitExplainer.title("OPV-B"))
        assertEquals("DPT booster 1", VisitExplainer.title("DPT-B1"))
        assertEquals("Newborn home visit, day 7", VisitExplainer.title("HBNC-D7"))
        assertEquals("Antenatal check-up 3", VisitExplainer.title("ANC-3"))
    }

    @Test fun anItemInsideItsGracePeriodDoesNotReadAsDueTodayDueSomeOtherDay() {
        assertEquals("Due since 3 Oct (23 days ago), still in time", say("Penta-1", "due_today", LocalDate.of(2026, 10, 3)))
        assertEquals("Due today", say("Penta-1", "due_today", today))
        assertEquals("Was due 1 Sep (55 days ago)", say("MR-1", "overdue", LocalDate.of(2026, 9, 1)))
        assertEquals("Due tomorrow", say("MR-1", "due_this_week", today.plusDays(1)).replace(Regex("Due .* \\(tomorrow\\)"), "Due tomorrow"))
        assertEquals("Due 30 Oct (in 4 days)", say("MR-1", "due_this_week", LocalDate.of(2026, 10, 30)))
    }

    @Test fun antenatalLatenessIsCountedFromTheDayTheWindowCloses() {
        val opens = LocalDate.of(2026, 6, 1)
        assertEquals("Window closed 24 Aug (63 days ago)", say("ANC-2", "overdue", opens))
        assertEquals("Due now. Window closes 1 Dec", say("ANC-3", "due_today", LocalDate.of(2026, 10, 20)))
        assertEquals("Window opens 29 Oct (in 3 days)", say("ANC-4", "due_this_week", LocalDate.of(2026, 10, 29)))
    }

    @Test fun aFollowUpWithNoRecordedCheckSaysSoInsteadOfInventingADate() {
        assertEquals("No blood pressure check is recorded", say("BP-followup", "overdue", today.minusDays(29)))
        assertEquals("Was due 27 Sep (29 days ago)", say("BP-followup", "overdue", today.minusDays(29), mapOf("last_bp_check_date" to "2026-08-28")))
    }

    @Test fun highRiskReasonsQuoteTheRecordedValue() {
        assertEquals(listOf("Pregnant, and last haemoglobin was 6.4 g/dL (below 7)", "Pregnant, and last blood pressure was 150/96 (140/90 or more)"),
            VisitExplainer.highRiskReasons(mapOf("pregnant" to "Y", "last_hb_gdl" to "6.4", "last_anc_bp" to "150/96"), today))
        assertEquals(listOf("Newborn, 12 days old"), VisitExplainer.highRiskReasons(mapOf("dob" to "2026-10-14"), today))
        assertEquals(emptyList<String>(), VisitExplainer.highRiskReasons(mapOf("ncd_condition" to "HTN", "last_bp_reading" to "0/0"), today))
    }
}
