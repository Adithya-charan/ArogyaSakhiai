package com.hc05.companion.core.ai.runtime.voice

import com.hc05.companion.core.ai.runtime.ProtocolDrivenSafetyEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Whole conversations: what is on screen, what is said back, and what is actually stored. */
class VoiceWorkflowTest {
    private val host = FakeHost()
    private var clock = 1_800_000_000_000L
    private val engine = VaaniEngine(host, ProtocolDrivenSafetyEngine(hasVerifiedCorpusProvider = { true })) { clock }

    private fun say(text: String, confidence: Float? = null): VaaniReply = runBlocking { engine.handle(text, confidence) }
    private fun touchOpens(familyId: String) = runBlocking { host.openFamily(familyId) }
    private fun VaaniReply.keys() = lines.map { it.key }
    private fun done(id: String) = host.visits.first { it.id == id }.done

    private fun browse(show: String, overdue: String, second: String, back: String, all: String) {
        say(show)
        assertEquals(show, VaaniScreen.TODAY, host.screen)
        say(overdue)
        assertEquals(overdue, VaaniFilter.OVERDUE, host.shownFilter)
        say("show all")
        say(second)
        assertEquals(second, "HH-102", host.openFamilyId)
        say(back)
        assertEquals(back, VaaniScreen.TODAY, host.screen)
        say(all)
        assertEquals(all, VaaniFilter.ALL, host.shownFilter)
    }

    @Test
    fun browsingInEnglish() = browse(
        "Show me today's visits.", "Show only overdue ones.", "Open the second record.", "Go back.", "Show all."
    )

    @Test
    fun browsingInHindi() = browse(
        "आज की विजिट दिखाओ", "सिर्फ छूटी हुई दिखाओ", "दूसरा वाला खोलो", "वापस जाओ", "सब दिखाओ"
    )

    @Test
    fun browsingInTelugu() = browse(
        "ఈ రోజు విజిట్‌లు చూపించు", "గడువు దాటినవి మాత్రమే చూపించు", "రెండవది తెరవండి", "వెనక్కి వెళ్ళు", "అన్నీ చూపించు"
    )

    @Test
    fun aVisitChosenEarlierIsNotUsedOnAnotherHouseholdsPage() {
        say("record bp 120/80 for kavitha")
        say("no")
        touchOpens("HH-103")
        val reply = say("mark this visit done")
        assertTrue("targets ${reply.lines.last().args}", "Diya Kumari" in reply.lines.last().args)
        say("yes")
        assertTrue(done("V3"))
        assertTrue("the earlier person's visit changed", !done("V1"))
    }

    @Test
    fun thePreviousOneIsTheHouseholdBeforeThisOne() {
        say("open lakshmi family")
        say("open venkatesh family")
        say("open the previous one")
        assertEquals("HH-103", host.openFamilyId)
        say("पिछला वाला खोलो")
        assertEquals("HH-104", host.openFamilyId)
    }

    @Test
    fun aCorrectionMovesTheQuestionToTheOtherPerson() {
        say("mark visit done for kavitha")
        val corrected = say("no, I meant Diya")
        assertTrue("Diya Kumari" in corrected.lines.last().args)
        say("yes")
        assertTrue(done("V3"))
        assertTrue(!done("V1"))
    }

    @Test
    fun politeAndWordyYesesConfirm() {
        listOf("yes please", "yes save it", "ok go ahead", "haan kar do", "अवुनु చేయండి".replace("अवुनु", "అవును")).forEach { yes ->
            host.visits[0] = host.visits[0].copy(done = false)
            engine.reset()
            say("mark visit done for kavitha")
            assertEquals(yes, listOf(VaaniKey.COMPLETED), say(yes).keys())
            assertTrue(yes, done("V1"))
        }
    }

    @Test
    fun aHealthQuestionWhileConfirmingSavesNothingAndKeepsTheQuestion() {
        say("mark visit done for kavitha")
        val reply = say("what should I give for fever?")
        assertEquals(VaaniStatus.CONFIRM, reply.status)
        assertTrue("Kavitha Yadav" in reply.lines.last().args)
        assertTrue(!done("V1"))
        say("yes")
        assertTrue(done("V1"))
    }

    @Test
    fun aQuietOrUnclearYesIsAskedAgainAndCommitsNothing() {
        say("mark visit done for kavitha")
        assertEquals(listOf(VaaniKey.SAY_AGAIN), say("yes", 0.1f).keys())
        assertTrue(!done("V1"))
        say("yes", 0.9f)
        assertTrue(done("V1"))
    }

    @Test
    fun repeatingAQuestionLeavesItWaiting() {
        val first = say("mark visit done for kavitha")
        assertEquals(first.lines, say("repeat").lines)
        say("yes")
        assertTrue(done("V1"))
    }

    @Test
    fun cancellingAMissingDetailForgetsTheCommand() {
        assertEquals(listOf(VaaniKey.WHICH_FAMILY), say("mark visit done").keys())
        assertEquals(VaaniStatus.CANCELLED, say("cancel").status)
        say("kavitha")
        say("yes")
        assertTrue(!done("V1"))
    }

    @Test
    fun changingTheSubjectDropsTheHalfFinishedCommand() {
        say("reschedule kavitha visit")
        say("open outbox")
        assertEquals(VaaniScreen.OUTBOX, host.screen)
        say("tomorrow")
        say("yes")
        assertTrue(host.moved.isEmpty())
    }

    @Test
    fun twoPeopleWithOneNameAreAskedAbout() {
        host.families += VaaniFamily("HH-105", "Lakshmi Devi")
        host.visits += VaaniVisit("V5", "HH-105", "Lakshmi Devi", "Lakshmi Devi", VaaniVisitKind.FOLLOWUP, false, false, false)
        val reply = say("लक्ष्मी की विजिट पूरी करो")
        assertEquals(listOf(VaaniKey.SEVERAL_MATCHES), reply.keys())
        assertTrue(host.visits.none { it.id != "V4" && it.done })
        say("household 105")
        say("yes")
        assertTrue(done("V5"))
        assertTrue(!done("V3"))
    }

    @Test
    fun theLanguageCanChangeFromOneSentenceToTheNext() {
        assertEquals("hi", say("आज की विजिट दिखाओ").language)
        assertEquals("te", say("కుటుంబాల జాబితా చూపించు").language)
        assertEquals("en", say("open outbox").language)
        val asked = say("కవిత విజిట్ పూర్తి చేయండి")
        assertEquals("te", asked.language)
        // A one-word "yes" in another language still answers in the language of the question.
        assertEquals("te", say("ok").language)
        assertTrue(done("V1"))
    }

    @Test
    fun aDatedFollowUpKeepsItsDate() {
        say("schedule a follow up for lakshmi next week")
        say("yes")
        assertEquals(7, host.scheduledDays)
        engine.reset()
        say("schedule a follow up for lakshmi")
        say("no, tomorrow")
        say("yes")
        assertEquals(1, host.scheduledDays)
    }

    @Test
    fun oldReferencesExpire() {
        say("open lakshmi family")
        clock += 3 * 60_000L
        host.openFamilyId = null
        assertEquals(listOf(VaaniKey.WHICH_FAMILY), say("mark this visit done").keys())
    }
}
