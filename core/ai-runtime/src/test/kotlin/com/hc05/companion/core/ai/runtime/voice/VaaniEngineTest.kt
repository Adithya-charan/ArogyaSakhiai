package com.hc05.companion.core.ai.runtime.voice

import com.hc05.companion.core.ai.runtime.ProtocolDrivenSafetyEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

internal class FakeHost : VaaniHost {
    override var screen = VaaniScreen.HOME
    override var openFamilyId: String? = null
    override var language = "en"

    val families = mutableListOf(
        VaaniFamily("HH-101", "Ramesh Yadav", listOf("Kavitha Yadav"), highRisk = true, pregnant = true),
        VaaniFamily("HH-102", "Suresh Reddy", listOf("Anitha Reddy", "Baby of Anitha"), infant = true),
        VaaniFamily("HH-103", "Lakshmi Narayana", listOf("Diya Kumari"), infant = true),
        VaaniFamily("HH-104", "Venkatesh Goud", listOf("Swathi Goud"), pregnant = true, diabetes = true)
    )
    val visits = mutableListOf(
        VaaniVisit("V1", "HH-101", "Ramesh Yadav", "Kavitha Yadav", VaaniVisitKind.PREGNANCY, true, false, false),
        VaaniVisit("V2", "HH-102", "Suresh Reddy", "Baby of Anitha", VaaniVisitKind.NEWBORN, true, false, true),
        VaaniVisit("V3", "HH-103", "Lakshmi Narayana", "Diya Kumari", VaaniVisitKind.IMMUNISATION, false, false, false),
        VaaniVisit("V4", "HH-104", "Venkatesh Goud", "Swathi Goud", VaaniVisitKind.PREGNANCY, false, true, false)
    )
    val readings = mutableMapOf<String, Pair<String, String>>()
    val opened = mutableListOf<String>()
    val asked = mutableListOf<String>()
    var danger: String? = null
    var shownFilter: VaaniFilter? = null
    var setting: VaaniSetting? = null
    var failWrites = false
    private val history = mutableListOf<VaaniScreen>()

    override suspend fun open(screen: VaaniScreen) {
        history += this.screen
        this.screen = screen
        opened += screen.name
    }

    override suspend fun back(): Boolean {
        val previous = history.removeLastOrNull() ?: return false
        screen = previous
        return true
    }

    override suspend fun visits() = visits.toList()
    override suspend fun families() = families.toList()

    override suspend fun showVisits(filter: VaaniFilter) {
        open(VaaniScreen.TODAY)
        shownFilter = filter
    }

    var shownQuery = ""

    override suspend fun showFamilies(filter: VaaniFilter, query: String) {
        open(VaaniScreen.FAMILIES)
        shownFilter = filter
        shownQuery = query
    }

    override suspend fun openFamily(familyId: String) {
        open(VaaniScreen.FAMILY)
        openFamilyId = familyId
    }

    override suspend fun completeVisit(visitId: String): Boolean {
        if (failWrites) return false
        val index = visits.indexOfFirst { it.id == visitId }
        visits[index] = visits[index].copy(done = true)
        return true
    }

    override suspend fun recordReading(visitId: String, bloodPressure: String, temperatureC: String): Boolean {
        if (failWrites) return false
        readings[visitId] = bloodPressure to temperatureC
        return true
    }

    var scheduledDays: Int? = null

    override suspend fun scheduleFollowUp(familyId: String, memberName: String, daysAhead: Int?): Boolean {
        if (failWrites) return false
        scheduledDays = daysAhead
        visits += VaaniVisit("V${visits.size + 1}", familyId, memberName, memberName, VaaniVisitKind.FOLLOWUP, false, false, false)
        return true
    }

    val moved = mutableMapOf<String, Int>()

    override suspend fun rescheduleVisit(visitId: String, daysAhead: Int): Boolean {
        if (failWrites) return false
        val index = visits.indexOfFirst { it.id == visitId }
        visits[index] = visits[index].copy(upcoming = true)
        moved[visitId] = daysAhead
        return true
    }

    override suspend fun setLanguage(code: String): Boolean {
        language = code
        return true
    }

    override suspend fun apply(setting: VaaniSetting): Boolean {
        this.setting = setting
        return true
    }

    override fun dueDate(lastPeriodMillis: Long) = VaaniDueDate(lastPeriodMillis + 280L * 86_400_000L, 10, 0)

    override suspend fun askBook(question: String) {
        asked += question
    }

    override suspend fun showDanger(heard: String, ruleId: String) {
        danger = ruleId
    }
}

