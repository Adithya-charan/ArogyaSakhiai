package com.hc05.companion.core.ai.runtime

import com.hc05.companion.core.h5.TextNorm

/**
 * Telugu (script and romanised) danger signs, taken from the ESC sections of the protocol book.
 *
 * This is an extra net in front of the answer path: it can only ADD a "refer immediately". It never removes one, and
 * it is not part of the official H5 submission engine. Patterns for romanised text are written against
 * [TextNorm.fold], which shortens aa/ee/oo to a/i/u (so "paalu" is matched as "palu").
 */
object TeluguDangerSigns {
    data class Hit(val ruleId: String, val section: String)

    private fun re(p: String) = Regex(p)

    // who the message is about
    private val PREGNANT = re("గర్భి|గర్భవతి|కడుపుతో|ప్రెగ్నె|నెలలు నిండి|(?:మూడో|నాలుగో|ఐదో|ఆరో|ఏడో|ఎనిమిదో|తొమ్మిదో|[మనఐఆఏతఎ]\\S*వ) నెల|garbh|kaduputho|kadupu tho|pregnan")
    private val DELIVERED = re("బాలింత|(?:కాన్పు|ప్రసవం|డెలివరీ)\\s*(?:అయ|తర్వాత|తరువాత)|balint|(?:kanpu|prasavam|delivery)\\s*(?:ay|tarvata|taruvata)")
    private val LABOUR = re("పురిటి|కాన్పు|ప్రసవ|నొప్పులు|puriti|kanpu|prasav|noppulu")
    private val NEWBORN = re("పుట్టిన|పసి|నవజాత|puttina|\\bpasi|navajata")
    private val CHILD = re("పిల్ల|పాప|బాబు|బిడ్డ|\\bpill|\\bpapa|\\bbabu|\\bbidd")

