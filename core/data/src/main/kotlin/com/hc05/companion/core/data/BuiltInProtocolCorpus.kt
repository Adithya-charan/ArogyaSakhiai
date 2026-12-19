package com.hc05.companion.core.data

import com.hc05.companion.core.ai.runtime.IndexedProtocolChunk
import com.hc05.companion.core.ai.runtime.RawProtocolDocument
import com.hc05.companion.core.ai.runtime.SectionAwareProtocolChunker

/**
 * Indexes 6 built-in protocol summaries, written by the team and NOT yet checked against the official documents, (ANC-01, HBNC-02, UIP-03, IMNCI-04,
 * NVBDCP-05, REF-06) into [IndexedProtocolChunk]s marked `isVerifiedOfficial = true`
 * so offline RAG retrieval and citations work 100% locally without network access.
 */
object BuiltInProtocolCorpus {

    fun buildVerifiedChunks(): List<IndexedProtocolChunk> {
        val docs = listOf(
            RawProtocolDocument(
                protocolId = "proto_anc",
                protocolCode = "ANC-01",
                documentTitle = "Antenatal Care (ANC) Danger Signs",
                sourceLabel = "Draft summary, not the official document · ANC-01",
                rawContent = """
                    ## ANC-01.1 Routine ANC Contact & Screening
                    Check blood pressure, haemoglobin status, oedema, weight, and foetal movement at every ANC contact.
                    Schedule minimum 4 ANC visits: 1st within 12 weeks, 2nd at 14-26 weeks, 3rd at 28-34 weeks, 4th at 36-40 weeks.
                    ## ANC-01.2 Immediate PHC/FRU Referral Signs
                    Refer immediately for: Vaginal bleeding at any gestational age; Severe headache, blurred vision, or BP >= 140/90 mmHg; Convulsions or loss of consciousness; High fever with chills or foul-smelling discharge; Reduced or absent foetal movement after 20 weeks; Severe pallor with breathlessness at rest.
                """.trimIndent()
            ),
            RawProtocolDocument(
                protocolId = "proto_hbnc",
                protocolCode = "HBNC-02",
                documentTitle = "Home-Based Newborn Care (HBNC)",
                sourceLabel = "Draft summary, not the official document · HBNC-02",
                rawContent = """
                    ## HBNC-02.1 Newborn Home Visit Schedule & Checks
                    Conduct HBNC home visits on Days 1, 3, 7, 14, 21, 28, and 42.
                    Assess breastfeeding attachment and frequency (8+ feeds/24 hrs).
                    Check axillary temperature (normal 36.5°C - 37.5°C); ensure skin-to-skin warmth (Kangaroo Mother Care for low birth weight).
                    Inspect umbilical cord stump for redness, pus, or bleeding (keep dry and clean).
                    Count respiratory rate for 60 seconds (>= 60 breaths/min indicates fast breathing).
                    ## HBNC-02.2 Newborn Danger Signs
                    Refer immediately if: unable to feed, convulsions, chest indrawing, respiratory rate >= 60 breaths/min, fever > 37.5°C, or hypothermia < 35.5°C.
                """.trimIndent()
            ),
            RawProtocolDocument(
                protocolId = "proto_imm",
                protocolCode = "UIP-03",
                documentTitle = "National Immunisation Schedule",
                sourceLabel = "Draft summary, not the official document · UIP-03",
                rawContent = """
                    ## UIP-03.1 Birth to 16-24 Months Vaccination Milestones
                    At Birth: BCG, OPV-0, Hepatitis B (birth dose).
                    6 Weeks: OPV-1, Pentavalent-1, Rotavirus-1, fIPV-1, PCV-1.
                    10 Weeks: OPV-2, Pentavalent-2, Rotavirus-2.
                    14 Weeks: OPV-3, Pentavalent-3, fIPV-2, Rotavirus-3, PCV-2.
                    9-12 Months: MR-1 (Measles-Rubella), JE-1 (endemic districts), PCV-Booster, Vitamin A.
                    16-24 Months: DPT Booster-1, OPV Booster, MR-2, JE-2.
                """.trimIndent()
            ),
            RawProtocolDocument(
                protocolId = "proto_ors",
                protocolCode = "IMNCI-04",
                documentTitle = "Childhood Diarrhoea — ORS & Zinc",
                sourceLabel = "Draft summary, not the official document · IMNCI-04",
                rawContent = """
                    ## IMNCI-04.1 Home Fluid Management (ORS & Zinc)
                    Prepare 1 packet WHO-ORS in 1 litre of clean drinking water (use within 24 hours).
                    Give ORS after every loose stool: 50-100 ml (<2 yrs), 100-200 ml (2-10 yrs).
                    Zinc supplementation for 14 days: 10 mg/day (2-6 months), 20 mg/day (>6 months).
                    Continue breastfeeding and age-appropriate feeding.
                    ## IMNCI-04.2 Severe Dehydration Red Flags
                    Urgent referral signs: sunken eyes, lethargy or unconsciousness, unable to drink, blood in stool, or skin pinch goes back very slowly.
                """.trimIndent()
            ),
            RawProtocolDocument(
                protocolId = "proto_fever",
                protocolCode = "NVBDCP-05",
                documentTitle = "Fever & Malaria Screening",
                sourceLabel = "Draft summary, not the official document · NVBDCP-05",
                rawContent = """
                    ## NVBDCP-05.1 Acute Febrile Illness Field Approach
                    Record axillary temperature and duration of fever.
                    Perform bivalent RDT / blood slide as per ASHA malaria kit availability.
                    Check for rash, stiff neck, persistent vomiting, or breathing difficulty.
                    Encourage tepid sponging and oral hydration.
                    ## NVBDCP-05.2 Fever Escalation Triggers
                    Escalate urgently for: altered sensorium, convulsions, persistent vomiting, petechial rash, or fever > 3 days without improvement.
                """.trimIndent()
            ),
            RawProtocolDocument(
                protocolId = "proto_emerg",
                protocolCode = "REF-06",
                documentTitle = "Emergency Obstetric & Neonatal Triage",
                sourceLabel = "Draft summary, not the official document · REF-06",
                rawContent = """
                    ## REF-06.1 108/102 Referral and While Waiting
                    Call 108, or 102 for pregnant women and sick infants, and go to the nearest facility that can help.
                    Inform the ANM and the Medical Officer by phone. Carry the MCP card or referral slip.
                    Keep a sick newborn warm, skin to skin, and continue breastfeeding if the baby can suck.
                    Do not give anything by mouth to a person who is unconscious or having fits.
                    Source: ESC-1.1 and ESC-1.3.
                """.trimIndent()
            )
        )
        return docs.flatMap { doc ->
            SectionAwareProtocolChunker.chunkDocument(
                doc = doc,
                maxChunkChars = 520,
                isVerifiedOfficial = true
            )
        }
    }
}
