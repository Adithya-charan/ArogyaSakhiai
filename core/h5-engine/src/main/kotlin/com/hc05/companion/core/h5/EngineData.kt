package com.hc05.companion.core.h5

class Rule(val id: String, val section: String, val pop: Set<Char>, val all: List<String>, val any: List<String>,
           val none: List<String>, val num: String?)

class SectionData(val id: String, val title: String, val groupTitle: String, val clean: String,
                  val bm25: List<String>, val char: String, val units: List<String>)

/** The bundled rule table and protocol text (exported from the Python reference engine; see h5/export_engine_data.py). */
class EngineData internal constructor(root: Map<String, Any?>) {
    val concepts: Map<String, String> = root["concepts"].asMap().mapValues { it.value as String }
    val population: Map<String, String> = root["population"].asMap().mapValues { it.value as String }
    val negOk: Set<String> = root["neg_ok"].asStrings().toSet()
    val rules: List<Rule> = root["rules"].asList().map {
        val m = it.asMap()
        Rule(m["id"] as String, m["section"] as String, m["pop"].asStrings().map { p -> p[0] }.toSet(), m["all"].asStrings(), m["any"].asStrings(),
            m["none"].asStrings(), (m["num"] as String?)?.takeIf { s -> s.isNotEmpty() })
    }
    val scopeCategories: Map<String, String> = root["scope"].asMap()["categories"].asMap().mapValues { it.value as String }
    val scopeCovered: String = root["scope"].asMap()["covered"] as String
    val stopMedicine: String = root["scope"].asMap()["stop_medicine"] as String
    val doseChange: String = root["scope"].asMap()["dose_change"] as String
    val highRisk: String = root["scope"].asMap()["high_risk"] as String
    val hinglish: Map<String, List<String>> = root["hinglish"].asMap().mapValues { it.value.asStrings() }
    val stop: Set<String> = root["stop"].asStrings().toSet()
    val conceptWords: Map<String, String> = root["concept_words"].asMap().mapValues { it.value as String }
    val refer: String = root["refer"] as String
    val refusalText: String = root["refusal_text"] as String
    val nothingText: String = root["nothing_text"] as String
    val sections: List<SectionData> = root["sections"].asList().map {
        val m = it.asMap()
        SectionData(m["id"] as String, m["title"] as String, m["group_title"] as String, m["clean"] as String,
            m["bm25"].asStrings(), m["char"] as String, m["units"].asStrings())
    }

    companion object {
        fun parse(json: String): EngineData = EngineData(MiniJson(json).parse().asMap())

        /** Loads `h5/engine_data.json` from the classpath (a Java resource packaged inside this module). */
        fun loadBundled(): EngineData {
            val stream = EngineData::class.java.getResourceAsStream("/h5/engine_data.json")
                ?: error("h5/engine_data.json is missing from the h5-engine module")
            return parse(stream.use { String(it.readBytes(), Charsets.UTF_8) })
        }
    }
}