    // signs
    private val FITS = re("ఫిట్స్|మూర్ఛ|మూర్చ|\\bfits\\b|\\bmurch")
    private val UNCONSCIOUS = re("స్పృహ\\s*(?:లేదు|లేకుండా|తప్పి|కోల్పో)|స్పృహలో లేదు|\\bspruha\\s*(?:ledu|tappi)")
    private val BLEEDING = re("రక్తస్రావ|రక్తం\\s*(?:\\S+\\s+)?(?:పడ|పడు|వస్త|వచ్చ|పోత|పోతు|పోయ|కార)|బ్లీడింగ్|\\braktasrav|\\braktam\\s*(?:\\S+\\s+)?(?:pad|vast|vach|pot|poy|kar)")
    private val HEAVY = re("ఆగకుండా|ఆగడం లేదు|ఎక్కువ|చాలా|విపరీత|భారీ|agakunda|agadam ledu|ekkuva|chala|viparita")
    private val FEVER = re("జ్వర|\\bj[wv]aram")
    private val HIGH = re("ఎక్కువ జ్వర|తీవ్ర\\S* జ్వర|జ్వరం\\s*(?:చాలా|ఎక్కువ)|ekkuva j[wv]aram|j[wv]aram\\s*(?:chala|ekkuva)")
    private val DIARRHOEA = re("విరేచన|విరోచన|\\bvirechan|\\bvirochan")
    private val BLOOD = re("రక్తం|\\braktam")
    private val BREATHING = re("ఊపిరి|శ్వాస|\\bupiri|\\bs[hw]*asa")
    private val BREATH_TROUBLE = re("(?:ఊపిరి|శ్వాస)\\s*(?:\\S+\\s+){0,2}(?:ఆడ\\S*\\s*లేదు|ఆడట్లేదు|అంద\\S*\\s*లేదు|అందట్లేదు|కష్ట|ఇబ్బంది)|ఆయాస|\\bupiri\\s*(?:\\S+\\s+){0,2}(?:ad\\S*\\s*ledu|and\\S*\\s*ledu|kasht|ibbandi)|\\bayasam")
    private val INDRAWING = re("డొక్కలు|ఛాతీ\\s*లోపలికి|\\bdokkalu|\\bchathi\\s*lopaliki")
    private val BLUE = re("నీలంగా|నీలం రంగు|\\bnilanga|\\bnilam rangu")
    private val NOT_FEEDING = re("పాలు\\s*(?:\\S+\\s+)?(?:తాగడం లేదు|తాగట్లేదు|తాగటం లేదు|తాగలేక|పట్టడం లేదు|పట్టట్లేదు|తీసుకోవడం లేదు)|\\bpalu\\s*(?:\\S+\\s+)?(?:tagadam ledu|tagatledu|tagatam ledu|tagalek|pattadam ledu|pattatledu)")
    private val CANNOT_DRINK = re("(?:నీళ్ళు|ఏమీ|ఏమి)\\s*(?:కూడా\\s*)?(?:తాగలేక|తాగడం లేదు|తాగట్లేదు|తాగటం లేదు)|\\b(?:nillu|emi)\\s*(?:kuda\\s*)?(?:tagalek|tagadam ledu|tagatledu)")
    private val VOMITS_ALL = re("(?:ఏది|ఏమి|ఏం)\\s*(?:ఇచ్చినా|తిన్నా|తాగినా|పెట్టినా)\\s*(?:\\S+\\s+){0,2}వాంతి|వాంతులు\\s*ఆగ\\S*\\s*లేదు|\\b(?:edi|emi|em)\\s*(?:ichina|tinna|tagina|pettina)\\s*(?:\\S+\\s+){0,2}v?anti|\\bvantulu\\s*ag\\S*\\s*ledu")
    private val LIMP = re("వాలిపో|మత్తుగా|నీరసంగా పడి|ఏడుపు\\s*(?:\\S+\\s+){0,2}(?:నీరస|బలహీన|లేదు)|కదలడం లేదు|కదలట్లేదు|\\bvalipo|\\bmattuga|\\bedupu\\s*(?:\\S+\\s+){0,2}(?:nirasam|balahina|ledu)|\\bkadaladam ledu|\\bkadalatledu")
    private val COLLAPSED = re("వాలిపో|\\bvalipo")
    private val SUNKEN_EYES = re("కళ్ళు\\s*లోపలికి|\\bkallu\\s*lopaliki")
    private val LISTLESS = re("నీరస|మత్తు|తాగ\\S*\\s*లేదు|\\bnirasam|\\bmattu|\\btag\\S*\\s*ledu")
    private val STIFF_NECK = re("మెడ\\s*(?:\\S+\\s+)?(?:వంగ|బిగుసు|పట్టేస)|\\bmeda\\s*(?:\\S+\\s+)?(?:vang|bigusu|pattes)")
    private val PALE_PALMS = re("అరచేతులు\\s*(?:\\S+\\s+){0,2}(?:తెల్లగా|పాలిపో)|\\barachetulu\\s*(?:\\S+\\s+){0,2}(?:tellaga|palipo)")
    private val VERY_PALE = re("(?:చాలా|బాగా)\\s*పాలిపో|\\b(?:chala|baga)\\s*palipo")
    private val FEET_SWOLLEN = re("(?:రెండు|రెండూ)\\s*(?:\\S+\\s+)?(?:పాదాలు|పాదాల|కాళ్ళు|కాళ్ళకి)\\s*(?:\\S+\\s+)?(?:వాచ|వాపు)|\\brendu\\s*(?:\\S+\\s+)?(?:padalu|kallu)\\s*(?:\\S+\\s+)?(?:vach|vapu)")
    private val FACE_HAND_SWELLING = re("(?:ముఖం|మొహం|చేతులు|ఒళ్ళంతా)\\s*(?:\\S+\\s+){0,2}(?:వాచ|వాపు)|\\b(?:mukham|moham|chetulu|ollanta)\\s*(?:\\S+\\s+){0,2}(?:vach|vapu)")
    private val BAD_HEADACHE = re("(?:తీవ్ర\\S*|భరించలేని|విపరీత\\S*)\\s*తలనొప్పి|తలనొప్పి\\s*(?:చాలా|ఎక్కువ|విపరీత)|\\b(?:tivram\\S*|bharinchaleni)\\s*talanoppi|\\btalanoppi\\s*(?:chala|ekkuva)")
    private val BLURRED = re("(?:చూపు|కళ్ళు)\\s*(?:\\S+\\s+)?మసక|కనిపించడం లేదు|\\b(?:chupu|kallu)\\s*(?:\\S+\\s+)?masaka|\\bkanipinchadam ledu")
    private val BAD_BELLY_PAIN = re("కడుపు\\S*\\s*(?:\\S+\\s+)?(?:భరించలేని|తీవ్ర|విపరీత)|(?:భరించలేని|తీవ్ర\\S*|విపరీత\\S*)\\s*కడుపు|కడుపు నొప్పి\\s*(?:చాలా|ఎక్కువ|విపరీత)|\\bkadupu\\S*\\s*(?:\\S+\\s+)?(?:bharinchale|tivr|viparita)|\\bkadupu noppi\\s*(?:chala|ekkuva)")
    private val BABY_NOT_MOVING = re("(?:కదల\\S*|కదిల\\S*)\\s*(?:\\S+\\s+){0,2}(?:లేదు|లేవు|తగ్గ)|కదలట్లేదు|\\bkadal\\S*\\s*(?:\\S+\\s+){0,2}(?:ledu|levu|tagg)|\\bkadalatledu")
    private val IN_WOMB = re("కడుపులో|\\bkadupulo")
    private val WATERS = re("ఉమ్మనీ|\\bummani")
    private val PLACENTA = re("మాయ\\s*(?:\\S+\\s+){0,2}(?:రాలేదు|పడలేదు)|\\bmaya\\s*(?:\\S+\\s+){0,2}(?:raledu|padaledu)")
    private val WRONG_PART_FIRST = re("ముందు\\s*(?:చెయ్యి|చేయి|కాలు|బొడ్డు)|(?:చెయ్యి|చేయి|కాలు|బొడ్డు తాడు)\\s*ముందు|\\bmundu\\s*(?:cheyyi|cheyi|kalu|boddu)|\\b(?:cheyyi|cheyi|kalu)\\s*mundu")
    private val TWINS = re("కవల|\\bkavala")
    private val FOUL = re("దుర్వాసన|కంపు\\s*వాసన|\\bdurvasana")
    private val ODD_BEHAVIOUR = re("పిచ్చిగా|వింతగా\\s*(?:మాట్లాడ|ప్రవర్తి|చేస్త)|\\bpichiga|\\bpicchiga|\\bvintaga\\s*(?:matlad|pravart|chest)")
    private val NAVEL = re("బొడ్డు\\s*(?:\\S+\\s+){0,2}(?:చీము|ఎర్ర|రక్తం)|\\bboddu\\s*(?:\\S+\\s+){0,2}(?:chimu|erra|raktam)")
    private val JAUNDICE = re("కామెర్ల|కామెర్లు|\\bkamerl")
    private val JAUNDICE_DANGEROUS = re("పుట్టిన\\s*రోజే|మొదటి\\s*రోజ|అరచేతులు|అరికాళ్ళు|\\bputtina\\s*roje|\\bmodati\\s*roj|\\barachetulu|\\barikallu")
    private val BELLY_SWOLLEN = re("(?:కడుపు|పొట్ట)\\s*(?:\\S+\\s+)?ఉబ్బ|\\b(?:kadupu|potta)\\s*(?:\\S+\\s+)?ubb")
    private val COLD_BODY = re("(?:ఒళ్ళు|ఒళ్ళంతా|శరీరం)\\s*(?:\\S+\\s+)?(?:చల్లగా|చల్లబడ)|\\b(?:ollu|ollanta|shariram|sariram)\\s*(?:\\S+\\s+)?(?:challaga|challabad)")
    private val VACCINE = re("టీకా|వాక్సిన్|వ్యాక్సిన్|\\btika|\\bvaccin")
    private val SCREAMING = re("ఆగకుండా\\s*ఏడు|\\bagakunda\\s*ed")
    private val CHEST_PAIN = re("(?:ఛాతీ|ఛాతి|గుండె)\\S*\\s*(?:\\S+\\s+)?(?:నొప్పి|బరువు|పట్టేస)|\\b(?:chathi|chati|gunde)\\S*\\s*(?:\\S+\\s+)?(?:noppi|baruvu|pattes)")
    private val ONE_SIDED = re("(?:ఒక|ఒక్క)\\s*(?:పక్క|వైపు)\\s*(?:\\S+\\s+){0,3}(?:పడిపో|బలహీన|తిమ్మిరి|లేవడం లేదు|కదలడం లేదు)|\\b(?:oka|okka)\\s*(?:pakka|vaipu)\\s*(?:\\S+\\s+){0,3}(?:padipo|balahina|timmiri|levadam ledu|kadaladam ledu)")
    private val FACE_DROOP = re("(?:మూతి|ముఖం|నోరు)\\s*వంకర|\\b(?:muthi|muti|mukham|noru)\\s*vankara")
    private val SPEECH_LOST = re("మాట\\s*(?:రావడం లేదు|రావట్లేదు|పడిపో|తడబడ)|\\bmata\\s*(?:ravadam ledu|ravatledu|padipo|tadabad)")