class VaaniEngineTest {
    private val host = FakeHost()
    private var clock = 1_800_000_000_000L
    private val engine = VaaniEngine(host, ProtocolDrivenSafetyEngine(hasVerifiedCorpusProvider = { true })) { clock }

    private fun say(text: String): VaaniReply = runBlocking { engine.handle(text) }

    private fun VaaniReply.keys() = lines.map { it.key }

    @Test
    fun opensScreensInThreeLanguages() {
        listOf(
            "open outbox" to VaaniScreen.OUTBOX,
            "ప్రొఫైల్ తెరవండి" to VaaniScreen.PROFILE,
            "प्रोटोकॉल खोलो" to VaaniScreen.PROTOCOLS,
            "go to calculator" to VaaniScreen.CALCULATORS,
            "settings kholo" to VaaniScreen.DEVICE,
            "home" to VaaniScreen.HOME,
            "emergency" to VaaniScreen.EMERGENCY
        ).forEach { (said, screen) ->
            say(said)
            assertEquals(said, screen, host.screen)
        }
    }

    @Test
    fun showsFilteredVisitsWithRealCounts() {
        val reply = say("show today's overdue visits")
        assertEquals(VaaniScreen.TODAY, host.screen)
        assertEquals(VaaniFilter.OVERDUE, host.shownFilter)
        assertEquals(listOf(VaaniFilter.OVERDUE, 1), reply.lines.single().args)

        say("show all")
        say("only the pregnancy ones")
        assertEquals(VaaniFilter.PREGNANCY, host.shownFilter)

        assertEquals(listOf(VaaniFilter.PENDING, 3), say("how many visits today").lines.single().args)
        assertEquals(listOf(VaaniFilter.ALL, 4), say("kitne parivar hai").lines.single().args)
        assertEquals("hi", say("आज की विजिट दिखाओ").language)
    }

    @Test
    fun followUpsUseWhatWasJustShown() {
        say("show today's visits")
        say("open the second one")
        assertEquals("HH-102", host.openFamilyId)
        say("go back")
        assertEquals(VaaniScreen.TODAY, host.screen)
    }

    @Test
    fun findsAFamilyByNameOrNumber() {
        say("open lakshmi family")
        assertEquals("HH-103", host.openFamilyId)
        say("open household 101")
        assertEquals("HH-101", host.openFamilyId)
        assertEquals(listOf(VaaniKey.FOUND_NONE), say("search for gopal").keys())
    }

    @Test
    fun nothingIsSavedWithoutAYes() {
        val reply = say("mark visit done for kavitha")
        assertEquals(VaaniStatus.CONFIRM, reply.status)
        assertEquals(listOf<Any>("Kavitha Yadav", "Ramesh Yadav", VaaniVisitKind.PREGNANCY), reply.lines.single().args)
        assertTrue("saved before yes", !host.visits.first { it.id == "V1" }.done)

        assertEquals(VaaniStatus.CANCELLED, say("no").status)
        assertTrue(!host.visits.first { it.id == "V1" }.done)

        say("mark visit done for kavitha")
        assertEquals(listOf(VaaniKey.COMPLETED), say("yes").keys())
        assertTrue(host.visits.first { it.id == "V1" }.done)
    }

    @Test
    fun aFailedSaveIsReportedAsFailed() {
        host.failWrites = true
        say("mark visit done for kavitha")
        val reply = say("haan")
        assertEquals(VaaniStatus.FAILED, reply.status)
    }

    @Test
    fun readingsAreReadBackAndCanBeCorrected() {
        say("open lakshmi family")
        val first = say("record bp 120 over 80")
        assertEquals(listOf<Any>("120/80", "Diya Kumari"), first.lines.single().args)
        val corrected = say("no, 130 over 85")
        assertEquals(listOf<Any>("130/85", "Diya Kumari"), corrected.lines.single().args)
        say("yes")
        assertEquals("130/85" to "", host.readings["V3"])
    }

    @Test
    fun asksForWhatIsMissing() {
        assertEquals(listOf(VaaniKey.WHICH_FAMILY), say("add a follow up visit").keys())
        assertEquals(VaaniStatus.CONFIRM, say("lakshmi family").status)
        say("ok")
        assertEquals(5, host.visits.size)

        assertEquals(listOf(VaaniKey.ASK_LAST_PERIOD), say("calculate due date").keys())
        assertEquals(listOf(VaaniKey.DUE_DATE), say("10 weeks ago").keys())
    }

    @Test
    fun anUnknownNameNeverFallsBackToTheSelectedPerson() {
        say("open lakshmi family")
        val reply = say("mark visit done for gopal")
        assertEquals(listOf(VaaniKey.WHICH_FAMILY), reply.keys())
        assertTrue(host.visits.none { it.id != "V4" && it.done })
    }

