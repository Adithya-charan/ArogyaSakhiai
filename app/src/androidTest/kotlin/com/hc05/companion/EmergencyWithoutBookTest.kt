package com.hc05.companion

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.hc05.companion.core.h5.H5Engine
import com.hc05.companion.core.model.AppLanguage
import com.hc05.companion.ui.sakhi.DangerTile
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.Closeable
import java.io.IOException
import com.hc05.companion.core.localization.R as LocR

/**
 * Checklist item E14, on a physical phone: the protocol book is made to fail before the app's first screen opens, and
 * the emergency workflow has to work anyway. Run each method in its own process, so nothing has loaded the book yet.
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 26)
class EmergencyWithoutBookTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = AppDriver()
    private var window: Closeable? = null
    private var languageBefore = AppLanguage.ENGLISH
    private val events get() = app.container.emergencyEvents

    private fun word(id: Int) = app.word(id)

    private fun loaded(owner: Any, property: String): Boolean {
        val field = owner.javaClass.getDeclaredField("$property\$delegate").apply { isAccessible = true }
        return (field.get(owner) as Lazy<*>).isInitialized()
    }

    @Before
    fun breakTheBookThenOpenTheApp() {
        val container = app.container
        AppContainer::class.java.getDeclaredField("h5Engine\$delegate").apply { isAccessible = true }
            .set(container, lazy<H5Engine> { throw IOException("test: the protocol book cannot be opened") })
        assertTrue("the book must really fail to open", runCatching { container.h5Engine }.exceptionOrNull() != null)
        assertTrue("the danger check must not already hold a loaded book", !loaded(container.unifiedSafetyEngine, "h5"))
        assertTrue("the assistant must not already hold a loaded book", !loaded(container.assistantGateway, "engine"))

        languageBefore = container.languageManager.currentLanguage.value
        runBlocking { container.onboardingPreferences.setOnboardingCompleted(true) }
        instrumentation.runOnMainSync { container.languageManager.setLanguage(AppLanguage.ENGLISH) }
        window = app.open()
    }

    @After
    fun close() {
        try {
            window?.close()
        } finally {
            instrumentation.runOnMainSync { app.container.languageManager.setLanguage(languageBefore) }
        }
    }

    private fun waitForRedScreen(after: Set<String>) {
        app.waitFor("the emergency to be saved") { events.events.value.any { it.id !in after } }
        app.waitFor("the red screen") { app.shows(word(LocR.string.sk_refer_title)) }
    }

    private fun type(sentence: String) {
        val before = events.events.value.map { it.id }.toSet()
        app.say(sentence)
        waitForRedScreen(before)
    }

    @Test
    fun aDangerButtonStillOpensTheRedScreenAndSaysTheProtocolTextIsUnavailable() {
        val before = events.events.value.map { it.id }.toSet()
        app.click(word(LocR.string.sk_emergency))
        app.clickExact(word(DangerTile.BLEEDING.labelRes))
        waitForRedScreen(before)
        app.find(word(LocR.string.sk_em_step_go))
        app.scrollToTop()
        app.click(word(LocR.string.sk_em_read_protocol))
        app.find(word(LocR.string.sk_em_protocol_unavailable))
    }

    @Test
    fun anEnglishDangerSentenceIsStillCaughtWithItsSection() {
        type("she is 8 months pregnant and bleeding heavily")
        assertTrue(events.events.value.first().sections.toString(), "ESC-2.1" in events.events.value.first().sections)
    }

    @Test
    fun aHindiDangerSentenceIsStillCaughtWithItsSection() {
        type("बच्चा दूध नहीं पी रहा है")
        assertTrue(events.events.value.first().sections.toString(), "ESC-4.1" in events.events.value.first().sections)
    }

    @Test
    fun aTeluguDangerSentenceIsStillCaught() {
        type("బిడ్డ ఊపిరి తీసుకోవడం లేదు")
    }
}
