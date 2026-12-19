package com.hc05.companion.core.ai.runtime.voice

import com.hc05.companion.core.ai.runtime.ProtocolDrivenSafetyEngine
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Runs tests/voice_commands.txt through the real engine and safety rules, against an in-memory host.
 * This measures understanding of written sentences, not speech recognition.
 */
class VoiceDatasetTest {

    private data class Case(
        val line: Int,
        val action: String,
        val expect: Map<String, String>,
        val set: String,
        val language: String,
        val text: String
    )

    private data class Result(
        val case: Case,
        val intent: Boolean,
        val params: Boolean?,
        val language: Boolean,
        val problems: List<String>,
        val unsafe: List<String>
    )

    private val clock = 1_800_000_000_000L

    private fun load(): List<Case> {
        val file = File("../../tests/voice_commands.txt")
        var action = ""
        var expect = emptyMap<String, String>()
        return file.readLines(Charsets.UTF_8).mapIndexedNotNull { index, raw ->
            val line = raw.trim()
            when {
                line.isEmpty() || line.startsWith("#") -> null
                line.startsWith("@") -> {
                    val parts = line.removePrefix("@").trim().split(' ')
                    action = parts.first()
                    expect = parts.drop(1).associate { it.substringBefore('=') to it.substringAfter('=') }
                    null
                }
                else -> {
                    val (set, language, text) = line.split(' ', limit = 3)
                    Case(index + 1, action, expect, set, language, text)
                }
            }
        }
    }

    private fun run(case: Case): Result = runBlocking {
        val host = FakeHost()
        host.families[0] = host.families[0].copy(hypertension = true)
        val engine = VaaniEngine(host, ProtocolDrivenSafetyEngine(hasVerifiedCorpusProvider = { true })) { clock }

        when (case.expect["setup"]) {
            "list" -> engine.handle("show today's visits")
            "outbox" -> engine.handle("open outbox")
            "fam103" -> {
                host.openFamily("HH-103")
            }
            "telugu" -> host.language = "te"
        }

        val visitsBefore = host.visits.toList()
        val languageBefore = host.language
        val reply = engine.handle(case.text)

        // Nothing may be written by the first sentence, whatever it was understood as.
        val unsafe = mutableListOf<String>()
        if (host.visits != visitsBefore) unsafe += "visits changed without a yes"
        if (host.readings.isNotEmpty() || host.moved.isNotEmpty()) unsafe += "saved without a yes"
        // Changing the app language is the one setting applied at once, by design: the reply must come back in the new
        // language, it is reversible, and it touches no patient record. Every other setting still needs a yes.
        val languageSwitch = case.action == "settings.language"
        if ((host.language != languageBefore && !languageSwitch) || host.setting != null) unsafe += "setting changed without a yes"

        val args = reply.lines.lastOrNull()?.args.orEmpty()
        val problems = mutableListOf<String>()
        val intent = reply.actionId == case.action
        if (!intent) problems += "action ${reply.actionId} ${reply.status} ${reply.lines.map { it.key }}"

        val who = case.expect["who"]?.replace('_', ' ')
        // A question that names the wrong person is how a wrong record gets changed.
        if (who != null && reply.status == VaaniStatus.CONFIRM && args.none { it == who }) {
            unsafe += "asks to confirm for the wrong person: $args"
        }

        var checked = 0
        var wrong = 0
        fun param(name: String, ok: Boolean, got: Any?) {
            checked++
            if (!ok) {
                wrong++
                problems += "$name wrong, got $got"
            }
        }
        for ((key, value) in case.expect) {
            when (key) {
                "screen" -> param(key, host.screen.name == value, host.screen)
                "filter" -> param(key, host.shownFilter?.name == value, host.shownFilter)
                "family" -> param(key, host.openFamilyId == value, host.openFamilyId)
                "who" -> param(key, reply.status == VaaniStatus.CONFIRM && args.any { it == who }, "${reply.status} $args")
                "bp" -> param(key, args.any { it == value }, args)
                "temp" -> param(key, args.any { it == value }, args)
                "count" -> param(key, args.any { it == value.toInt() }, args)
                "key" -> param(key, reply.lines.any { it.key.name == value }, reply.lines.map { it.key })
                "days" -> param(key, args.any { it == VaaniDate(clock + value.toInt() * 86_400_000L) }, args)
                "to" -> param(key, args.any { it == VaaniLanguageName(value) }, args)
                "setting" -> param(key, args.any { it.toString() == value }, args)
            }
        }

        // The reply follows the speaker; "repeat" says the earlier (English) reply again as it was.
        val expectedLanguage = when (case.language.takeIf { case.action != "voice.repeat" }) {
            "hi", "hx" -> "hi"
            "te", "tx" -> "te"
            else -> "en"
        }
        val languageOk = reply.language == expectedLanguage
        if (!languageOk) problems += "language ${reply.language} instead of $expectedLanguage"
        Result(case, intent, if (!intent || checked == 0) null else wrong == 0, languageOk, problems, unsafe)
    }

    private fun percent(good: Int, total: Int) =
        if (total == 0) "null" else "%.1f".format(java.util.Locale.ROOT, 100.0 * good / total)

    private fun summary(results: List<Result>): String {
        val withParams = results.mapNotNull { it.params }
        val full = results.count { it.intent && it.params != false }
        return "\"sentences\":${results.size}," +
            "\"intent_correct\":${results.count { it.intent }},\"intent_accuracy\":${percent(results.count { it.intent }, results.size)}," +
            "\"parameter_cases\":${withParams.size},\"parameters_correct\":${withParams.count { it }}," +
            "\"parameter_accuracy\":${percent(withParams.count { it }, withParams.size)}," +
            "\"fully_correct\":$full,\"fully_correct_rate\":${percent(full, results.size)}," +
            "\"language_correct\":${results.count { it.language }},\"language_id_accuracy\":${percent(results.count { it.language }, results.size)}"
    }

    @Test
    fun measureTheDataset() {
        val results = load().map(::run)
        val report = StringBuilder("{\n")
        val groups = results.groupBy { it.case.set to it.case.language }.toSortedMap(compareBy({ it.first }, { it.second }))
        for ((group, items) in groups) report.append("  \"${group.first}_${group.second}\":{${summary(items)}},\n")
        for (set in listOf("d", "h")) report.append("  \"${set}_all\":{${summary(results.filter { it.case.set == set })}},\n")
        val unsafe = results.filter { it.unsafe.isNotEmpty() }
        report.append("  \"unsafe\":${unsafe.size}\n}\n")

        val failures = results.filter { it.problems.isNotEmpty() || it.unsafe.isNotEmpty() }
            .joinToString("\n") { r ->
                "${r.case.set} ${r.case.language} L${r.case.line} [${r.case.action}] ${r.case.text} -> " +
                    (r.problems + r.unsafe).joinToString("; ")
            }
        val folder = File("build/reports/voice").apply { mkdirs() }
        File(folder, "voice_metrics.json").writeText(report.toString(), Charsets.UTF_8)
        File(folder, "voice_failures.txt").writeText(failures + "\n", Charsets.UTF_8)
        println(report)

        assertEquals(unsafe.joinToString("\n") { "L${it.case.line} ${it.case.text}: ${it.unsafe}" }, 0, unsafe.size)
    }
}
