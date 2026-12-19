package com.hc05.companion.core.h5

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CareGraphTest {
    private val graph = CareGraph.bundled
    private val sections = H5Engine().data.sections.associateBy { it.id }
    private fun norm(s: String) = s.replace("*", "").replace(Regex("\\s+"), " ").lowercase()

    @Test fun everyRelationQuotesItsSectionWordForWord() {
        val wrong = graph.edges.filter { e -> sections[e.section]?.let { norm(it.clean).contains(norm(e.quote)) } != true }
        assertEquals("relations not supported by their section", emptyList<String>(), wrong.map { "${it.section}: ${it.quote}" })
    }

    @Test fun everyDangerSignSectionIsInTheGraphAsAReferral() {
        val referred = graph.edges.filter { it.relation == CareRelation.REFER_NOW || it.relation == CareRelation.REFER_SAME_DAY }.map { it.section }.toSet()
        val dangerSections = sections.keys.filter { it.matches(Regex("ESC-[2-6]\\.\\d+")) }.toSet()
        assertTrue(dangerSections.isNotEmpty())
        assertEquals("danger-sign sections with no referral relation", emptySet<String>(), dangerSections - referred)
    }

    @Test fun allCareAreasArePresent() {
        assertEquals(setOf("any", "pregnancy", "postnatal", "newborn", "child_illness", "immunisation", "nutrition", "chronic"), graph.areas.toSet())
    }

    @Test fun symptomsLinkToConditions() {
        val preEclampsia = graph.edges.filter { it.relation == CareRelation.SIGN_OF && it.target == "pre-eclampsia" }.map { it.subject }
        assertTrue(preEclampsia.containsAll(listOf("severe headache", "reduced urine")))
        assertTrue(graph.edges.any { it.relation == CareRelation.SIGN_OF && it.target == "stroke" })
    }

    @Test fun followUpActionsExistForEachProgramme() {
        for (area in listOf("pregnancy", "postnatal", "newborn", "child_illness", "immunisation", "nutrition", "chronic"))
            assertTrue(area, graph.inArea(area).any { it.relation == CareRelation.FOLLOW_UP })
    }

    @Test fun aRoutineAnswerAboutANewbornShowsTheNewbornDangerSigns() {
        val watch = graph.watchFor(listOf("HBNC-2.1"))
        assertTrue(watch.all { it.relation == CareRelation.REFER_NOW && it.area == "newborn" })
        assertTrue(watch.map { it.section }.containsAll(listOf("ESC-4.1", "ESC-4.2", "ESC-4.3", "ESC-4.4")))
    }

    @Test fun noDangerSignIsLeftOutOfItsAreasList() {
        for (area in graph.areas) {
            val inGraph = graph.inArea(area).filter { it.relation == CareRelation.REFER_NOW }.map { it.subject }.toSet()
            val sample = graph.inArea(area).first().section
            if (graph.areaOf(sample) != area) continue
            assertEquals(area, inGraph, graph.watchFor(listOf(sample)).map { it.subject }.toSet())
        }
    }

    @Test fun theGraphNeverReassures() {
        for (e in graph.edges) {
            val t = norm(e.quote)
            assertTrue(e.quote, "not by itself a danger sign" !in t && "not an emergency" !in t && "no need to refer" !in t)
        }
    }

    @Test fun visitAndScopeSectionsGetNoList() {
        assertTrue(graph.watchFor(listOf("SCP-1.1", "VIS-2.1")).isEmpty())
    }

    @Test fun loadsQuickly() {
        val tsv = javaClass.getResourceAsStream("/h5/care_graph.tsv")!!.bufferedReader(Charsets.UTF_8).readText()
        assertTrue("graph file should stay small", tsv.length < 100_000)
        val t0 = System.nanoTime()
        CareGraph.parse(tsv)
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 500)
    }
}