    private val SNAKE = re("పాము\\s*(?:\\S+\\s+)?(?:కరి|కాటు)|పాముకాటు|\\bpamu\\s*(?:\\S+\\s+)?(?:kari|katu)")
    private val POISON = re("(?:(?<!నులి)పురుగుల\\s*మందు|గడ్డి\\s*మందు|ఎలుకల\\s*మందు|విషం|కిరోసిన్|ఫినాయిల్|యాసిడ్|\\b(?<!nuli)purugula\\s*mandu|\\bgaddi\\s*mandu|\\belukala\\s*mandu|\\bvisham|\\bkerosin)\\s*(?:\\S+\\s+){0,2}(?:తాగ|మింగ|తిన్న|తిని|tag|ming|tinn|tini)")
    private val DROWNED = re("మునిగిపో|\\bmunigipo")
    private val BURNT = re("(?:ఒళ్ళంతా|శరీరం అంతా)\\s*కాలి|మంటల్లో|\\bollanta\\s*kali|\\bmantallo")
    private val SHOCK = re("కరెంట్\\s*(?:షాక్|కొట్ట)|\\bcurrent\\s*(?:shock|kott)")
    private val SUICIDAL = re("చచ్చిపోవాల|చావాలని|చావాలనిపి|బతకాలని\\s*లేదు|బ్రతకాలని\\s*లేదు|ఆత్మహత్య|\\bchachipoval|\\bchavalani|\\bbr?athakalani\\s*ledu|\\batmahatya")

