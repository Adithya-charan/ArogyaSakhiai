package com.hc05.companion.core.ai.runtime.voice

import com.hc05.companion.core.ai.runtime.MultilingualQueryNormalizer
import org.junit.Assert.assertEquals
import org.junit.Test

class SpokenNumbersTest {

    private fun reading(text: String) =
        MultilingualQueryNormalizer.parseBloodPressureReadings(SpokenNumbers.toDigits(text)).singleOrNull()

    @Test
    fun spokenReadingsBecomeDigits() {
        assertEquals(150 to 100, reading("record bp one fifty by hundred"))
        assertEquals(150 to 100, reading("blood pressure one hundred and fifty over one hundred"))
        assertEquals(140 to 90, reading("one forty by ninety"))
        assertEquals(150 to 100, reading("बीपी एक सौ पचास बटा सौ"))
        assertEquals(150 to 95, reading("डेढ़ सौ बाय पचानवे"))
        assertEquals(150 to 100, reading("బీపీ నూట యాభై బై వంద"))
        assertEquals(162 to 108, reading("నూట అరవై రెండు బై నూట ఎనిమిది"))
    }

    @Test
    fun temperaturesAndDatesBecomeDigits() {
        assertEquals("temperature 38.5 celsius", SpokenNumbers.toDigits("temperature thirty eight point five degrees celsius"))
        assertEquals("101 fahrenheit", SpokenNumbers.toDigits("one hundred one fahrenheit"))
        assertEquals("move it to 12 december", SpokenNumbers.toDigits("move it to twelve december"))
        assertEquals("5 december", SpokenNumbers.toDigits("five december"))
        assertEquals("move it in 5 days", SpokenNumbers.toDigits("move it in five days"))
        assertEquals("5 दिन बाद", SpokenNumbers.toDigits("पांच दिन बाद"))
        assertEquals("5 రోజుల తర్వాత", SpokenNumbers.toDigits("ఐదు రోజుల తర్వాత"))
    }

    @Test
    fun smallNumbersAndOrdinaryWordsAreLeftAlone() {
        for (text in listOf(
            "which one is overdue", "fever for three days", "तीन दिन से बुखार",
            "మూడు రోజుల నుండి జ్వరం", "open the second one", "baby is not breathing"
        )) assertEquals(text, SpokenNumbers.toDigits(text))
    }
}

class SpeechEndpointerTest {

    /** 100 ms of a steady signal at the given loudness. */
    private fun frame(loudness: Float) = FloatArray(1600) { if (it % 2 == 0) loudness else -loudness }

    private fun SpeechEndpointer.feed(loudness: Float, milliseconds: Int): SpeechEndpointer.State {
        var state = SpeechEndpointer.State.WAITING
        repeat(milliseconds / 100) { state = accept(frame(loudness)) }
        return state
    }

    @Test
    fun speechEndsAfterAPause() {
        val endpointer = SpeechEndpointer()
        assertEquals(SpeechEndpointer.State.WAITING, endpointer.feed(0.002f, 800))
        assertEquals(SpeechEndpointer.State.SPEAKING, endpointer.feed(0.08f, 1500))
        assertEquals(SpeechEndpointer.State.SPEAKING, endpointer.feed(0.002f, 600))
        assertEquals(SpeechEndpointer.State.FINISHED, endpointer.feed(0.002f, 500))
    }

    @Test
    fun speakingStraightAwayIsStillHeard() {
        val endpointer = SpeechEndpointer()
        assertEquals(SpeechEndpointer.State.SPEAKING, endpointer.feed(0.1f, 1000))
        assertEquals(SpeechEndpointer.State.FINISHED, endpointer.feed(0.003f, 1100))
    }

    @Test
    fun aQuietRoomTimesOutAndEndlessNoiseIsCut() {
        assertEquals(SpeechEndpointer.State.NOTHING_HEARD, SpeechEndpointer().feed(0.003f, 6000))
        assertEquals(SpeechEndpointer.State.FINISHED, SpeechEndpointer().feed(0.2f, 12000))
    }
}
