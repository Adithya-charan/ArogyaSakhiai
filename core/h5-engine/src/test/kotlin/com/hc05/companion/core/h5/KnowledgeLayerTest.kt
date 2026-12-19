package com.hc05.companion.core.h5

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class KnowledgeLayerTest {
    private val engine = H5Engine()
    private val graph = KnowledgeGraph.build(engine.data)
    private val leaves = engine.data.sections.map { it.id }.toSet()
    private val text = engine.data.sections.associate { it.id to it.clean }

    @Test fun graphRelationsAlwaysCiteARealSection() {
        assertTrue(graph.relations.isNotEmpty())
        assertTrue(graph.relations.all { it.supportingSection in leaves && it.provenance.isNotBlank() && it.version.isNotBlank() })
        assertEquals(leaves.size.toLong(), graph.entities.count { it.type == EntityType.PROTOCOL_SECTION }.toLong())
    }

    @Test fun relatedSectionsAreExplainable() {
        val withRelated = leaves.firstOrNull { graph.related(it).isNotEmpty() } ?: error("no related sections found")
        val other = graph.related(withRelated).first()
        assertTrue(graph.explain(withRelated, other)!!.contains("both mention"))
    }

    @Test fun verifierAcceptsEngineAnswersAndRejectsInventedFacts() {
        val r = engine.answer("How to make ORS?")
        val ev = r.citedSectionIds.associateWith { text.getValue(it) }
        assertTrue(EvidenceVerifier.verify(r.answerText, r.citedSectionIds, ev, leaves).verified)
        val bad = EvidenceVerifier.verify(r.answerText + " Give 7 tablets of paracetamol every hour.", r.citedSectionIds, ev, leaves)
        assertFalse(bad.verified)
        assertFalse(EvidenceVerifier.verify(r.answerText, listOf("CHD-9.9"), ev, leaves).verified)
        assertFalse(EvidenceVerifier.verify(r.answerText, r.citedSectionIds + listOf("A-1", "B-2"), ev, leaves).verified)
        val fb = EvidenceVerifier.safeFallback(ev, r.citedSectionIds)
        assertTrue(fb.first.contains("confirm with your ANM"))
    }
}
