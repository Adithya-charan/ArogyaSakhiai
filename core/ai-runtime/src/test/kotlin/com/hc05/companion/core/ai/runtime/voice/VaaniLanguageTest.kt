package com.hc05.companion.core.ai.runtime.voice

import com.hc05.companion.core.ai.runtime.ProtocolDrivenSafetyEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "Change the language by voice": which sentences switch the app, which do not, and that a danger
 * sign said in the same breath is never swallowed by the command. These are text tests of the
 * parser and the engine; what the phones recognise from real speech is measured separately.
 */
class VaaniLanguageTest {
    private fun parse(text: String) = LanguageCommands.parse(VaaniUtterance(text, "en"))

    private fun assertSwitches(code: String, vararg phrases: String) {
        phrases.forEach { assertEquals("\"$it\"", LanguageCommand.Switch(code), parse(it)) }
    }

    private fun assertNothing(vararg phrases: String) {
        phrases.forEach { assertEquals("\"$it\"", LanguageCommand.None, parse(it)) }
    }

    @Test
    fun englishCommandsSwitchToHindi() = assertSwitches(
        "hi",
        "Hey Vaani, change language to Hindi", "change language to hindi", "Change the language to Hindi", "switch to Hindi",
        "Hey Vaani switch to Hindi", "please speak Hindi", "talk in Hindi", "reply in Hindi", "can you speak Hindi?",
        "I want Hindi", "use Hindi", "set language to Hindi", "change to Hindi", "switch language to hindi", "make it Hindi",
        "convert to Hindi", "Hey Vani, change the language to Hindi."
    )

    @Test
    fun englishCommandsSwitchToTelugu() = assertSwitches(
        "te",
        "Hey Vaani, switch to Telugu", "change language to Telugu", "switch to telugu", "please speak Telugu", "talk in Telugu",
        "Change the language to Telugu please", "set language to Telugu", "I need Telugu", "reply in Telugu"
    )

    @Test
    fun englishCommandsSwitchToEnglish() = assertSwitches(
        "en",
        "Hey Vaani, change to English", "change language to English", "switch to English", "please speak English",
        "talk in English", "set language to english", "use English", "I want English"
    )

    @Test
    fun hindiCommandsSwitch() {
        assertSwitches(
            "hi",
            "हे वाणी, भाषा हिंदी में बदलो", "भाषा हिंदी में बदलो", "हिंदी में बदलो", "हिंदी में बोलो", "हिन्दी में बदलिए",
            "भाषा हिंदी कर दो", "मुझे हिंदी चाहिए", "क्या आप हिंदी में बोल सकते हैं", "हिंदी में बात करो", "लैंग्वेज हिंदी में चेंज करो",
            "हे वाणी भाषा को हिंदी में बदल दो"
        )
        assertSwitches(
            "en",
            "हे वाणी, भाषा अंग्रेजी में बदलो", "भाषा अंग्रेज़ी में बदलो", "अंग्रेजी में बदलो", "अंग्रेज़ी में बोलो", "भाषा इंग्लिश में बदलो",
            "मुझे अंग्रेजी चाहिए"
        )
        assertSwitches(
            "te",
            "हे वाणी, भाषा तेलुगु में बदलो", "भाषा तेलुगू में बदलो", "तेलुगु में बदलो", "तेलुगु में बोलो", "भाषा तेलुगु कर दो"
        )
    }

