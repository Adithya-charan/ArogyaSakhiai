package com.hc05.companion

import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.hc05.companion.core.model.AppLanguage
import com.hc05.companion.core.model.ThemePreference
import com.hc05.companion.ui.vaani.inLanguage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import java.io.Closeable
import java.io.File
import com.hc05.companion.core.localization.R as LocR

/**
 * Drives the real app the way a person would, through the accessibility tree, and reads the real
 * database. Sentences are typed into Sakhi's box: speech recognition is tested separately.
 */
internal class AppDriver {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    val target = instrumentation.targetContext
    private val ui = instrumentation.uiAutomation
    val container = (target.applicationContext as Hc05Application).container

    /** Puts the app in a known state. It wipes the app's data, so it only runs on an emulator. */
    fun freshApp(): Closeable {
        assumeTrue("resets app data: emulator only", Build.FINGERPRINT.contains("generic") || Build.HARDWARE == "ranchu")
        runBlocking {
            container.repository.resetSyntheticData()
            container.onboardingPreferences.setOnboardingCompleted(true)
        }
        instrumentation.runOnMainSync {
            container.languageManager.setLanguage(AppLanguage.ENGLISH)
            container.themePreferences.setThemePreference(ThemePreference.LIGHT)
            container.fieldPreferences.setWakeWord(false)
        }
        return open()
    }

    /**
     * A plain launch that does not wait for the main thread to go idle: on a slow emulator the
     * animations never let it. Not ActivityScenario either: it hops through an activity in the test
     * package, which Android 14 may freeze between tests and so stall the next launch for minutes.
     */
    fun open(): Closeable {
        val intent = Intent(target, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        target.startActivity(intent)
        waitFor("Sakhi's button", millis = 60_000) { shows(word(LocR.string.vn_open_mic)) }
        return Closeable {
            instrumentation.runOnMainSync {
                ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .forEach { it.finish() }
            }
            // So the next test cannot mistake this window for its own.
            waitFor("the app to close") { !shows(word(LocR.string.vn_open_mic)) && !shows(word(LocR.string.vn_close)) }
        }
    }

    fun word(id: Int): String =
        target.inLanguage(container.languageManager.currentLanguage.value.code).getString(id)

    private fun nodes(): List<AccessibilityNodeInfo> {
        val root = ui.rootInActiveWindow ?: return emptyList()
        val found = mutableListOf<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            // Ask the app again: the cached tree can lag behind a screen that keeps updating.
            node.refresh()
            found += node
            for (index in 0 until node.childCount) node.getChild(index)?.let(queue::add)
        }
        return found.filter { it.isVisibleToUser }
    }

    private fun AccessibilityNodeInfo.says(words: String) =
        text?.contains(words) == true || contentDescription?.contains(words) == true

    fun screenText(): String = nodes().joinToString("\n") { listOfNotNull(it.text, it.contentDescription).joinToString(" ") }

    fun shows(words: String) = nodes().any { it.says(words) }

    /** Steps are logged so a stuck run shows where it stopped: adb logcat -s AppDriver */
    private fun step(text: String) {
        android.util.Log.i("AppDriver", text)
    }

