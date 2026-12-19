package com.hc05.companion

import com.hc05.companion.core.ai.runtime.ProtocolDrivenSafetyEngine
import com.hc05.companion.ui.sakhi.SakhiCases
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** The lesson answers come from the safety engine, so check it says what a trainer would say. */
class SakhiCasesTest {

    @Test
    fun practiceCases_haveTheExpectedAnswers() = runBlocking {
        val engine = ProtocolDrivenSafetyEngine(hasVerifiedCorpusProvider = { true })
        val expected = listOf(true, false, true, true, false, true)
        val actual = SakhiCases.all.map { SakhiCases.needsReferral(it, engine) }
        assertEquals(SakhiCases.all.map { it.facts }.zip(expected), SakhiCases.all.map { it.facts }.zip(actual))
    }
}
