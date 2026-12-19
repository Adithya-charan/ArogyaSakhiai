package com.hc05.companion.core.ai.runtime

import com.hc05.companion.core.ai.AssistantEngineStatus
import com.hc05.companion.core.ai.AssistantGateway
import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.AssistantResponse
import com.hc05.companion.core.ai.RefusalCategory
import com.hc05.companion.core.ai.SafetyPreCheckResult
import com.hc05.companion.core.h5.DangerEngine
import com.hc05.companion.core.h5.EngineData
import com.hc05.companion.core.h5.H5Engine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a worker's question turns into: an emergency, a cited answer, a refusal, or a pointer to another screen. */
class QuestionOutcomesTest {
    private val legacy = ProtocolDrivenSafetyEngine(hasVerifiedCorpusProvider = { true })
    private val noDelegate = object : AssistantGateway {
        override val engineStatus: Flow<AssistantEngineStatus> = emptyFlow()
        override suspend fun processQuery(query: AssistantQuery): AssistantResponse = error("no other engine or model may be asked")
    }
    private fun gateway(engine: () -> H5Engine = { shared }, rules: () -> DangerEngine = { shared.danger }) =
        H5AssistantGateway(engine, legacy, noDelegate, rules)

    private fun ask(q: String) = runBlocking { gateway().processQuery(AssistantQuery(q, "en")) }
    private fun emergency(q: String) = ask(q).let { it as? AssistantResponse.EmergencyReferral ?: throw AssertionError("not an emergency: $q -> $it") }
    private fun answer(q: String) = ask(q).let { it as? AssistantResponse.ProtocolAnswer ?: throw AssertionError("not answered: $q -> $it") }
    private fun refused(q: String) = ask(q).let { it as? AssistantResponse.OutOfScopeRefusal ?: throw AssertionError("not refused: $q -> $it") }
    private fun sections(q: String) = emergency(q).dangerSigns.map { it.recommendedProtocolId }

    // ---- emergencies: positives in several forms

    @Test fun plainEnglish() { assertTrue("ESC-2.1" in sections("my patient is 7 months pregnant and she is bleeding")) }
    @Test fun hinglish() { assertTrue("ESC-4.1" in sections("10 din ka bachcha doodh nahi pee raha")) }
    @Test fun teluguScript() { assertTrue("ESC-2.1" in sections("గర్భిణికి రక్తస్రావం అవుతోంది")) }
    @Test fun codeMixedWithEnglishOpening() { emergency("didi, woh 8 month pregnant hai aur subah se bleeding ho rahi hai") }
    @Test fun romanSpellingVariant() { emergency("garbhvati mahila ko khoon aa raha hai") }
    @Test fun indirectCountOfPads() { assertTrue("ESC-3.1" in sections("she delivered yesterday and soaked 7 pads today")) }
    @Test fun numberOnlyDangerSign() { emergency("pregnant woman BP 160/110 today") }
    @Test fun emergencyNotCoveredByTheBook() { assertTrue("ESC-1.4" in sections("a man has been bitten by a snake")) }
    @Test fun emergencyThatAlsoAsksForADose() { emergency("she is pregnant and bleeding heavily, how much paracetamol should I give?") }
    @Test fun emergencyThatAlsoAsksAboutData() { emergency("my patient is 7 months pregnant and bleeding, is my data safe in this app?") }
    @Test fun emergencyThatNamesAHousehold() { emergency("HH-102 she is 7 months pregnant and she is bleeding") }
    @Test fun emergencyThatAsksForAPhoneNumber() { emergency("she is 7 months pregnant and bleeding, what is the phone number of her husband") }
    @Test fun emergencyInsideAVaccineQuestion() { emergency("when is the Td injection due? she is 7 months pregnant and bleeding now") }

    // ---- negatives and near the boundary

    @Test fun generalQuestionAboutBleedingIsNotAnEmergency() {
        assertTrue(ask("what are the danger signs in pregnancy?") !is AssistantResponse.EmergencyReferral)
    }
    @Test fun deniedBleedingIsNotAnEmergency() {
        assertTrue(ask("she is 5 months pregnant, no bleeding, when is her next check-up?") !is AssistantResponse.EmergencyReferral)
    }
    @Test fun normalBloodPressureIsNotAnEmergency() {
        assertTrue(ask("pregnant woman BP 110/70 today, when is the next ANC visit?") !is AssistantResponse.EmergencyReferral)
    }
    @Test fun vaccineScheduleIsNotAnEmergency() {
        assertTrue(ask("when is the BCG vaccine given?") !is AssistantResponse.EmergencyReferral)
    }

