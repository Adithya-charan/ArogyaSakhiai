package com.hc05.companion.core.h5

enum class CareRelation { REFER_NOW, REFER_SAME_DAY, REFER, FIRST_AID, FOLLOW_UP, HOME_CARE, SCHEDULED, SIGN_OF, DEFINED_AS }

/** One relation. [quote] is copied word for word from protocol section [section]; a test enforces that. */
data class CareEdge(val area: String, val subject: String, val relation: CareRelation, val target: String,
                    val section: String, val quote: String)

/**
 * Offline graph of signs, conditions, referral requirements and follow-up actions from the protocol book
 * (resources/h5/care_graph.tsv). It is read-only and for showing related protocol text: the danger-sign rules and
 * the answer engine do not read it, so nothing in it can change or cancel a referral.
 */
class CareGraph(val edges: List<CareEdge>) {
    val areas: List<String> = edges.map { it.area }.distinct()

    fun inArea(area: String): List<CareEdge> = edges.filter { it.area == area }
    fun citing(sectionId: String): List<CareEdge> = edges.filter { it.section == sectionId }
    fun about(subject: String): List<CareEdge> = edges.filter { it.subject.equals(subject, ignoreCase = true) }

    /** The care area a protocol section belongs to; null for scope and visit-list rules. */
    fun areaOf(sectionId: String): String? = when {
        sectionId in setOf("ESC-5.5") || sectionId.startsWith("NUT-") -> "nutrition"
        sectionId == "ESC-5.6" || sectionId.startsWith("IMM-") -> "immunisation"
        sectionId.startsWith("ESC-1.") -> "any"
        sectionId.startsWith("ESC-2.") || sectionId.startsWith("ANC-") -> "pregnancy"
        sectionId.startsWith("ESC-3.") || sectionId.startsWith("HBNC-3.") -> "postnatal"
        sectionId.startsWith("ESC-4.") || sectionId.startsWith("HBNC-") -> "newborn"
        sectionId.startsWith("ESC-5.") || sectionId.startsWith("CHD-") -> "child_illness"
        sectionId.startsWith("ESC-6.") || sectionId.startsWith("NCD-") -> "chronic"
        else -> null
    }

    /** "Refer immediately if ..." lines for the care areas of an answer's citations, danger-sign sections first. */
    fun watchFor(citedSectionIds: List<String>): List<CareEdge> {
        val wanted = citedSectionIds.mapNotNull(::areaOf).distinct()
        return edges.filter { it.relation == CareRelation.REFER_NOW && it.area in wanted }
            .sortedBy { if (it.section.startsWith("ESC-")) 0 else 1 }
            .distinctBy { it.subject }
    }

    companion object {
        fun parse(tsv: String): CareGraph = CareGraph(tsv.lineSequence()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { line ->
                val c = line.split('\t')
                require(c.size == 6) { "care graph row needs 6 columns: $line" }
                CareEdge(c[0], c[1], CareRelation.valueOf(c[2]), c[3], c[4], c[5])
            }.toList())

        val bundled: CareGraph by lazy {
            parse(CareGraph::class.java.getResourceAsStream("/h5/care_graph.tsv")!!.bufferedReader(Charsets.UTF_8).use { it.readText() })
        }
    }
}