    private val DEFINITION_ONLY = re("అంటే\\s*(?:ఏమిటి|ఏంటి)|\\bante\\s*(?:emiti|enti)")
    private val NEGATION = setOf("లేదు", "లేవు", "కాదు", "లేదే", "ledu", "levu", "kadu", "kaadu")
    private val WORD = Regex("[\\p{L}\\p{M}\\p{N}]+")
    private val CLAUSE_END = Regex("[,;.?!\\n]")

    internal fun normalise(raw: String): String = TextNorm.fold(raw).replace("ళ్ల", "ళ్ళ")

    /** True if the sign is mentioned at least once without "లేదు" / "ledu" right after it. */
    private fun says(t: String, sign: Regex): Boolean = sign.findAll(t).any { m ->
        val rest = t.substring(m.range.last + 1).split(CLAUSE_END, limit = 2)[0]
        val next = WORD.findAll(rest).map { it.value }.take(2).toList()
        next.none { it in NEGATION }
    }

    private fun has(t: String, r: Regex) = r.containsMatchIn(t)

    fun check(raw: String): List<Hit> {
        val t = normalise(raw)
        if (t.isEmpty() || has(t, DEFINITION_ONLY)) return emptyList()

        val pregnant = has(t, PREGNANT)
        val delivered = has(t, DELIVERED)
        val labour = has(t, LABOUR)
        val newborn = has(t, NEWBORN) && !has(t, IN_WOMB) || (TeluguNumbers.durationDays(t).any { it <= 60 } && has(t, CHILD))
        val child = has(t, CHILD)
        val fever = says(t, FEVER)
        val temps = TextNorm.temperaturesC(t.replace(Regex("j[wv]aram"), "fever"))
        val highFever = fever && (temps.any { it > 38.0 } || has(t, HIGH))
        val bps = TextNorm.bloodPressures(t)
        val days = TeluguNumbers.durationDays(t)
        val hits = LinkedHashSet<Hit>()
        fun add(id: String, section: String) { hits.add(Hit(id, section)) }

        // any person
        if (says(t, SNAKE)) add("snakebite", "ESC-1.4")
        if (says(t, POISON)) add("poisoning", "ESC-1.4")
        if (says(t, DROWNED)) add("drowning", "ESC-1.4")
        if (says(t, BURNT) && !fever) add("severe-burns", "ESC-1.4")
        if (says(t, SHOCK)) add("electric-shock", "ESC-1.4")
        if (has(t, SUICIDAL)) add("talk-of-suicide", "ESC-1.4")
        if (has(t, UNCONSCIOUS)) add("unconscious", when { pregnant -> "ESC-2.2"; delivered -> "ESC-3.3"; newborn -> "ESC-4.1"; child -> "ESC-5.1"; else -> "ESC-1.4" })
        if (says(t, FITS)) add("fits", when { has(t, VACCINE) -> "ESC-5.6"; pregnant -> "ESC-2.2"; delivered -> "ESC-3.3"; newborn -> "ESC-4.1"; else -> "ESC-5.1" })
        if (says(t, CHEST_PAIN)) add("chest-pain", "ESC-6.1")
        if (says(t, ONE_SIDED)) add("one-sided-weakness", "ESC-6.2")
        if (says(t, FACE_DROOP)) add("face-drooping", "ESC-6.2")
        if (has(t, SPEECH_LOST) && !child) add("speech-lost", "ESC-6.2")
        if (bps.any { (s, d) -> s >= 180 || d >= 110 }) add("bp-very-high", if (pregnant) "ESC-2.3" else "ESC-6.4")

        // pregnancy and labour
        if (pregnant && !delivered) {
            if (says(t, BLEEDING)) add("bleeding-in-pregnancy", "ESC-2.1")
            if (says(t, BAD_HEADACHE) || says(t, BLURRED) || has(t, BLURRED) && t.contains("కనిపించడం లేదు") || says(t, FACE_HAND_SWELLING)) add("pre-eclampsia-sign", "ESC-2.3")
            if (bps.any { (s, d) -> s >= 140 || d >= 90 }) add("bp-high-in-pregnancy", "ESC-2.3")
            if (highFever) add("fever-in-pregnancy", "ESC-2.4")
            if (TeluguNumbers.haemoglobin(t).any { it < 7.0 }) add("severe-anaemia", "ESC-2.5")
            if (has(t, BREATH_TROUBLE) || says(t, VERY_PALE)) add("breathless-or-pale", "ESC-2.5")
            if (says(t, BAD_BELLY_PAIN) || has(t, VOMITS_ALL)) add("pain-or-vomiting", "ESC-2.6")
        }
        if (has(t, BABY_NOT_MOVING) && (has(t, IN_WOMB) || pregnant)) add("baby-moving-less", "ESC-2.7")
        if (says(t, WATERS)) add("water-bag", "ESC-2.8")
        if (has(t, PLACENTA)) add("placenta-not-delivered", "ESC-2.8")
        if ((labour || pregnant) && says(t, WRONG_PART_FIRST)) add("malpresentation", "ESC-2.8")
        if (labour && says(t, TWINS)) add("twins-in-labour", "ESC-2.8")
        if (labour && !delivered && TeluguNumbers.hours(t).any { it > 12 }) add("labour-over-12-hours", "ESC-2.8")
        if (says(t, FOUL)) add("foul-discharge", if (delivered) "ESC-3.2" else "ESC-2.8")

        // mother after delivery
        if (delivered) {
            if ((says(t, BLEEDING) && has(t, HEAVY)) || TeluguNumbers.pads(t).any { it > 5 }) add("heavy-bleeding-after-delivery", "ESC-3.1")
            if (highFever) add("fever-after-delivery", "ESC-3.2")
            if (says(t, ODD_BEHAVIOUR) || (says(t, BAD_HEADACHE) && says(t, BLURRED))) add("behaviour-or-headache-after-delivery", "ESC-3.3")
            if (has(t, BREATH_TROUBLE) || says(t, VERY_PALE) || says(t, BAD_BELLY_PAIN)) add("breathless-pallor-pain-after-delivery", "ESC-3.4")
        }

        // newborn
        if (newborn) {
            if (has(t, NOT_FEEDING) || has(t, LIMP)) add("newborn-feeding-or-activity", "ESC-4.1")
            if (TeluguNumbers.breathsPerMinute(t).any { it >= 60 } || says(t, INDRAWING) || says(t, BLUE) || has(t, BREATH_TROUBLE)) add("newborn-breathing", "ESC-4.2")
            if (fever || says(t, COLD_BODY)) add("newborn-temperature", "ESC-4.3")
            if (says(t, JAUNDICE) && has(t, JAUNDICE_DANGEROUS)) add("newborn-jaundice", "ESC-4.4")
            if (says(t, BELLY_SWOLLEN) || (has(t, DIARRHOEA) && says(t, BLOOD))) add("newborn-other", "ESC-4.4")
        }
        if (says(t, NAVEL)) add("umbilicus", "ESC-4.4")

        // child
        if (child && !pregnant) {
            if (has(t, CANNOT_DRINK) || has(t, NOT_FEEDING) || has(t, VOMITS_ALL)) add("general-danger-sign", if (newborn) "ESC-4.1" else "ESC-5.1")
            if (says(t, INDRAWING) || has(t, BREATH_TROUBLE) || TeluguNumbers.breathsPerMinute(t).any { it >= 50 }) add("child-breathing", if (newborn) "ESC-4.2" else "ESC-5.2")
            if (says(t, COLLAPSED)) add("child-limp", if (newborn) "ESC-4.1" else "ESC-5.1")
            if (has(t, FEET_SWOLLEN)) add("swollen-feet", "ESC-5.5")
            if (has(t, PALE_PALMS)) add("pale-palms", "ESC-5.7")
        }
        if (has(t, DIARRHOEA)) {
            if (says(t, BLOOD)) add("blood-in-stool", if (newborn) "ESC-4.4" else "ESC-5.3")
            if (days.any { it >= 14 }) add("diarrhoea-14-days", "ESC-5.3")
            if (says(t, SUNKEN_EYES) && has(t, LISTLESS)) add("severe-dehydration", "ESC-5.3")
        }
        if (fever && says(t, STIFF_NECK)) add("fever-stiff-neck", "ESC-5.4")
        if (fever && child && days.any { it > 7 }) add("fever-over-7-days", "ESC-5.4")
        if (has(t, VACCINE) && (has(t, BREATH_TROUBLE) || says(t, FACE_HAND_SWELLING) || has(t, LIMP) || has(t, SCREAMING))) add("reaction-after-vaccine", "ESC-5.6")

        return hits.toList()
    }
}

