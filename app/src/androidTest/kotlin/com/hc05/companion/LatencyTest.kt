package com.hc05.companion

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.runtime.voice.VaaniEngine
import com.hc05.companion.core.ai.runtime.voice.VaaniFilter
import com.hc05.companion.core.ai.runtime.voice.VaaniScreen
import com.hc05.companion.ui.vaani.AppVaaniHost
import com.hc05.companion.ui.vaani.VaaniNavigator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Prints how long the text half of a voice command takes on this device. It records figures and
 * asserts nothing: an emulator is not a phone.
 */
@RunWith(AndroidJUnit4::class)
class LatencyTest {

    @Test
    fun textStepsOfAVoiceCommand() = runBlocking {
        val app = AppDriver()
        val container = app.container
        container.repository.ensureInitialized()
        val navigator = object : VaaniNavigator {
            override val screen = VaaniScreen.HOME
            override val openFamilyId: String? = null
            override fun open(screen: VaaniScreen) = Unit
            override fun back() = true
            override fun openFamily(familyId: String) = Unit
            override fun showVisits(filter: VaaniFilter) = Unit
            override fun showFamilies(filter: VaaniFilter, query: String) = Unit
            override fun askBook(question: String) = Unit
            override fun showDanger(heard: String, ruleId: String) = Unit
        }
        // Read-only commands, so nothing on the device changes.
        val sentences = listOf(
            "show today's visits", "show families with diabetes", "open the household register",
            "आज की विजिट दिखाओ", "డయాబెటిస్ ఉన్న కుటుంబాలు చూపించు", "open Lakshmi's family",
            "how many visits are pending", "she is bleeding heavily", "which antibiotic should I give",
            "बच्चा सांस नहीं ले रहा है"
        )

        suspend fun times(rounds: Int, work: suspend (String) -> Unit): String {
            val taken = mutableListOf<Double>()
            repeat(rounds) {
                for (sentence in sentences) {
                    val start = System.nanoTime()
                    work(sentence)
                    taken += (System.nanoTime() - start) / 1_000_000.0
                }
            }
            taken.sort()
            fun at(share: Double) = "%.1f".format(taken[((taken.size - 1) * share).toInt()])
            return "median ${at(0.5)} ms, 95th ${at(0.95)} ms, worst ${at(1.0)} ms (n=${taken.size})"
        }

        // One unmeasured round first: the first call also loads code.
        times(1) { VaaniEngine(AppVaaniHost(container, navigator), container.safetyEngine).handle(it, null) }
        app.report("safety check: " + times(10) { container.safetyEngine.evaluatePreInference(AssistantQuery(it, "en")) })
        app.report("whole command (safety, intent, data, reply): " + times(10) {
            VaaniEngine(AppVaaniHost(container, navigator), container.safetyEngine).handle(it, null)
        })
        app.report("read all visits from the database: " + times(5) { container.repository.observeVisits().first() })
        app.report("read all households from the database: " + times(2) { container.repository.observeHouseholds().first() })
    }
}
