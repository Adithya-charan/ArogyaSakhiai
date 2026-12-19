package com.hc05.companion.core.ai.runtime

import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.AssistantResponse

/**
 * A message like "fever", "tablet" or "baby is not well" names too little to pick a protocol section, and searching
 * with it returns whichever section shares the word (for "tablet": a zinc dose table). The worker is asked what is
 * happening instead. Only consulted after the danger-sign checks have found nothing.
 */
internal object VagueQuestion {
    private fun words(s: String) = s.trim().split(Regex("\\s+")).toSet()

    private val FILLER = words("""
        she he her his it the a an my is has have had there in of and with very some little bit today now please
        baby child kid woman mother person patient lady
        hai ha ho ko ki ka ke se me mein bhi bahut thoda bachcha baccha bacha bachche bache mahila aurat usko use uski unko
        है को की का के से में भी बहुत थोड़ा बच्चा बच्चे बच्ची महिला उसको उसे
        పాప పాపకి పాపకు బాబు బాబుకి బాబుకు బిడ్డ బిడ్డకి ఆమె ఆమెకి ఆమెకు ఆయన ఆయనకి ఆయనకు పిల్లాడికి పిల్లవాడికి చాలా ఉంది
        chala undi papaki babuki biddaki ameki ayanaki
    """)

    private val TOO_GENERAL = words("""
        fever bukhar बुखार జ్వరం jwaram jvaram pain dard दर्द నొప్పి noppi cough khansi खांसी దగ్గు daggu
        swelling sujan सूजन వాపు vapu vomiting ulti उल्टी వాంతి vanti weak weakness kamzori कमजोरी నీరసం
        tablet tablets goli गोली మాత్ర matra medicine dawai दवाई దవాఖాన మందు mandu vaccine teeka tika टीका టీకా
        weight wajan वजन బరువు baruvu sugar शुगर షుగర్ bp बीपी బీపీ
        help unwell sick bimar बीमार not well theek thik ठीक nahi नहीं tabiyat तबीयत kharab खराब
        బాగోలేదు బాలేదు baledu bagoledu problem issue what should i do kya karu karun करूं करें क्या ఏం చేయాలి em cheyali
        ok okay hello hi
    """)

    private val WORD = Regex("[\\p{L}\\p{M}\\p{N}]+")

    fun isVague(raw: String): Boolean {
        if (raw.any { it.isDigit() }) return false
        val tokens = WORD.findAll(raw.lowercase()).map { it.value }.toList()
        if (tokens.size > 6) return false
        return tokens.all { it in FILLER || it in TOO_GENERAL }
    }

    fun ask(query: AssistantQuery, languageCode: String): AssistantResponse.Clarification {
        val raw = query.rawText
        val language = when {
            raw.any { it in '\u0C00'..'\u0C7F' } -> "te"
            raw.any { it in '\u0900'..'\u097F' } -> "hi"
            else -> languageCode
        }
        return when (language) {
            "te" -> AssistantResponse.Clarification(
                "ఇంకొంచెం చెప్పండి. ఇది ఎవరి గురించి, ఏం జరుగుతోంది? వీటిలో ఏదైనా ఉంటే దాన్ని నొక్కండి.",
                listOf("ఫిట్స్ వస్తున్నాయి", "స్పృహ లేదు", "పాప నీళ్ళు కూడా తాగలేకపోతోంది", "గర్భిణికి రక్తస్రావం అవుతోంది"),
            )
            "hi" -> AssistantResponse.Clarification(
                "थोड़ा और बताइए। यह किसके बारे में है, और क्या हो रहा है? इनमें से कुछ हो तो उसे दबाइए।",
                listOf("दौरे आ रहे हैं", "होश में नहीं है", "बच्चा कुछ भी नहीं पी रहा", "गर्भवती को खून बह रहा है"),
            )
            else -> AssistantResponse.Clarification(
                "Tell me a little more. Who is it about, and what is happening? If any of these is true, tap it.",
                listOf("The child is having fits", "The person is unconscious", "The child is not able to drink or breastfeed", "Bleeding in pregnancy"),
            )
        }
    }
}
