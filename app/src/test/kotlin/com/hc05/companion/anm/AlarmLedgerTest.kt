package com.hc05.companion.anm

import org.junit.Assert.*
import org.junit.Test

class AlarmLedgerTest {
    private class Mem : MutableKeyValue { var s = ""; override fun read() = s; override fun write(value: String) { s = value } }
    private fun ledger() = AlarmLedger(Mem())
    private fun AlarmLedger.emergency(id: String = "REF-AAAA111111", onDuty: Boolean = true, section: String? = "ESC-3.1", urgent: Boolean = true) =
        record(id, "PT-001", section, "Vaginal bleeding", "ASHA-01", urgent, 1_000L, onDuty)

    @Test fun urgentReferralStartsOneAlarm() { val l = ledger(); assertEquals(Recorded.NEW_ALARM, l.emergency()); assertEquals(1, l.alarming().size) }
    @Test fun duplicatePacketsNeverCreateASecondAlarm() { val l = ledger(); l.emergency(); repeat(5) { assertEquals(Recorded.DUPLICATE, l.emergency()) }; assertEquals(1, l.events().size); assertEquals(1, l.alarming().size) }
    @Test fun receivingOrRescanningDoesNotAcknowledge() { val l = ledger(); l.emergency(); l.emergency(); l.syncAcknowledged("OTHER", 5); assertEquals(AlertState.AWAITING, l.events().single().state); assertEquals(1, l.alarming().size) }
    @Test fun onlyExplicitAcknowledgementStopsTheAlarm() {
        val l = ledger(); l.emergency(); val id = l.events().single().emergencyId
        assertTrue(l.acknowledge(id, 9_000L)); assertTrue(l.alarming().isEmpty()); assertEquals(9_000L, l.events().single().acknowledgedAt)
        assertFalse("second acknowledgement is a no-op", l.acknowledge(id, 10_000L)); assertEquals(9_000L, l.events().single().acknowledgedAt)
    }
    @Test fun eachEmergencyKeepsItsOwnAlarmState() {
        val l = ledger(); l.emergency("REF-AAAA111111"); l.emergency("REF-BBBB222222"); assertEquals(2, l.alarming().size)
        l.acknowledge(l.events().first().emergencyId, 2L); assertEquals(listOf("REF-BBBB222222"), l.alarming().map { it.referralId })
    }
    @Test fun confidentialFollowUpNeverSoundsTheAlarm() { val l = ledger(); assertEquals(Recorded.NEW_QUIET, l.emergency("REF-CCCC333333", section = "CNF-1", urgent = true)); assertTrue(l.alarming().isEmpty()); assertEquals(AlertCategory.CONFIDENTIAL, l.events().single().category) }
    @Test fun routineReferralDoesNotAlarm() { val l = ledger(); assertEquals(Recorded.NEW_QUIET, l.emergency(urgent = false)); assertTrue(l.alarming().isEmpty()) }
    @Test fun offDutyEmergencyIsKeptButNotAlarmedAndStaysPending() { val l = ledger(); assertEquals(Recorded.NEW_QUIET, l.emergency(onDuty = false)); assertEquals(AlertState.AWAITING, l.events().single().state) }
    @Test fun escalationIsRecordedOnceAndKeepsTheEmergencyPending() {
        val l = ledger(); l.emergency(); assertTrue(l.dueForEscalation(1_000L + 59_000, 60_000).isEmpty())
        val due = l.dueForEscalation(1_000L + 60_000, 60_000); assertEquals(1, due.size); l.markEscalated(due.single().emergencyId, 70_000L)
        assertTrue(l.dueForEscalation(999_999L, 60_000).isEmpty()); assertEquals(AlertState.AWAITING, l.events().single().state); assertEquals(1, l.alarming().size)
    }
    @Test fun storedTextSurvivesTabsAndNewlines() { val l = ledger(); l.record("REF-ZZZZ999999", "P", "ESC-1.1", "a\tb\nc\\d", "ASHA-01", true, 1L, true); assertEquals("a\tb\nc\\d", l.events().single().reason) }
    @Test fun stateSurvivesRestartBecauseItIsReadFromTheStore() { val m = Mem(); AlarmLedger(m).emergency(); assertEquals(1, AlarmLedger(m).alarming().size) }
}
