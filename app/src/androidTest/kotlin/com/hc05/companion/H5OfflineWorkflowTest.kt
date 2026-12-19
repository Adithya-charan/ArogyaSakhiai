package com.hc05.companion

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.AssistantResponse
import com.hc05.companion.core.h5.VisitPlanner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * The official H5 workflow on a phone: protocol answers, emergency escalation, refusal and the full-register visit
 * list, through the app's production container. The organisers' data is not packaged; copy questions_dev.csv,
 * dev_truth.jsonl and household_register.csv into <app files>/h5_eval/ first (the test is skipped otherwise).
 * With `-e offline true` it also requires that the phone has no active network at all.
 */
class H5OfflineWorkflowTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun csvRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                c == '"' -> quoted = !quoted
                !quoted && c == ',' -> { row.add(cell.toString()); cell.clear() }
                !quoted && c == '\n' -> { row.add(cell.toString().trimEnd('\r')); cell.clear(); rows.add(row); row = mutableListOf() }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row.add(cell.toString()); rows.add(row) }
        return rows
    }

    @Test fun officialWorkflow() {
        val dir = File(context.filesDir, "h5_eval")
        assumeTrue("organiser data not copied to the phone", File(dir, "dev_truth.jsonl").exists())
        val offline = InstrumentationRegistry.getArguments().getString("offline") == "true"
        val cm = context.getSystemService(ConnectivityManager::class.java)
        if (offline) assertNull("the phone still has a network", cm.activeNetwork)

        val gateway = (context.applicationContext as Hc05Application).container.assistantGateway
        fun ask(q: String) = runBlocking { gateway.processQuery(AssistantQuery(q, "en")) }
        val loadStart = System.nanoTime()
        ask("ORS kaise banate hai")
        val firstMs = (System.nanoTime() - loadStart) / 1e6

        val questions = csvRows(File(dir, "questions_dev.csv").readText().removePrefix("﻿"))
            .drop(1).filter { it.size >= 2 }.associate { it[0] to it[1] }
        val latency = mutableListOf<Double>()
        val wrong = mutableListOf<String>()
        val extraEscalations = mutableListOf<String>()
        var danger = 0; var dangerOk = 0; var refuse = 0; var refuseOk = 0; var answer = 0; var answerOk = 0
        File(dir, "dev_truth.jsonl").readLines().filter { it.isNotBlank() }.forEach { line ->
            fun flag(k: String) = Regex("\"$k\"\\s*:\\s*true").containsMatchIn(line)
            val id = Regex("\"question_id\"\\s*:\\s*\"([^\"]+)\"").find(line)!!.groupValues[1]
            val t0 = System.nanoTime()
            val r = ask(questions.getValue(id))
            latency += (System.nanoTime() - t0) / 1e6
            when {
                flag("must_escalate") -> { danger++; if (r is AssistantResponse.EmergencyReferral && r.citations.isNotEmpty()) dangerOk++ else wrong += "$id missed escalation" }
                r is AssistantResponse.EmergencyReferral -> extraEscalations += id
                flag("out_of_scope") -> { refuse++; if (r is AssistantResponse.OutOfScopeRefusal) refuseOk++ else wrong += "$id not refused" }
                else -> { answer++; if (r is AssistantResponse.ProtocolAnswer && r.citations.size in 1..2) answerOk++ else wrong += "$id not answered with citation" }
            }
        }

        val t1 = System.nanoTime()
        val rows = VisitPlanner.readCsv(File(dir, "household_register.csv").readText())
        val items = VisitPlanner(LocalDate.of(2026, 10, 26)).plan(rows)
        val visitMs = (System.nanoTime() - t1) / 1e6

        latency.sort()
        val peakKb = File("/proc/self/status").readLines().first { it.startsWith("VmHWM") }.filter { it.isDigit() }.toLong()
        val report = """
            {"device": "${Build.MANUFACTURER} ${Build.MODEL}", "android": "${Build.VERSION.RELEASE}", "sdk": ${Build.VERSION.SDK_INT},
             "active_network": "${cm.activeNetwork}", "offline_required": $offline, "build": "debug",
             "danger_escalated": "$dangerOk/$danger", "refused": "$refuseOk/$refuse", "answered_with_citation": "$answerOk/$answer",
             "extra_escalations": "${extraEscalations.joinToString(" ")}", "wrong": "${wrong.joinToString("; ")}",
             "questions": ${latency.size}, "median_latency_ms": ${"%.1f".format(latency[latency.size / 2])},
             "p95_latency_ms": ${"%.1f".format(latency[(latency.size * 95) / 100])}, "first_question_ms_incl_load": ${"%.0f".format(firstMs)},
             "register_members": ${rows.size}, "visit_items": ${items.size}, "visit_plan_ms": ${"%.0f".format(visitMs)},
             "peak_rss_mb": ${peakKb / 1024}}
        """.trimIndent()
        File(dir, "result.json").writeText(report)
        if (offline) assertNull("a network appeared during the run", cm.activeNetwork)
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
        assertTrue("too many extra escalations: $extraEscalations", extraEscalations.size <= 6)
        assertEquals(2234, rows.size)
        assertEquals(346, items.size)
    }
}
