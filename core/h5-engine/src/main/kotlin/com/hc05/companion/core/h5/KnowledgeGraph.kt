package com.hc05.companion.core.h5

enum class EntityType { PROTOCOL_SECTION, TOPIC, CONCEPT }
enum class RelationType { SECTION_IN_TOPIC, CONCEPT_MENTIONED_IN, RELATED_SECTION }

data class Entity(val id: String, val type: EntityType, val label: String)

/** Every relation names the protocol section that supports it; none exists without source text. */
data class Relation(val source: String, val type: RelationType, val target: String, val supportingSection: String,
                    val provenance: String, val version: String)

/**
 * Relational graph derived only from the approved protocol text (no clinical rule is added by the graph).
 * It supports retrieval: concept expansion, related-section discovery and "why" explanations.
 * The same rows map one-to-one onto the Room tables knowledge_entities / knowledge_relations.
 */
class KnowledgeGraph private constructor(val entities: List<Entity>, val relations: List<Relation>, val version: String) {
    private val bySource = relations.groupBy { it.source }
    private val byTarget = relations.groupBy { it.target }

    fun conceptsOf(sectionId: String): List<String> =
        byTarget[sectionId].orEmpty().filter { it.type == RelationType.CONCEPT_MENTIONED_IN }.map { it.source }

    fun sectionsFor(concept: String): List<String> =
        bySource[concept].orEmpty().filter { it.type == RelationType.CONCEPT_MENTIONED_IN }.map { it.target }

    fun related(sectionId: String, limit: Int = 3): List<String> =
        bySource[sectionId].orEmpty().filter { it.type == RelationType.RELATED_SECTION }.map { it.target }.take(limit)

    /** Human-readable reason a section is linked, quoting only graph facts. */
    fun explain(from: String, to: String): String? {
        val shared = conceptsOf(from).intersect(conceptsOf(to).toSet())
        return if (shared.isEmpty()) null else "$from and $to both mention: ${shared.sorted().joinToString(", ")}"
    }

    companion object {
        private val GENERIC = setOf("fever", "danger_sign", "refer", "age_words")

        fun build(data: EngineData, version: String = "h5-1"): KnowledgeGraph {
            val ents = LinkedHashMap<String, Entity>()
            val rels = ArrayList<Relation>()
            val conceptRegex = data.concepts.mapValues { pyRegex(it.value) }
            val perSection = HashMap<String, Set<String>>()
            for (s in data.sections) {
                ents[s.id] = Entity(s.id, EntityType.PROTOCOL_SECTION, s.title)
                val topic = s.id.substringBefore('.')
                ents.getOrPut(topic) { Entity(topic, EntityType.TOPIC, s.groupTitle) }
                rels += Relation(s.id, RelationType.SECTION_IN_TOPIC, topic, s.id, "structure:section-id", version)
                // concept patterns were written for short questions; match them per short unit, not on whole sections
                val pieces = (listOf(s.title) + s.units).map { it.lowercase().take(300) }
                val found = conceptRegex.filter { (name, re) -> name !in GENERIC && pieces.any { p -> re.containsMatchIn(p) } }.keys
                perSection[s.id] = found
                for (c in found) {
                    ents.getOrPut("c:$c") { Entity("c:$c", EntityType.CONCEPT, c) }
                    rels += Relation("c:$c", RelationType.CONCEPT_MENTIONED_IN, s.id, s.id, "derived:text-match", version)
                }
            }
            val ids = data.sections.map { it.id }
            for (a in ids) for (b in ids) {
                if (a >= b) continue
                val shared = perSection[a].orEmpty().intersect(perSection[b].orEmpty())
                if (shared.size >= 2) {
                    rels += Relation(a, RelationType.RELATED_SECTION, b, a, "derived:shared-concepts(${shared.size})", version)
                    rels += Relation(b, RelationType.RELATED_SECTION, a, b, "derived:shared-concepts(${shared.size})", version)
                }
            }
            return KnowledgeGraph(ents.values.toList(), rels, version)
        }
    }
}
