package com.hc05.companion.ui.viewmodel

import android.speech.SpeechRecognizer
import com.hc05.companion.core.ai.AssistantResponse
import com.hc05.companion.core.ai.AssistantStreamEvent
import com.hc05.companion.ui.sakhi.VoiceProblem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantStatesTest {
    @Test fun anExceptionBecomesTheAskAPersonState() = runBlocking {
        val events = flow<AssistantStreamEvent> { throw IllegalStateException("engine broke") }.orUnavailable().toList()
        val last = events.single() as AssistantStreamEvent.FinalResponse
        assertTrue(last.response is AssistantResponse.EngineUnavailable)
    }

    @Test fun theExceptionMessageIsNotShownToTheWorker() = runBlocking {
        val events = flow<AssistantStreamEvent> { throw IllegalStateException("row for SYN-1042") }.orUnavailable().toList()
        val response = (events.single() as AssistantStreamEvent.FinalResponse).response as AssistantResponse.EngineUnavailable
        assertEquals(null, response.errorMessage)
    }

    @Test fun aFailureHalfWayThroughStillEndsInTheAskAPersonState() = runBlocking {
        val events = flow {
            emit(AssistantStreamEvent.PartialAnswer("Give"))
            throw IllegalStateException("model died")
        }.orUnavailable().toList()
        assertEquals(2, events.size)
        assertTrue((events.last() as AssistantStreamEvent.FinalResponse).response is AssistantResponse.EngineUnavailable)
    }

    @Test fun anEmergencyIsPassedThroughUnchanged() = runBlocking {
        val emergency = AssistantStreamEvent.FinalResponse(AssistantResponse.EmergencyReferral("Refer now", emptyList(), "Go now"))
        assertEquals(listOf<AssistantStreamEvent>(emergency), flow<AssistantStreamEvent> { emit(emergency) }.orUnavailable().toList())
    }

    @Test fun cancellingIsNotTreatedAsAFailure() {
        assertThrows(CancellationException::class.java) {
            runBlocking { flow<AssistantStreamEvent> { throw CancellationException("stop tapped") }.orUnavailable().toList() }
        }
    }

    @Test fun eachVoiceFailureGetsItsOwnAdvice() {
        assertEquals(VoiceProblem.NOT_HEARD, VoiceProblem.of(SpeechRecognizer.ERROR_SPEECH_TIMEOUT))
        assertEquals(VoiceProblem.NOT_HEARD, VoiceProblem.of(SpeechRecognizer.ERROR_NO_MATCH))
        assertEquals(VoiceProblem.MIC_DENIED, VoiceProblem.of(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS))
        assertEquals(VoiceProblem.MIC_DID_NOT_OPEN, VoiceProblem.of(SpeechRecognizer.ERROR_AUDIO))
        assertEquals(VoiceProblem.MIC_DID_NOT_OPEN, VoiceProblem.of(SpeechRecognizer.ERROR_RECOGNIZER_BUSY))
        assertEquals(VoiceProblem.LANGUAGE_NOT_ON_PHONE, VoiceProblem.of(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE))
        assertEquals(VoiceProblem.LANGUAGE_NOT_ON_PHONE, VoiceProblem.of(SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED))
        assertEquals(VoiceProblem.OTHER, VoiceProblem.of(SpeechRecognizer.ERROR_CLIENT))
    }
}