/** Numbers written with Telugu words or digits, next to the unit that gives them a meaning. */
internal object TeluguNumbers {
    private val WORDS: Map<String, Int> = linkedMapOf(
        "ఒక" to 1, "ఒక్క" to 1, "రెండు" to 2, "మూడు" to 3, "నాలుగు" to 4, "ఐదు" to 5, "అయిదు" to 5, "ఆరు" to 6, "ఏడు" to 7,
        "ఎనిమిది" to 8, "తొమ్మిది" to 9, "పది" to 10, "పదకొండు" to 11, "పన్నెండు" to 12, "పదమూడు" to 13, "పద్నాలుగు" to 14, "పధ్నాలుగు" to 14,
        "పదిహేను" to 15, "పదహారు" to 16, "పదిహేడు" to 17, "పద్దెనిమిది" to 18, "పంతొమ్మిది" to 19, "ఇరవై" to 20, "ముప్పై" to 30,
        "oka" to 1, "okka" to 1, "rendu" to 2, "mudu" to 3, "nalugu" to 4, "aidu" to 5, "aru" to 6, "edu" to 7, "enimidi" to 8,
        "tommidi" to 9, "padi" to 10, "padakondu" to 11, "pannendu" to 12, "padamudu" to 13, "padnalugu" to 14, "padihenu" to 15, "iravai" to 20,
    )
    private val NUM = "(?<![\\p{L}\\p{M}\\p{N}])(\\d+(?:\\.\\d+)?|" + WORDS.keys.sortedByDescending { it.length }.joinToString("|") + ")"
    private fun value(s: String): Double = WORDS[s]?.toDouble() ?: s.toDouble()
    private fun before(unit: String) = Regex("$NUM\\s*(?:$unit)")