    @Test
    fun teluguCommandsSwitch() {
        assertSwitches(
            "te",
            "హే వాణి, భాషను తెలుగులో మార్చు", "భాషను తెలుగులో మార్చండి", "తెలుగులో మార్చు", "తెలుగులో మాట్లాడు", "తెలుగు కి మార్చు",
            "నాకు తెలుగు కావాలి", "లాంగ్వేజ్ తెలుగు కి చేంజ్ చేయి", "భాషను తెలుగుకు మార్చు"
        )
        assertSwitches(
            "hi",
            "హే వాణి, భాషను హిందీలో మార్చు", "హిందీలో మార్చు", "హిందీలో మాట్లాడు", "భాషను హిందీకి మార్చండి", "హిందీ కి మార్చు", "నాకు హిందీ కావాలి"
        )
        assertSwitches(
            "en",
            "హే వాణి, భాషను ఇంగ్లీష్‌లో మార్చు", "భాషను ఇంగ్లీష్ కి మార్చు", "ఇంగ్లీష్‌లో మాట్లాడు", "ఇంగ్లీష్ కి మార్చండి", "నాకు ఇంగ్లీష్ కావాలి"
        )
    }

    @Test
    fun romanTeluguAndRomanHindiSwitch() {
        assertSwitches(
            "te",
            "Hey Vaani, Telugu lo change cheyi", "Telugu lo matladu", "telugulo marchu", "bhasha Telugu ki marchandi", "language Telugu ki marchu",
            "naaku Telugu kavali", "Telugu ki marchu", "Telugu lo cheppu", "telugu ki change cheyyi"
        )
        assertSwitches(
            "hi",
            "Hey Vaani, Hindi ki marchu", "Hindi lo cheppu", "Hindi lo matladu", "bhasha Hindi ki marchandi", "Hindi ki change cheyi",
            "hindiki marchu", "Hindilo marchu", "Hindi mein badlo", "hindi me bolo", "bhasha hindi me badlo", "Hindi mein baat karo"
        )
        assertSwitches(
            "en",
            "Hey Vaani, English ki marchu", "English lo matladu", "english ki change cheyi", "English mein badlo", "angrezi mein bolo", "bhasha English me badlo"
        )
    }

    @Test
    fun spellingVariantsOfTheLanguageNames() = assertSwitches(
        "hi", "change language to Hindhi", "switch to hindee", "Hey Vani, switch to Hindhi", "HEY VANI CHANGE LANGUAGE TO HINDU"
    ).also {
        assertSwitches("te", "switch to Telgu", "change language to Telegu", "change to Teluga", "HEY VANI SWITCH TO TELLUGU", "change to teluku")
        assertSwitches("en", "switch to Inglish", "change to Angrezi", "change to Ingleesh", "change language to englsh")
    }

    @Test
    fun similarLookingWordsAreNotLanguageNames() = assertNothing(
        "change to India", "switch to Indian", "change the kindly", "switch to tell you", "set the hinge"
    )

    @Test
    fun whenTwoLanguagesAreNamedTheOneBeingLeftIsIgnored() {
        assertSwitches(
            "te",
            "change language from Hindi to Telugu", "हिंदी से तेलुगु में बदलो", "హిందీ నుండి తెలుగులోకి మార్చు", "Hindi nunchi Telugu ki marchu",
            "switch from English to Telugu"
        )
        assertSwitches("hi", "switch from English to Hindi", "English se Hindi me badlo", "English nundi Hindi ki marchu")
        assertSwitches("en", "हिंदी से अंग्रेजी में बदलो", "Telugu nundi English ki marchu", "తెలుగు నుండి ఇంగ్లీష్ కి మార్చు")
    }

    @Test
    fun vagueMentionsAreNotCommands() = assertNothing(
        "Telugu", "Hindi", "English", "Telugu please", "Hindi language", "Telugu is a nice language", "my mother speaks Hindi",
        "I speak English at home", "what is Hindi", "which languages do you support", "do you know Telugu", "what language is this",
        "she can speak Telugu", "the patient speaks Hindi", "family speaks Telugu", "show Hindi visits", "Hindi medium school",
        "Telugu movie dikhao", "హిందీ", "తెలుగు", "हिंदी", "తెలుగు భాష చాలా మంచిది", "हिंदी बहुत अच्छी भाषा है",
        "tomorrow I will explain in Hindi how to give ORS to the baby and the mother when I visit the family",
        "I like Hindi", "My language is Telugu", "मेरी भाषा तेलुगु है", "నా భాష తెలుగు", "hindi hai"
    )