    @Test
    fun anotherCommandInsteadOfYesSavesNothing() {
        say("mark visit done for kavitha")
        val reply = say("show lakshmi family")
        assertEquals(VaaniKey.NOTHING_SAVED, reply.keys().first())
        assertEquals("HH-103", host.openFamilyId)
        say("yes")
        assertTrue(!host.visits.first { it.id == "V1" }.done)
    }

    @Test
    fun oldContextExpires() {
        say("mark visit done for kavitha")
        clock += 3 * 60_000L
        say("yes")
        assertTrue(!host.visits.first { it.id == "V1" }.done)
    }

    @Test
    fun aMissedVisitIsMovedOnlyAfterTheDateIsConfirmed() {
        assertEquals(listOf(VaaniKey.ASK_NEW_DATE), say("reschedule kavitha visit").keys())
        assertEquals(VaaniStatus.CONFIRM, say("tomorrow").status)
        assertTrue(host.moved.isEmpty())
        say("no, after 3 days")
        say("yes")
        assertEquals(3, host.moved["V1"])
        // It is no longer part of today's pending work.
        assertEquals(listOf(VaaniFilter.PENDING, 2), say("how many visits today").lines.single().args)
    }

    @Test
    fun possessivesAreNotReadAsFamilyNames() {
        say("mera BP wala families dikhao")
        assertEquals(VaaniFilter.HYPERTENSION, host.shownFilter)
        assertEquals("", host.shownQuery)
    }

    @Test
    fun settingsNeedConfirmation() {
        // A clear language command changes the language at once and answers in it (see VaaniLanguageTest);
        // the other settings still wait for a yes.
        val reply = say("change language to telugu")
        assertEquals(VaaniStatus.DONE, reply.status)
        assertEquals("te", host.language)
        assertEquals("te", reply.language)

        say("dark mode")
        assertEquals(null, host.setting)
        say("అవును")
        assertEquals(VaaniSetting.DARK_THEME, host.setting)

        assertEquals(VaaniStatus.CONFIRM, say("battery saver band karo").status)
        say("haan")
        assertEquals(VaaniSetting.BATTERY_SAVER_OFF, host.setting)
    }

    @Test
    fun languageIsTheOnlySettingAppliedWithoutAYes() {
        // Policy (see VoiceDatasetTest): switching the app language is immediate and reversible and touches no record,
        // because the reply has to come back in the new language. Nothing else may change before a yes.
        assertEquals("en", host.language)
        say("dark mode")
        say("battery saver band karo")
        assertEquals("en", host.language)
        assertEquals(null, host.setting)
        val reply = say("speak in Telugu")
        assertEquals(VaaniStatus.DONE, reply.status)
        assertEquals("te", host.language)
        assertEquals(null, host.setting)
    }

    @Test
    fun aDangerSignWinsOverEverything() {
        say("mark visit done for kavitha")
        val reply = say("she is bleeding heavily")
        assertEquals(VaaniStatus.EMERGENCY, reply.status)
        assertEquals("ANC-01-RED", host.danger)
        say("yes")
        assertTrue(!host.visits.first { it.id == "V1" }.done)
    }

    @Test
    fun healthQuestionsGoToTheBookNotToAList() {
        listOf(
            "when is the next pentavalent vaccine due?",
            "paracetamol dose for the newborn",
            "newborn feeding",
            "how to prepare ORS",
            "गर्भवती महिला को क्या खाना चाहिए"
        ).forEach { question ->
            val before = host.asked.size
            say(question)
            assertEquals(question, before + 1, host.asked.size)
        }
        assertTrue("a question moved the screen: ${host.opened}", host.opened.isEmpty())
    }

    @Test
    fun noiseIsAdmittedNotGuessed() {
        assertEquals(VaaniStatus.NOT_UNDERSTOOD, say("blue banana tomorrow").status)
        assertTrue(host.asked.isEmpty() && host.opened.isEmpty())
        runBlocking { assertEquals(VaaniStatus.NOT_UNDERSTOOD, engine.handle("open outbox", 0.1f).status) }
    }

    @Test
    fun explainsRepeatsAndHelps() {
        say("open outbox")
        assertEquals(listOf<Any>(VaaniScreen.OUTBOX), say("explain this").lines.single().args)
        assertEquals(listOf(VaaniKey.EXPLAIN), say("repeat").keys())
        assertEquals(listOf(VaaniKey.HELP), say("what can you do").keys())
        assertEquals(VaaniStatus.STOPPED, say("stop").status)
    }
}
