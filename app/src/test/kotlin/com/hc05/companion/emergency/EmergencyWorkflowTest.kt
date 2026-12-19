package com.hc05.companion.emergency

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EmergencyWorkflowTest {
    @get:Rule val tmp = TemporaryFolder()

    // The app may open the dialler or the SMS app. It must never be able to ring 108 or send a text by itself.
    private fun sourcesContaining(vararg words: String) = File("src/main/kotlin").walkTopDown()
        .filter { it.extension == "kt" }
        .filter { file -> file.readText().let { text -> words.any(text::contains) } }
        .map { it.name }.toList()

    @Test fun theAppCannotPlaceACallByItself() {
        assertFalse(File("src/main/AndroidManifest.xml").readText().contains("CALL_PHONE"))
        assertEquals(emptyList<String>(), sourcesContaining("ACTION_CALL", "placeCall", "TelecomManager"))
    }

    @Test fun theAppCannotSendATextByItself() {
        assertFalse(File("src/main/AndroidManifest.xml").readText().contains("SEND_SMS"))
        assertEquals(emptyList<String>(), sourcesContaining("SmsManager", "sendTextMessage"))
    }

    private var now = 1_000L
    private fun eventFile() = File(tmp.root, "emergency/events.tsv")
    private fun events() = EmergencyEventStore(eventFile()) { now++ }
    private fun contactFile() = File(tmp.root, "emergency/contacts.tsv")
    private fun contacts() = EmergencyContactsStore(contactFile()) { now++ }

    // ---- which sections are cited

    @Test fun sectionComesFromAnH5RuleId() = assertEquals("ESC-2.1", EscGuide.sectionOfRule("2.1-bleeding-pregnancy"))
    @Test fun olderRuleIdsCarryNoSection() = assertNull(EscGuide.sectionOfRule("ANC-01-RED"))
    @Test fun sectionsFromTheDetectorAreKept() = assertEquals(listOf("ESC-2.1"), EscGuide.citations(listOf("ESC-2.1"), listOf("bleeding-in-pregnancy")))
    @Test fun sectionsAreNotRepeated() = assertEquals(listOf("ESC-3.1"), EscGuide.citations(listOf("ESC-3.1"), listOf("3.1-heavy-bleeding", "3.1-pad-soaked")))
    @Test fun withNoSectionTheGeneralRuleIsCited() = assertEquals(listOf("ESC-1.1"), EscGuide.citations(emptyList(), listOf("REF-06-ACUTE")))
    @Test fun aNonEscProtocolIdIsNotCitedAsOne() = assertEquals(listOf("ESC-1.1"), EscGuide.citations(listOf("proto_anc", null)))
    @Test fun aSpecificSectionReplacesTheGeneralOne() = assertEquals(listOf("ESC-4.2"), EscGuide.citations(listOf("ESC-1.1", "ESC-4.2")))

    // ---- which lines of the protocol are shown

    @Test fun newbornLineForNewbornSigns() = assertTrue(EscGuide.isNewborn(listOf("ESC-4.1"), babyHint = false))
    @Test fun noNewbornLineForPregnancy() = assertFalse(EscGuide.isNewborn(listOf("ESC-2.1"), babyHint = false))
    @Test fun sugarLineOnlyForLowSugar() {
        assertTrue(EscGuide.isLowSugar(listOf("ESC-6.3")))
        assertFalse(EscGuide.isLowSugar(listOf("ESC-6.4")))
        assertFalse(EscGuide.isLowSugar(listOf("ESC-2.2")))
    }
    @Test fun a102ForPregnancyAndInfants() {
        assertTrue(EscGuide.offers102(listOf("ESC-2.1")))
        assertTrue(EscGuide.offers102(listOf("ESC-4.2")))
    }
    @Test fun no102ForAnAdultEmergency() {
        assertFalse(EscGuide.offers102(listOf("ESC-6.1")))
        assertFalse(EscGuide.offers102(listOf("ESC-1.4")))
        assertFalse(EscGuide.offers102(listOf("ESC-6.3", "ESC-6.1", "ESC-1.4")))
    }
    @Test fun aGeneralSectionMatchedAsWellDoesNotTake102Away() {
        assertTrue(EscGuide.offers102(listOf("ESC-2.2", "ESC-1.4")))
        assertTrue(EscGuide.offers102(listOf("ESC-3.3", "ESC-1.4")))
        assertTrue(EscGuide.offers102(listOf("ESC-4.2", "ESC-1.4")))
        assertTrue(EscGuide.offers102(listOf("ESC-5.1", "ESC-1.4")))
    }
    @Test fun sncuAndNrcAreNamedForTheirGroups() {
        assertTrue(EscGuide.namesSncu(listOf("ESC-4.4")))
        assertFalse(EscGuide.namesSncu(listOf("ESC-5.2")))
        assertTrue(EscGuide.namesNrc(listOf("ESC-5.5")))
        assertFalse(EscGuide.namesNrc(listOf("ESC-5.1")))
    }

    // ---- what goes into a text message

    @Test fun messageHasSectionReferenceAndWorkerCode() = assertEquals(
        "AarogyaMitra emergency referral. Danger sign ESC-2.1. Please call back. Ref EMG-7F3A21. From ASHA-042",
        EmergencyMessage.body("EMG-7F3A21", listOf("ESC-2.1"), "ASHA-042"),
    )
    @Test fun messageWithoutAWorkerCode() = assertFalse(EmergencyMessage.body("EMG-1", listOf("ESC-2.1"), "").contains("From"))
    @Test fun nothingButACodeGetsThroughTheWorkerField() {
        val body = EmergencyMessage.body("EMG-1", listOf("ESC-2.1"), "ASHA-042\nSunita Devi, bleeding")
        assertFalse(body.contains("Sunita Devi"))
        assertFalse(body.contains("\n"))
    }

    // ---- the phone's mobile network

    private fun link(telephony: Boolean = true, airplane: Boolean = false, sims: List<Int> = listOf(5), operator: String? = "40449") =
        PhoneLink.classify(telephony, airplane, sims, operator)

    @Test fun registeredPhone() = assertEquals(PhoneLink.SERVICE_SEEN, link())
    @Test fun airplaneMode() = assertEquals(PhoneLink.AIRPLANE_MODE, link(airplane = true))
    @Test fun noSim() = assertEquals(PhoneLink.NO_SIM, link(sims = listOf(1), operator = ""))
    @Test fun noSimInEitherSlot() = assertEquals(PhoneLink.NO_SIM, link(sims = listOf(1, 1), operator = null))
    @Test fun simInSecondSlotOnly() = assertEquals(PhoneLink.SERVICE_SEEN, link(sims = listOf(1, 5)))
    @Test fun simButNoSignal() = assertEquals(PhoneLink.NO_SERVICE, link(operator = ""))
    @Test fun lockedSim() = assertEquals(PhoneLink.NO_SERVICE, link(sims = listOf(2)))
    @Test fun tabletWithoutARadio() = assertEquals(PhoneLink.NO_TELEPHONY, link(telephony = false))
    @Test fun nothingKnown() = assertEquals(PhoneLink.UNKNOWN, link(sims = emptyList()))
    @Test fun warningStates() {
        assertFalse(PhoneLink.SERVICE_SEEN.warns)
        assertFalse(PhoneLink.UNKNOWN.warns)
        listOf(PhoneLink.NO_SERVICE, PhoneLink.NO_SIM, PhoneLink.AIRPLANE_MODE, PhoneLink.NO_TELEPHONY).forEach { assertTrue(it.name, it.warns) }
    }

    // ---- emergency records

    @Test fun anEmergencyIsSavedBeforeAnybodyIsCalled() {
        assertTrue(events().begin("EMG-1", "typed", listOf("ESC-2.1"), PhoneLink.NO_SERVICE))
        val e = events().get("EMG-1")!!
        assertEquals(listOf("ESC-2.1"), e.sections)
        assertEquals(PhoneLink.NO_SERVICE, e.phoneLink)
        assertFalse(e.someoneTold)
    }
    @Test fun openingTheSameEmergencyTwiceSavesItOnce() {
        val s = events()
        s.begin("EMG-1", "typed", listOf("ESC-2.1"), PhoneLink.SERVICE_SEEN)
        s.begin("EMG-1", "typed", listOf("ESC-2.1"), PhoneLink.SERVICE_SEEN)
        assertEquals(1, events().events.value.size)
    }
    @Test fun aNewEmergencyNeverGetsTheNumberOfASavedOne() {
        val s = events()
        s.begin("EMG-1", "typed", listOf("ESC-2.1"), PhoneLink.SERVICE_SEEN)
        s.begin("EMG-2", "tile", listOf("ESC-4.1"), PhoneLink.SERVICE_SEEN)
        val drawn = listOf("EMG-1", "EMG-2", "EMG-1", "EMG-3").iterator()
        assertEquals("EMG-3", events().newId { drawn.next() })
    }
    @Test fun openingTheDialerIsNotTellingAnyone() {
        val s = events()
        s.begin("EMG-1", "tile", listOf("ESC-2.2"), PhoneLink.SERVICE_SEEN)
        s.record("EMG-1", AttemptKind.CALL, "108", AttemptOutcome.APP_OPENED)
        assertFalse(s.get("EMG-1")!!.someoneTold)
    }
    @Test fun aFailedCallIsNotTellingAnyone() {
        val s = events()
        s.begin("EMG-1", "tile", listOf("ESC-2.2"), PhoneLink.NO_SIM)
        s.record("EMG-1", AttemptKind.CALL, "108", AttemptOutcome.COULD_NOT_OPEN)
        s.record("EMG-1", AttemptKind.CALL, "108", AttemptOutcome.WORKER_SAYS_FAILED)
        assertFalse(s.get("EMG-1")!!.someoneTold)
    }
    @Test fun anSmsThatOnlyOpenedIsNotSent() {
        val s = events()
        s.begin("EMG-1", "typed", listOf("ESC-2.1"), PhoneLink.NO_SERVICE)
        s.record("EMG-1", AttemptKind.SMS, "ANM", AttemptOutcome.APP_OPENED)
        assertFalse(s.get("EMG-1")!!.someoneTold)
    }
    @Test fun aReferralQueuedForSyncIsNotDelivered() {
        val s = events()
        s.begin("EMG-1", "typed", listOf("ESC-2.1"), PhoneLink.NO_SERVICE)
        s.record("EMG-1", AttemptKind.PAIRED_PHONE, "ANM", AttemptOutcome.QUEUED_FOR_SYNC, "REF-AB12")
        val e = s.get("EMG-1")!!
        assertFalse(e.someoneTold)
        assertEquals("REF-AB12", e.queuedForSync?.ref)
    }
    @Test fun onlyTheWorkersWordMarksSomeoneAsTold() {
        val s = events()
        s.begin("EMG-1", "typed", listOf("ESC-2.1"), PhoneLink.SERVICE_SEEN)
        s.record("EMG-1", AttemptKind.CALL, "108", AttemptOutcome.APP_OPENED)
        s.record("EMG-1", AttemptKind.CALL, "108", AttemptOutcome.WORKER_SAYS_DONE)
        assertTrue(s.get("EMG-1")!!.someoneTold)
    }
    @Test fun afterTheDialerOpensTheWorkerIsAskedHowItWent() {
        val s = events()
        s.begin("EMG-1", "typed", listOf("ESC-2.1"), PhoneLink.SERVICE_SEEN)
        assertNull(s.get("EMG-1")!!.awaitingAnswer())
        s.record("EMG-1", AttemptKind.CALL, "108", AttemptOutcome.APP_OPENED)
        assertEquals("108", s.get("EMG-1")!!.awaitingAnswer()?.target)
        s.record("EMG-1", AttemptKind.CALL, "108", AttemptOutcome.WORKER_SAYS_FAILED)
        assertNull(s.get("EMG-1")!!.awaitingAnswer())
    }
    @Test fun retryingAsksAgain() {
        val s = events()
        s.begin("EMG-1", "typed", listOf("ESC-2.1"), PhoneLink.NO_SERVICE)
        s.record("EMG-1", AttemptKind.CALL, "108", AttemptOutcome.APP_OPENED)
        s.record("EMG-1", AttemptKind.CALL, "108", AttemptOutcome.WORKER_SAYS_FAILED)
        s.record("EMG-1", AttemptKind.CALL, "108", AttemptOutcome.APP_OPENED)
        assertEquals(AttemptKind.CALL, s.get("EMG-1")!!.awaitingAnswer()?.kind)
    }
    @Test fun anAnswerAboutTheTextDoesNotAnswerForTheCall() {
        val s = events()
        s.begin("EMG-1", "typed", listOf("ESC-2.1"), PhoneLink.SERVICE_SEEN)
        s.record("EMG-1", AttemptKind.CALL, "ANM", AttemptOutcome.APP_OPENED)
        s.record("EMG-1", AttemptKind.SMS, "ANM", AttemptOutcome.APP_OPENED)
        s.record("EMG-1", AttemptKind.SMS, "ANM", AttemptOutcome.WORKER_SAYS_DONE)
        assertEquals(AttemptKind.CALL, s.get("EMG-1")!!.awaitingAnswer()?.kind)
    }
    @Test fun recordsSurviveARestart() {
        events().apply {
            begin("EMG-1", "voice", listOf("ESC-3.1"), PhoneLink.AIRPLANE_MODE)
            record("EMG-1", AttemptKind.CALL, "108", AttemptOutcome.WORKER_SAYS_FAILED)
            record("EMG-1", AttemptKind.SMS, "ANM", AttemptOutcome.APP_OPENED)
        }
        val afterRestart = events().get("EMG-1")!!
        assertEquals(listOf(AttemptOutcome.WORKER_SAYS_FAILED, AttemptOutcome.APP_OPENED), afterRestart.attempts.map { it.outcome })
    }
    @Test fun aLineCutOffByAPowerFailureLosesOnlyThatLine() {
        events().begin("EMG-1", "typed", listOf("ESC-2.1"), PhoneLink.NO_SERVICE)
        eventFile().appendText("A\tEMG-1\t5000\tCALL\t108\tWORKER_SAYS_DO")
        val s = events()
        assertFalse(s.get("EMG-1")!!.someoneTold)
        assertTrue(s.begin("EMG-2", "tile", listOf("ESC-4.2"), PhoneLink.NO_SERVICE))
        assertEquals(setOf("EMG-1", "EMG-2"), events().events.value.map { it.id }.toSet())
    }
    @Test fun aLineCutOffAfterACompleteValueIsStillRejected() {
        events().begin("EMG-1", "typed", listOf("ESC-2.1"), PhoneLink.NO_SERVICE)
        eventFile().appendText("A\tEMG-1\t5000\tCALL\t108\tWORKER_SAYS_DONE\t")
        assertFalse(events().get("EMG-1")!!.someoneTold)
    }
    @Test fun newestFirst() {
        val s = events()
        s.begin("EMG-1", "tile", listOf("ESC-2.1"), PhoneLink.UNKNOWN)
        s.begin("EMG-2", "tile", listOf("ESC-4.1"), PhoneLink.UNKNOWN)
        assertEquals(listOf("EMG-2", "EMG-1"), s.events.value.map { it.id })
    }
    @Test fun storageFailureIsReported() {
        val notAFolder = tmp.newFile("blocked")
        val s = EmergencyEventStore(File(notAFolder, "events.tsv"))
        assertFalse(s.begin("EMG-1", "tile", listOf("ESC-2.1"), PhoneLink.UNKNOWN))
    }

    // ---- contacts

    @Test fun thereAreNoContactsUntilSomebodyEntersThem() = assertTrue(contacts().contacts.value.isEmpty())
    @Test fun aContactSurvivesARestart() {
        assertEquals(EmergencyContactsStore.SaveResult.SAVED, contacts().save(ContactRole.ANM, "Sister", "+91 98480 00000", "Sub-centre"))
        val c = contacts().contacts.value.single()
        assertEquals("+919848000000", c.number)
        assertEquals("Sub-centre", c.place)
    }
    @Test fun savingTheSameRoleReplacesIt() {
        val s = contacts()
        s.save(ContactRole.PHC, "Old", "08812345678", "")
        s.save(ContactRole.PHC, "New", "08887654321", "")
        assertEquals(listOf("New"), contacts().contacts.value.map { it.name })
    }
    @Test fun aFacilityCanBeSavedWithoutANumber() {
        assertEquals(EmergencyContactsStore.SaveResult.SAVED, contacts().save(ContactRole.HOSPITAL, "District hospital", "", "Past the bus stand"))
        assertFalse(contacts().contacts.value.single().dialable)
    }
    @Test fun aNumberWithLettersIsRefused() = assertEquals(EmergencyContactsStore.SaveResult.BAD_NUMBER, contacts().save(ContactRole.ANM, "Sister", "98480abc", ""))
    @Test fun aNumberThatIsTooShortIsRefused() = assertEquals(EmergencyContactsStore.SaveResult.BAD_NUMBER, contacts().save(ContactRole.ANM, "Sister", "12", ""))
    @Test fun anEmptyContactIsRefused() = assertEquals(EmergencyContactsStore.SaveResult.EMPTY, contacts().save(ContactRole.ANM, " ", "", ""))
    @Test fun aContactCanBeRemoved() {
        val s = contacts()
        s.save(ContactRole.ANM, "Sister", "9848000000", "")
        s.remove(ContactRole.ANM)
        assertTrue(contacts().contacts.value.isEmpty())
    }
    @Test fun tabsAndNewlinesInANameCannotBreakTheFile() {
        contacts().save(ContactRole.MEDICAL_OFFICER, "Dr\tRao\nPHC", "9848000000", "a\tb")
        val c = contacts().contacts.value.single()
        assertEquals("Dr Rao PHC", c.name)
        assertEquals("a b", c.place)
    }
}