    fun waitFor(what: String, millis: Long = 20_000, condition: () -> Boolean) {
        step("wait: $what")
        val deadline = SystemClock.uptimeMillis() + millis
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            SystemClock.sleep(200)
        }
        throw AssertionError("Timed out waiting for $what. On screen:\n${screenText()}")
    }

    private fun tap(words: String): Boolean {
        var node = nodes().firstOrNull { it.says(words) } ?: return false
        while (!node.isClickable) node = node.parent ?: return false
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    /** Taps the button saying [words], scrolling down to it if it is below the fold. */
    fun click(words: String) {
        var looks = 0
        // Only after two seconds: a screen still sliding in must not be scrolled past what it holds.
        waitFor("a button saying \"$words\"") { tap(words) || (++looks > 8 && scrollDown().let { false }) }
    }

    /** Waits until [words] are on screen, scrolling down to them if they are below the fold. */
    fun find(words: String) {
        var looks = 0
        waitFor("\"$words\"") { shows(words) || (++looks > 8 && scrollDown().let { false }) }
    }

    /** Taps the button whose label is exactly [words]. "Call 108" also appears inside longer sentences. */
    fun clickExact(words: String) {
        var looks = 0
        waitFor("a button labelled \"$words\"") {
            var node = nodes().firstOrNull { it.text?.toString() == words || it.contentDescription?.toString() == words }
            while (node != null && !node.isClickable) node = node.parent
            node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true || (++looks > 8 && scrollDown().let { false })
        }
    }

    /** Everything a scrolling screen says, read from the top to the bottom. For checking that something is absent. */
    fun allText(): String {
        scrollToTop()
        val seen = StringBuilder(screenText())
        var unchanged = 0
        repeat(16) {
            val before = screenText()
            scrollDown()
            val now = screenText()
            seen.append('\n').append(now)
            unchanged = if (now == before) unchanged + 1 else 0
            if (unchanged == 2) return seen.toString()
        }
        return seen.toString()
    }

    /** Saves what is on the display to the app's external files, where adb can pull it. */
    fun screenshot(name: String) {
        SystemClock.sleep(1_200)
        val bitmap = ui.takeScreenshot() ?: throw AssertionError("Android returned no screenshot")
        val folder = File(target.getExternalFilesDir(null), "shots").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun scrollDown() {
        nodes().lastOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        SystemClock.sleep(400)
    }

    fun scrollToTop() {
        repeat(4) {
            nodes().lastOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
            SystemClock.sleep(300)
        }
    }

    /** Types [text] into the field labelled [label]. */
    fun enter(label: String, text: String) = waitFor("the \"$label\" field") {
        val arguments = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val field = nodes().firstOrNull { it.isEditable && it.holds(label) }
        (field?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments) == true) ||
            scrollDown().let { false }
    }

    /** Sakhi's own box, found by its hint: some screens have a text box of their own behind her. */
    private fun inputBox() = nodes().firstOrNull { it.isEditable && it.holds(word(LocR.string.vn_type_hint)) }

    private fun AccessibilityNodeInfo.holds(words: String): Boolean =
        says(words) || hintText?.contains(words) == true ||
            (0 until childCount).any { getChild(it)?.holds(words) == true }

    fun openSakhi() {
        if (inputBox() == null || !shows(word(LocR.string.vn_close))) click(word(LocR.string.vn_open_mic))
        waitFor("Sakhi's text box") { shows(word(LocR.string.vn_close)) && inputBox() != null }
    }

    /** Waits until the screen stops changing (a slow first command can still be navigating after Sakhi closes). */
    fun settle(maxMillis: Long = 10_000) {
        val deadline = SystemClock.uptimeMillis() + maxMillis
        var last = screenText()
        while (SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(1_000)
            val now = screenText()
            if (now == last) return
            last = now
        }
    }

    fun closeSakhi() {
        if (shows(word(LocR.string.vn_close))) click(word(LocR.string.vn_close))
        waitFor("Sakhi to close") { !shows(word(LocR.string.vn_close)) }
        SystemClock.sleep(500)
    }

    /** Types [sentence] into Sakhi's box and sends it. */
    fun say(sentence: String) {
        step("say: $sentence")
        openSakhi()
        val arguments = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, sentence)
        }
        waitFor("typing") { inputBox()?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments) == true }
        click(word(LocR.string.vn_send))
        SystemClock.sleep(700)
    }

    /** Answers a "yes or no?" question, once its buttons (in the app's language) are on screen. */
    fun confirm(answer: String) {
        waitFor("a yes or no question") { nodes().any { it.text?.toString() == word(LocR.string.vn_no) } }
        say(answer)
    }

    fun back() {
        instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        SystemClock.sleep(700)
    }

    fun visits() = runBlocking { container.repository.observeVisits().first() }
    fun households() = runBlocking { container.repository.observeHouseholds().first() }
    fun report(line: String) = instrumentation.sendStatus(0, Bundle().apply { putString("stream", "$line\n") })
}
