package com.hc05.companion.core.ai.runtime

import com.hc05.companion.core.ai.AssistantEngineStatus
import com.hc05.companion.core.ai.AssistantGateway
import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.AssistantResponse
import com.hc05.companion.core.ai.ModelAvailability
import com.hc05.companion.core.h5.H5Engine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class VagueQuestionTest {
    private val engine = H5Engine()
    private val gateway = H5AssistantGateway({ engine }, ProtocolDrivenSafetyEngine(hasVerifiedCorpusProvider = { true }),
        object : AssistantGateway {
            override val engineStatus = flowOf(AssistantEngineStatus(true, true, ModelAvailability.READY))
            override suspend fun processQuery(query: AssistantQuery): AssistantResponse = error("must not be consulted")
        })

    private fun ask(q: String) = runBlocking { gateway.processQuery(AssistantQuery(q, "en")) }

    @Test fun tooLittleToGoOnGetsAQuestionBackNotAProtocolPage() {
        for (q in listOf("fever", "tablet", "baby", "vaccine", "she is not well", "baby is not well", "pain", "she has pain", "sugar", "weight",
            "what should I do", "bukhar", "dard hai", "tabiyat kharab hai", "teeka", "ulti", "జ్వరం", "నొప్పి", "పాపకి బాలేదు", "?")) {
            val r = ask(q)
            assertTrue("$q -> $r", r is AssistantResponse.Clarification)
        }
    }

    @Test fun aDangerSignIsStillReferredHoweverShort() {
        for (q in listOf("bleeding", "khoon", "fits", "ఫిట్స్")) assertTrue(q, ask(q) is AssistantResponse.EmergencyReferral)
    }

    @Test fun aRealQuestionIsStillAnswered() {
        for (q in listOf("How do I prepare ORS?", "When is the second pentavalent dose due?", "ORS ఎలా తయారు చేయాలి?"))
            assertTrue(q, ask(q) is AssistantResponse.ProtocolAnswer)
    }

    @Test fun everyDangerOptionOfferedLeadsToReferral() {
        for (language in listOf("en", "hi", "te")) {
            for (option in VagueQuestion.ask(AssistantQuery("", language), language).options)
                assertTrue("$language: $option -> ${ask(option)}", ask(option) is AssistantResponse.EmergencyReferral)
        }
    }
}