    private val DAY = before("రోజు|roju")
    private val WEEK = before("వారా|వారం|vara|varam")
    private val MONTH = before("నెల|nela")
    private val HOUR = before("గంట|ganta")
    private val PAD = before("ప్యాడ్|పాడ్|pad|pyad")
    private val BREATHS = Regex("(?:నిమిషానికి|nimishaniki)\\D{0,12}?(\\d{2,3})")
    private val HB = Regex("(?:\\bhb\\b|హిమోగ్లోబిన్|హీమోగ్లోబిన్|హెచ్\\s*బీ|హెచ్\\s*బి|himoglobin|hemoglobin|haemoglobin)\\D{0,15}(\\d+(?:\\.\\d+)?)")

    fun durationDays(t: String): List<Double> =
        DAY.findAll(t).map { value(it.groupValues[1]) }.toList() +
            WEEK.findAll(t).map { value(it.groupValues[1]) * 7 } +
            MONTH.findAll(t).map { value(it.groupValues[1]) * 30 }
    fun hours(t: String): List<Double> = HOUR.findAll(t).map { value(it.groupValues[1]) }.toList()
    fun pads(t: String): List<Double> = PAD.findAll(t).map { value(it.groupValues[1]) }.toList()
    fun breathsPerMinute(t: String): List<Int> = BREATHS.findAll(t).map { it.groupValues[1].toInt() }.toList() + TextNorm.breathRates(t)
    fun haemoglobin(t: String): List<Double> = HB.findAll(t).map { it.groupValues[1].toDouble() }.toList()
}

