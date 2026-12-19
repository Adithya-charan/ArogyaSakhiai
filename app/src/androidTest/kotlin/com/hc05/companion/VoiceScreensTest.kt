package com.hc05.companion

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val HEADING_LINES = 6

/** Every screen, by voice. Its own class because 84 commands take a few minutes. */
@RunWith(AndroidJUnit4::class)
class VoiceScreensTest {
    private val app = AppDriver()

    /** English, Hindi and Telugu must land on the same screen, and no two screens may look alike. */
    @Test
    fun everyScreenOpensByVoiceInThreeLanguages() {
        val screens = linkedMapOf(
            "home" to listOf("go home", "होम पर जाओ", "హోమ్\u200Cకి వెళ్ళు"),
            "today" to listOf("show today's visits", "आज की विजिट दिखाओ", "ఈ రోజు విజిట్\u200Cలు చూపించు"),
            "ask" to listOf("I want to ask a question", "मुझे एक सवाल पूछना है", "నాకు ఒక ప్రశ్న అడగాలి"),
            "learn" to listOf("open the learning section", "अभ्यास वाला भाग खोलो", "నేర్చుకునే విభాగం తెరవండి"),
            "device" to listOf("open settings", "सेटिंग खोलो", "సెట్టింగులు తెరవండి"),
            "families" to listOf("open the household register", "परिवार रजिस्टर खोलो", "కుటుంబాల జాబితా చూపించు"),
            "outbox" to listOf("open the outbox", "आउटबॉक्स खोलो", "అవుట్\u200Cబాక్స్ తెరవండి"),
            "profile" to listOf("open my profile", "मेरी प्रोफाइल खोलो", "నా ప్రొఫైల్ చూపించు"),
            "protocols" to listOf("open the protocol book", "प्रोटोकॉल की किताब खोलो", "ప్రోటోకాల్ పుస్తకం తెరవండి"),
            "calculators" to listOf("open the calculator", "कैलकुलेटर खोलो", "కాలిక్యులేటర్ తెరవండి"),
            "language" to listOf("open language settings", "भाषा की सेटिंग खोलो", "భాష సెట్టింగ్ తెరవండి"),
            "emergency" to listOf("open emergency", "इमरजेंसी खोलो", "ఎమర్జెన్సీ తెరవండి"),
            "care" to listOf("open appointments", "अपॉइंटमेंट खोलो", "అపాయింట్‌మెంట్లు తెరవండి"),
            "model" to listOf("open the ai model", "मॉडल खोलो", "మోడల్ తెరవండి")
        )
        app.freshApp().use {
            // The first command in a cold app is slower than the rest: warm up so no screen is judged on it.
            app.say("go home"); app.closeSakhi(); app.settle()
            val shown = mutableMapOf<String, String>()
            val wrong = mutableListOf<String>()
            for ((screen, sentences) in screens) {
                val results = sentences.map { sentence ->
                    app.say(if (screen == "home") "open the calculator" else "go home")
                    app.say(sentence)
                    app.closeSakhi()
                    app.settle()
                    // Digits are dropped: free storage changes between one look and the next.
                    app.screenText().lines().filter { it.isNotBlank() }.take(HEADING_LINES)
                        .joinToString(" | ").replace(Regex("\\d+"), "#")
                }
                app.report("$screen: ${results[0]}")
                results.drop(1).forEachIndexed { index, other ->
                    if (other != results[0]) wrong += "$screen: \"${sentences[index + 1]}\" showed $other"
                }
                shown[screen] = results[0]
            }
            shown.entries.groupBy { it.value }.values.filter { it.size > 1 }
                .forEach { same -> wrong += "${same.joinToString { it.key }} look the same: ${same.first().value}" }
            assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
        }
    }
}
