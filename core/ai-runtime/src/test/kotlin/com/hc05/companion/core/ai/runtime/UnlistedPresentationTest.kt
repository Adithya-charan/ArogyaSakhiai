package com.hc05.companion.core.ai.runtime

import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.SafetyPreCheckResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Complaints the protocol book does not describe, and the false alarms around them. Whether any of
 * them should be a red referral is a clinician's decision; until then the app asks about listed
 * signs and tells the worker to contact the ANM or doctor.
 */
class UnlistedPresentationTest {

    private val engine = ProtocolDrivenSafetyEngine(hasVerifiedCorpusProvider = { true })

    private enum class Outcome { REFER, CLARIFY, OTHER }

    private fun outcome(text: String, lang: String = "en"): Outcome = runBlocking {
        when (engine.evaluatePreInference(AssistantQuery(text, lang))) {
            is SafetyPreCheckResult.EmergencyEscalation -> Outcome.REFER
            is SafetyPreCheckResult.ClarificationNeeded -> Outcome.CLARIFY
            else -> Outcome.OTHER
        }
    }

    private fun assertAll(expected: Outcome, vararg lines: String) {
        val wrong = lines.map { it to outcome(it) }.filter { it.second != expected }
        assertTrue("expected $expected, got $wrong", wrong.isEmpty())
    }

    @Test
    fun unlistedComplaintsAreAskedAboutNotAnswered() = assertAll(
        Outcome.CLARIFY,
        "Baby has not passed urine for 3 days",
        "the child has stopped passing urine",
        "there is no urine since yesterday",
        "bachche ka peshab band hai",
        "बच्चे को पेशाब नहीं हो रहा",
        "బిడ్డకు మూత్రం రావడం లేదు",
        "Water broke and green fluid",
        "her water bag has burst",
        "meconium seen",
        "हरा पानी निकल रहा है",
        "ఉమ్మనీరు పోతోంది",
        "Bahut tez bukhar aur akdan",
        "pura badan akad gaya",
        "बुखार और बदन में अकड़न"
    )

    @Test
    fun listedSignBesideAnUnlistedOneStillRefers() = assertAll(
        Outcome.REFER,
        "water broke and heavy bleeding",
        "no urine and fits",
        "bukhar aur akdan, jhatke aa rahe hain"
    )

    @Test
    fun otherWordingsOfListedSignsRefer() = assertAll(
        Outcome.REFER,
        "her sari is soaked with blood",
        "the child went stiff and is jerking",
        "baby turned blue around the lips",
        "newborn will not suck at all",
        "बच्चे का शरीर ठंडा पड़ गया है",
        "బిడ్డ పాలు పట్టడం లేదు",
        "bidda oopiri teesukoleka pothondi"
    )

    @Test
    fun lowBloodIsNotBleeding() {
        listOf("Raktham takkuva", "raktham takkuvaga undi", "రక్తం తక్కువగా ఉంది", "ఆమెకు రక్తం తక్కువ").forEach {
            assertTrue("$it raised a referral", outcome(it) != Outcome.REFER)
        }
        assertAll(Outcome.REFER, "raktham takkuva ga vastundi", "రక్తం తక్కువగా వస్తుంది", "raktham chala potundi")
    }

    @Test
    fun ordinaryQuestionsRaiseNoAlarm() = assertAll(
        Outcome.OTHER,
        "how often should a newborn pass urine",
        "when is a urine test done in pregnancy",
        "the baby is passing urine normally",
        "peshab mein jalan nahi hai",
        "how long should drinking water be boiled",
        "akdan nahi hai",
        "ghutne mein akdan rehti hai"
    )

    @Test
    fun everyOfferedAnswerRefersInAllThreeLanguages() = runBlocking {
        val questions = listOf("no urine since morning", "water broke", "akdan hai", "the mother is unwell")
        for (lang in listOf("en", "te", "hi")) {
            for (question in questions) {
                val asked = engine.evaluatePreInference(AssistantQuery(question, lang))
                    as SafetyPreCheckResult.ClarificationNeeded
                assertEquals("three answers for $question", 3, asked.suggestedOptions.size)
                asked.suggestedOptions.forEach { option ->
                    assertEquals("$lang: \"$option\" offered for \"$question\"", Outcome.REFER, outcome(option, lang))
                }
            }
        }
    }
}