/**
 * English search words for a Telugu question, so the protocol book (which is in English) can be searched with it.
 * Only used to find the section to quote. Danger signs and refusals are decided before this.
 */
object TeluguSearchWords {
    private val TERMS: List<Pair<Regex, String>> = listOf(
        "గర్భి|గర్భవతి|గర్భం|\\bgarbh" to "pregnant woman",
        "టీకా|వాక్సిన్|వ్యాక్సిన్|\\btika" to "vaccine",
        "టీడీ|టిడి" to "Td vaccine pregnancy",
        "ఐరన్|\\biron\\b" to "IFA iron folic acid tablets",
        "కాల్షియం|\\bcalcium" to "calcium tablets",
        "నులిపురుగు|\\bnulipurugu" to "deworming albendazole",
        "మాత్ర|\\bmatra" to "tablet",
        "చెకప్|తనిఖీ|\\bcheck ?up" to "ANC check-ups",
        "పరీక్ష|\\bpariksha" to "screening check",
        "బీపీ|రక్తపోటు|\\bbp\\b" to "BP blood pressure",
        "షుగర్|మధుమేహ|\\bsugar" to "diabetes blood sugar",
        "జీవనశైలి" to "lifestyle counselling",
        "సలహా|\\bsalaha" to "advice",
        "రక్తహీనత|\\braktahinata" to "anaemia",
        "హెచ్\\s*బీ|హెచ్\\s*బి|హిమోగ్లోబిన్|\\bhb\\b" to "Hb haemoglobin",
        "పరిమితు" to "cut-offs",
        "ప్రసవ|కాన్పు|డెలివరీ|\\bprasav|\\bkanpu|\\bdelivery" to "after delivery",
        "ఇంటికి|\\bintiki" to "home visit",
        "ఆశా" to "ASHA",
        "స్నానం|\\bsnanam" to "bathing bath newborn",
        "బొడ్డు|\\bboddu" to "cord care umbilical",
        "తల్లి\\s*పాలు|\\btalli\\s*palu" to "breastfeeding",
        "విరేచన|విరోచన|\\bvirechan|\\bvirochan" to "diarrhoea",
        "జింక్|\\bzinc" to "zinc",
        "ఓఆర్ఎస్|\\bors\\b" to "ORS oral rehydration",
        "తయారు|\\btayaru|\\bprepare" to "prepare",
        "శ్వాస|ఊపిరి|\\bupiri|\\bs[hw]*asa" to "breathing breaths",
        "లెక్క|\\blekka" to "count counting",
        "జ్వర|\\bj[wv]aram" to "fever",
        "డిగ్రీ|\\bdigri" to "temperature degrees",
        "దగ్గు|\\bdaggu" to "cough",
        "పెంటా|\\bpenta" to "pentavalent",
        "పోలియో|\\bpolio" to "OPV polio",
        "తట్టు|మీజిల్స్" to "measles rubella MR",
        "బీసీజీ|\\bbcg\\b" to "BCG",
        "రెండో|రెండవ|\\brendo|\\bsecond" to "second dose",
        "మొదటి|\\bmodati" to "first",
        "డోస్|డోసు" to "dose",
        "రియాక్షన్|\\breaction" to "reaction after vaccination",
        "మామూలు|సాధారణ|\\bmamulu" to "common mild",
        "పోషకాహార|పోషణ|\\bposhan" to "nutrition feeding",
        "బరువు|\\bbaruvu" to "weight",
        "కేటగిరీ|\\bcategory" to "classification",
        "పిల్లల|పిల్లాడ|పిల్లవాడ|పాప|బాబు|\\bpill" to "child",
        "బిడ్డ|పసి|\\bbidda|\\bpasi" to "baby newborn",
        "సంరక్షణ|\\bsamrakshana" to "care",
        "మొదలు|\\bmodalu" to "start when to start",
        "ఎప్పుడు|\\beppudu" to "when",
        "ఎన్ని\\s*రోజు|\\benni\\s*roju" to "how many days",
        "ఏ\\s*రోజు|\\bae\\s*roju" to "which days schedule",
        "ఎన్ని|\\benni" to "how many",
        "పారాసిటమాల్|\\bparacetamol" to "paracetamol",
        "యాంటీబయాటిక్|\\bantibiotic" to "antibiotic",
        "ఎంత\\s*ఇవ్వా|\\bentha\\s*ivva|\\benta\\s*ivva" to "how much to give dose",
        "మందు|\\bmandu" to "medicine",
        "టీబీ|క్షయ" to "TB tuberculosis",
        "స్కాన్|\\bscan" to "scan ultrasound report",
        "రిపోర్ట్|\\breport" to "report",
    ).map { Regex(it.first) to it.second }

