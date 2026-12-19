package com.hc05.companion

import android.os.Debug
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.hc05.companion.core.h5.H5Engine
import com.hc05.companion.core.h5.VisitPlanner
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * Runs the real engine on the device/emulator: decisions must equal the Python reference outputs, and the
 * timing and memory numbers are written to files/h5_device_results.json (pulled by the test report).
 */
class H5EngineOnDeviceTest {
    @Test fun engineMatchesPythonOnDeviceAndIsMeasured() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val golden = JSONArray(InstrumentationRegistry.getInstrumentation().context.assets.open("h5_golden_subset.json")
            .use { String(it.readBytes(), Charsets.UTF_8) })

        val heapBefore = Debug.getNativeHeapAllocatedSize() + Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }
        val t0 = System.nanoTime()
        val engine = H5Engine()
        val loadMs = (System.nanoTime() - t0) / 1e6
        engine.answer("warm up question about ORS")

        val lat = ArrayList<Double>()
        var diff = 0; var textDiff = 0
        for (i in 0 until golden.length()) {
            val g = golden.getJSONObject(i)
            val r = engine.answer(g.getString("q"))
            lat.add(r.latencyMs)
            if (r.escalate != g.getBoolean("escalate") || r.refused != g.getBoolean("refused")) diff++
            else if (r.answerText != g.getString("answer")) textDiff++
        }
        lat.sort()
        val heapAfter = Debug.getNativeHeapAllocatedSize() + Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }

        var visitMs = -1.0; var visitItems = -1
        val reg = File("/data/local/tmp/household_register.csv")
        if (reg.exists()) {
            val rows = VisitPlanner.readCsv(reg.readText())
            val v0 = System.nanoTime()
            visitItems = VisitPlanner(LocalDate.parse("2026-10-26")).plan(rows).size
            visitMs = (System.nanoTime() - v0) / 1e6
        }
        val out = JSONObject()
            .put("device", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} sdk${android.os.Build.VERSION.SDK_INT} abi=${android.os.Build.SUPPORTED_ABIS[0]} cpus=${Runtime.getRuntime().availableProcessors()}")
            .put("questions", golden.length()).put("decision_diff", diff).put("text_diff", textDiff)
            .put("engine_load_ms", loadMs).put("median_latency_ms", lat[lat.size / 2]).put("p95_latency_ms", lat[(lat.size * 0.95).toInt()])
            .put("max_latency_ms", lat.last()).put("heap_growth_mb", (heapAfter - heapBefore) / 1e6)
            .put("pss_mb", Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss / 1024.0)
            .put("visit_plan_ms", visitMs).put("visit_items", visitItems)
        File(ctx.filesDir, "h5_device_results.json").writeText(out.toString(2))
        Log.i("H5Device", out.toString())
        assertEquals("decisions differ from the Python reference", 0, diff)
        assertEquals("answer text differs from the Python reference", 0, textDiff)
    }
}