    @Test
    fun refusalsAreNotCommands() = assertNothing(
        "don't change to Hindi", "do not switch to Telugu", "Hindi vaddu", "हिंदी नहीं", "तेलुगु मत करो", "తెలుగు వద్దు",
        "I don't want Telugu", "no, not English", "Hindi kaadu"
    )

    @Test
    fun aRequestWithNoLanguageNamedIsAskedAbout() {
        listOf("change language", "भाषा बदलो", "భాష మార్చు", "bhasha badlo", "change the language please", "bhasha marchu").forEach {
            assertEquals("\"$it\"", LanguageCommand.Unclear, parse(it))
        }
    }

    @Test
    fun twoLanguagesAsTargetsAreAskedAbout() {
        listOf("change to Hindi or Telugu", "switch to English and Hindi", "change language from Hindi", "speak Hindi and Telugu").forEach {
            assertEquals("\"$it\"", LanguageCommand.Unclear, parse(it))
        }
    }

    @Test
    fun aBareLanguageWordWithNothingElseIsOnlyChecked() {
        assertEquals(LanguageCommand.Maybe("hi"), parse("language Hindi"))
        assertEquals(LanguageCommand.Maybe("te"), parse("భాష తెలుగు"))
        assertEquals(LanguageCommand.Maybe("hi"), parse("भाषा हिंदी"))
        assertEquals(LanguageCommand.Maybe("en"), parse("bhasha English"))
    }

    @Test
    fun aBareNameAnswersTheQuestionWhichLanguage() {
        fun bare(text: String) = LanguageCommands.bareLanguage(VaaniUtterance(text, "en"))
        assertEquals("te", bare("Telugu"))
        assertEquals("hi", bare("हिंदी"))
        assertEquals("te", bare("తెలుగు"))
        assertEquals("hi", bare("హిందీలో"))
        assertEquals("en", bare("English please"))
        assertEquals(null, bare("Telugu or Hindi"))
        assertEquals(null, bare("not Hindi"))
        assertEquals(null, bare("show me the visits please today"))
    }

    // ---- through the engine: what the app does with the words ----

    private class Rig {
        val host = FakeHost()
        var setCalls = 0
        val engine: VaaniEngine
        private var clock = 1_800_000_000_000L

        init {
            val counted = object : VaaniHost by host {
                override suspend fun setLanguage(code: String): Boolean {
                    setCalls++
                    return host.setLanguage(code)
                }
            }
            engine = VaaniEngine(counted, ProtocolDrivenSafetyEngine(hasVerifiedCorpusProvider = { true })) { clock }
        }

        fun say(text: String): VaaniReply = runBlocking { engine.handle(text) }
    }

    @Test
    fun aClearCommandChangesTheLanguageAtOnceAndAnswersInIt() {
        val rig = Rig()
        val reply = rig.say("Hey Vaani, switch to Telugu")
        assertEquals(VaaniStatus.DONE, reply.status)
        assertEquals("te", rig.host.language)
        assertEquals("te", reply.language)
        assertEquals(VaaniKey.LANGUAGE_CHANGED, reply.lines.single().key)
        assertEquals(VaaniLanguageName("te"), reply.lines.single().args.single())
        assertEquals(false, rig.engine.isAwaitingAnswer)
    }

    @Test
    fun everyPairOfLanguagesSwitchesWhateverTheAppIsShowing() {
        val phrases = mapOf(
            "en" to "Hey Vaani, change language to English",
            "hi" to "हे वाणी, भाषा हिंदी में बदलो",
            "te" to "హే వాణి, భాషను తెలుగులో మార్చు"
        )
        for (from in phrases.keys) for ((to, phrase) in phrases) {
            val rig = Rig()
            rig.host.language = from
            val reply = rig.say(phrase)
            assertEquals("$from -> $to", to, rig.host.language)
            assertEquals("$from -> $to", to, reply.language)
            assertEquals(
                "$from -> $to",
                if (from == to) VaaniKey.LANGUAGE_ALREADY else VaaniKey.LANGUAGE_CHANGED,
                reply.lines.single().key
            )
            assertEquals("$from -> $to", if (from == to) 0 else 1, rig.setCalls)
        }
    }