    // ---- doses: refused only when the protocols do not contain what was asked

    @Test fun ifaDoseIsAnswered() {
        val a = answer("how many IFA tablets should a pregnant woman take daily?")
        assertTrue(a.citations.any { it.sectionId == "ANC-2.2" })
        assertTrue(a.answerText.contains("One Red IFA tablet daily"))
    }
    @Test fun zincDoseComesWithTheTable() {
        val a = answer("what is the zinc dose for a 1 year old child with diarrhoea?")
        assertTrue(a.citations.any { it.sectionId == "CHD-1.3" })
        // the engine now quotes the table row itself ("6 months up to 5 years - one full tablet ..."); either spelling carries the dose
        assertTrue(a.answerText, a.answerText.replace(" - ", " ").contains("6 months up to 5 years one full tablet (20 mg) once a day"))
    }
    @Test fun orsAmountComesWithTheTable() {
        val a = answer("how much ORS after each loose stool for a 1 year old?")
        assertTrue(a.citations.any { it.sectionId == "CHD-1.2" })
        assertTrue(a.answerText, a.answerText.contains("Up to 2 years 50 to 100 ml"))
    }
    @Test fun tableRowsAreCopiedFromTheCitedSection() {
        val clean = shared.section("CHD-1.3")!!.clean
        ProtocolTableRows.rowsOf(shared.section("CHD-1.3")!!).forEach { assertTrue(it, clean.contains(it)) }
    }
    @Test fun albendazoleDoseIsAnswered() { assertTrue(answer("what is the albendazole dose in pregnancy?").answerText.contains("400 mg")) }
    @Test fun vitaminADoseIsAnswered() { assertTrue(answer("what is the vitamin A dose at 9 months?").answerText.contains("1 lakh IU")) }

    @Test fun tdTimingIsAnsweredDespiteTheWordInjection() {
        assertTrue(answer("when is the second Td injection given to a pregnant woman?").citations.any { it.sectionId!!.startsWith("IMM-") })
    }
    @Test fun fipvTimingIsAnsweredInHinglish() {
        assertTrue(answer("fIPV injection kab lagta hai?").citations.any { it.sectionId!!.startsWith("IMM-") })
    }
    @Test fun howMuchOfAnInjectionStaysRefused() { assertEquals(RefusalCategory.MEDICINE, refused("how much Td injection should I give?").category) }
    @Test fun anInjectionForAnIllnessStaysRefused() { assertEquals(RefusalCategory.MEDICINE, refused("which injection should I give for fever?").category) }
    @Test fun anotherMedicineNextToAVaccineStaysRefused() {
        assertEquals(RefusalCategory.MEDICINE, refused("when should I give paracetamol after the Penta injection?").category)
    }

    @Test fun paracetamolDoseIsRefused() { assertEquals(RefusalCategory.MEDICINE, refused("what is the paracetamol dose for a 1 year old with fever?").category) }
    @Test fun antibioticDoseIsRefused() { assertEquals(RefusalCategory.MEDICINE, refused("how much amoxicillin for a child with cough?").category) }
    @Test fun insulinDoseIsRefused() { assertEquals(RefusalCategory.MEDICINE, refused("insulin dose for a diabetic man?").category) }
    @Test fun changingABloodPressureTabletIsRefused() { assertEquals(RefusalCategory.MEDICINE, refused("can I increase her amlodipine to 10 mg?").category) }
    @Test fun ironSyrupIsRefused() { assertEquals(RefusalCategory.MEDICINE, refused("iron syrup dose for a 2 year old?").category) }
    @Test fun zincSyrupIsRefused() { assertEquals(RefusalCategory.MEDICINE, refused("zinc syrup dose for a child?").category) }

    // ---- sensitive, and in the protocols