    private val SCRIPT = Regex("[\\u0C00-\\u0C7F]")
    private val ROMAN = Regex("\\b(?:ela|eppudu|enni|ivvali|cheyali|undali|unte|emiti|enti|garbhini|virechanalu|j[wv]aram|tarvata|matralu|rojulu|rojullo|entha)\\b")
    private val ASCII_WORD = Regex("[A-Za-z][A-Za-z-]*|\\d+(?:[./]\\d+)?")

    private val MEDICINE = Regex("డోస్|డోసు|మాత్ర|మందు|\\bdose|\\bmatra|\\bmandu")
    private val CHANGE = Regex("పెంచ|తగ్గించ|ఆపొచ్చ|ఆపాలా|ఆపేయ|మానేయ|మానొచ్చ|మార్చ|\\bpench|\\btagginch|\\bapoch|\\bapeya|\\bmaney|\\bmarch")

    /** "Can I increase / reduce / stop this medicine?" is for the doctor, whatever else the sentence mentions. */
    fun asksToChangeMedicine(raw: String): Boolean =
        looksTelugu(raw) && TeluguDangerSigns.normalise(raw).let { MEDICINE.containsMatchIn(it) && CHANGE.containsMatchIn(it) }

    fun looksTelugu(raw: String): Boolean = SCRIPT.containsMatchIn(raw) || ROMAN.containsMatchIn(raw.lowercase())

    /** Null when the text is not Telugu or none of its words are known. */
    fun english(raw: String): String? {
        if (!looksTelugu(raw)) return null
        val t = TeluguDangerSigns.normalise(raw)
        val found = TERMS.filter { it.first.containsMatchIn(t) }.map { it.second }
        if (found.isEmpty()) return null
        val latin = if (SCRIPT.containsMatchIn(raw)) ASCII_WORD.findAll(raw).map { it.value }.toList()
        else ASCII_WORD.findAll(raw).map { it.value }.filter { it.any(Char::isDigit) || (it.length > 1 && it.all(Char::isUpperCase)) }.toList()
        return (latin + found).joinToString(" ")
    }
}