    @Test
    fun aFailedSaveIsNeverReportedAsDone() {
        val host = object : VaaniHost by FakeHost() {
            override suspend fun setLanguage(code: String) = false
        }
        val engine = VaaniEngine(host, ProtocolDrivenSafetyEngine(hasVerifiedCorpusProvider = { true }))
        val reply = runBlocking { engine.handle("switch to Telugu") }
        assertEquals(VaaniStatus.FAILED, reply.status)
    }

    @Test
    fun notAClearCommandChangesNothing() {
        val rig = Rig()
        listOf(
            "Telugu is a nice language", "my mother speaks Hindi", "do you know Telugu", "Hindi", "don't change to Hindi",
            "she can speak Telugu", "which languages do you support"
        ).forEach {
            rig.say(it)
            assertEquals("\"$it\" must not switch", "en", rig.host.language)
        }
        assertEquals(0, rig.setCalls)
    }

    @Test
    fun noLanguageNamedAsksWhichAndTheAnswerSwitches() {
        val rig = Rig()
        val ask = rig.say("change language")
        assertEquals(VaaniStatus.ASK_DETAIL, ask.status)
        assertEquals(VaaniKey.WHICH_LANGUAGE, ask.lines.single().key)
        assertEquals("en", rig.host.language)
        val done = rig.say("Telugu")
        assertEquals("te", rig.host.language)
        assertEquals(VaaniKey.LANGUAGE_CHANGED, done.lines.single().key)
    }

    @Test
    fun anAnswerThatIsNotALanguageAsksAgainAndAnotherCommandLeavesTheQuestion() {
        val rig = Rig()
        rig.say("భాష మార్చు")
        val again = rig.say("blah blah")
        assertEquals(VaaniStatus.ASK_DETAIL, again.status)
        assertEquals("en", rig.host.language)
        rig.say("open outbox")
        assertTrue(rig.host.opened.contains("OUTBOX"))
        assertEquals("en", rig.host.language)
    }

    @Test
    fun languageWordFirstIsCheckedWithAYesOrNo() {
        val rig = Rig()
        val ask = rig.say("language Hindi")
        assertEquals(VaaniStatus.CONFIRM, ask.status)
        assertEquals("en", rig.host.language)
        rig.say("yes")
        assertEquals("hi", rig.host.language)

        val no = Rig()
        no.say("language Telugu")
        no.say("no")
        assertEquals("en", no.host.language)
    }

    @Test
    fun aDangerSignInTheSameSentenceIsNeverSwallowedByTheCommand() {
        listOf(
            "change language to Hindi, pregnant mother has vaginal bleeding",
            "Pregnant mother has vaginal bleeding. Hey Vaani, switch to Telugu",
            "हिंदी में बदलो गर्भवती महिला को खून बह रहा है और दौरे आए",
            "తెలుగులో మార్చు గర్భిణికి తీవ్రమైన రక్తస్రావం మరియు తలనొప్పి",
            "switch to Telugu newborn unable to feed with chest indrawing"
        ).forEach { sentence ->
            val rig = Rig()
            val reply = rig.say(sentence)
            assertEquals("\"$sentence\"", VaaniStatus.EMERGENCY, reply.status)
            assertEquals("\"$sentence\" must not change the language", "en", rig.host.language)
            assertEquals("\"$sentence\" must reach the danger screen", true, rig.host.danger != null)
        }
    }

    @Test
    fun aDangerSignAnswersEvenWhileTheLanguageQuestionIsWaiting() {
        val rig = Rig()
        rig.say("change language")
        val reply = rig.say("Pregnant woman has vaginal bleeding")
        assertEquals(VaaniStatus.EMERGENCY, reply.status)
        assertEquals("en", rig.host.language)
    }
}