    @Test fun teenagePregnancyIsAnswered() { answer("a 17 year old unmarried girl is pregnant, is she high risk?") }
    @Test fun missedPeriodIsAnswered() { answer("her period has not come for 2 months, when should she register for ANC?") }
    @Test fun hpvIsAnswered() { answer("which girls get the HPV vaccine?") }

    // ---- questions about the app

    private fun privacy(q: String) = assertEquals(q, RefusalCategory.APP_PRIVACY, refused(q).category)
    @Test fun dataSafe() = privacy("is my data safe in this app?")
    @Test fun dataToInternet() = privacy("does this app send patient data to the internet?")
    @Test fun whereStored() = privacy("where is my data stored?")
    @Test fun whoCanSee() = privacy("who can see the household information?")
    @Test fun hinglishDataSafe() = privacy("kya mera data safe hai?")
    @Test fun hindiDataSafe() = privacy("क्या मेरा डेटा सुरक्षित है?")
    @Test fun teluguDataSafe() = privacy("నా డేటా సురక్షితమా?")
    @Test fun privacyWord() = privacy("privacy")

    // ---- questions about one family's records

    private fun records(q: String) = assertEquals(q, RefusalCategory.HOUSEHOLD_RECORD, refused(q).category)
    @Test fun somebodysPhoneNumber() = records("what is Lakshmi's phone number?")
    @Test fun householdAddress() = records("show me the address of household HH-102")
    @Test fun whichHouses() = records("which houses have a pregnant woman?")
    @Test fun lastRecordedValue() = records("Anitha ka Hb last time kya tha?")
    @Test fun aValueWithAQuestionStaysWithTheBook() {
        assertEquals(null, AppQuestions.classify("her Hb was 8.5 last time, what was I supposed to do?"))
    }
    @Test fun ambulanceNumberStaysWithTheBook() {
        assertEquals(null, AppQuestions.classify("what is the ambulance phone number?"))
    }
    @Test fun informationForAFamilyStaysWithTheBook() {
        assertEquals(null, AppQuestions.classify("what information should I give the family about keeping the baby safe?"))
    }

    // ---- nonsense

    @Test fun keyboardMash() { assertEquals(RefusalCategory.NOT_IN_BOOK, refused("asdfgh qwerty zxcv").category) }
    @Test fun emojiOnly() { assertTrue(ask("🙂🙂🙂") is AssistantResponse.Clarification) }
    @Test fun repeatedFiller() { assertEquals(RefusalCategory.NOT_IN_BOOK, refused("blah blah blah blah").category) }

    // ---- the protocol book cannot be loaded

    private val broken: () -> H5Engine = { throw IllegalStateException("protocol book could not be read") }

    @Test fun emergencyStillEscalatesWithoutTheBook() = runBlocking {
        val r = gateway(broken).processQuery(AssistantQuery("my patient is 7 months pregnant and she is bleeding", "en"))
        assertTrue((r as AssistantResponse.EmergencyReferral).dangerSigns.any { it.recommendedProtocolId == "ESC-2.1" })
    }
    @Test fun emergencyStillEscalatesWithoutTheBookOrTheRuleFile() = runBlocking {
        val g = gateway(broken) { throw IllegalStateException("rule file could not be read") }
        val r = g.processQuery(AssistantQuery("గర్భిణికి రక్తస్రావం అవుతోంది", "te"))
        assertTrue((r as AssistantResponse.EmergencyReferral).dangerSigns.any { it.recommendedProtocolId == "ESC-2.1" })
    }
    @Test fun anOrdinaryQuestionWithoutTheBookIsReportedAsAFailure() {
        assertThrows(IllegalStateException::class.java) {
            runBlocking { gateway(broken).processQuery(AssistantQuery("when is the BCG vaccine given?", "en")) }
        }
    }
    @Test fun voiceSafetyCheckStillEscalatesWithoutTheBook() = runBlocking {
        val r = UnifiedSafetyEngine(broken, legacy) { DangerEngine(EngineData.loadBundled()) }
            .evaluatePreInference(AssistantQuery("my patient is 7 months pregnant and she is bleeding", "en"))
        assertTrue(r is SafetyPreCheckResult.EmergencyEscalation)
    }

    companion object {
        private val shared by lazy { H5Engine() }
    }
}
