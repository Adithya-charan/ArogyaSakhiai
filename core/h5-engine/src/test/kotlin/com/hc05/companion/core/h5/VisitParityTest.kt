package com.hc05.companion.core.h5

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

class VisitParityTest {
    private fun register(): File? {
        val roots = listOfNotNull(System.getenv("H5_DATA"), "../../h5_data/H5_Frontline_Health_Worker_Companion")
        return roots.map { File(it, "data/household_register.csv") }.firstOrNull { it.exists() }
    }

    @Test fun visitListMatchesPythonForTheWholeRegister() {
        val f = register(); assumeTrue("hackathon register not available (set H5_DATA)", f != null)
        val rows = VisitPlanner.readCsv(f!!.readText())
        assertEquals(2234, rows.size)
        val mine = VisitPlanner(LocalDate.parse("2026-10-26")).plan(rows).map { Triple(it.memberId, it.dueItem, it.priority) }.toSet()
        val gold = VisitPlanner.readCsv(javaClass.getResourceAsStream("/h5/golden_visit_list.csv")!!.use { String(it.readBytes()) })
            .map { Triple(it["member_id"]!!, it["due_item"]!!, it["priority"]!!.toInt()) }.toSet()
        println("kotlin=${mine.size} python=${gold.size}")
        assertEquals(gold, mine)
    }

    @Test fun vaccineCodesAreNormalisedAndDuplicatesCountOnce() {
        val v = VisitPlanner.parseVaccines("penta1:2025-01-01;PENTA 1:2025-02-01;RVV3:2025-03-01;OPVB:2025-04-01;PCV 1:2025-01-05;MR 2:2025-06-01;HepB0:2025-01-01")
        assertEquals(setOf("Penta-1", "RVV-3", "OPV-B", "PCV-1", "MR-2", "HepB-0"), v.keys)
        assertEquals(LocalDate.parse("2025-01-01"), v["Penta-1"])
    }

    @Test fun listDependsOnReferenceDateNotTheClock() {
        val f = register(); assumeTrue(f != null)
        val rows = VisitPlanner.readCsv(f!!.readText())
        val a = VisitPlanner(LocalDate.parse("2026-10-26")).plan(rows).map { it.memberId to it.status }
        val b = VisitPlanner(LocalDate.parse("2026-12-01")).plan(rows).map { it.memberId to it.status }
        assertTrue(a != b)
    }
}
