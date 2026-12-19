package com.hc05.companion.core.ai.runtime.voice

/**
 * What a worker may call each thing, in English, Telugu, Hindi and their Roman spellings.
 * [exact] words must match a whole word; others also match with Telugu or Hindi suffixes.
 */
internal enum class Concept(val exact: Boolean, vararg val phrases: String) {
    YES(
        true, "yes", "yeah", "yep", "ok", "okay", "confirm", "correct", "haan", "han", "ha", "ji", "theek hai",
        "avunu", "sare", "हां", "हाँ", "जी", "ठीक है", "सही", "అవును", "సరే", "అవునండి"
    ),
    NO(
        true, "no", "nope", "don't", "dont", "wrong", "nahi", "nahin", "mat", "kaadu", "kadu", "vaddu",
        "नहीं", "मत", "गलत", "కాదు", "వద్దు"
    ),
    CANCEL(
        false, "cancel", "never mind", "nevermind", "forget it", "rehne do", "cancel cheyyi",
        "रद्द", "रहने दो", "कैंसिल", "రద్దు", "క్యాన్సిల్"
    ),
    STOP(true, "stop", "quiet", "silence", "chup", "ruko", "aapu", "चुप", "रुको", "बंद करो", "ఆపు", "ఆపండి"),
    REPEAT(
        false, "repeat", "say again", "say that again", "say it again", "once more", "phir se", "dobara", "malli cheppu",
        "फिर से", "दोबारा", "మళ్ళీ చెప్పు", "మళ్ళీ", "ఇంకోసారి"
    ),
    HELP(
        false, "help", "what can you do", "what can i say", "madad", "sahayam",
        "मदद", "क्या कर सकती", "क्या कर सकते", "సహాయం", "ఏమి చేయగలవు", "ఏం చేయగలవు"
    ),
    EXPLAIN(
        false, "explain this", "explain the screen", "what is this", "what is on this screen", "where am i",
        "read this", "yeh kya hai", "ye kya hai", "idi enti", "यह क्या है", "ये क्या है", "यह समझाओ",
        "ఇది ఏమిటి", "ఇది ఏంటి", "దీన్ని వివరించు", "स्क्रीन समझाओ", "screen samjhao", "స్క్రీన్ ఏమిటి",
        "స్క్రీన్ ఏంటి", "స్క్రీన్ వివరించు"
    ),
    SHOW(
        false, "show", "list", "see", "view", "display", "dikhao", "dikhaiye", "chupinchu", "choopinchu",
        "दिखाओ", "दिखाइए", "दिखा", "చూపించు", "చూపండి", "చూపు"
    ),
    OPEN(
        false, "open", "go to", "take me", "kholo", "kholiye", "teruvu", "where is", "kahan hai", "कहां है", "ఎక్కడ ఉంది",
        "खोलो", "खोलें", "खोलिए", "ले चलो", "ఓపెన్", "తెరువు", "తెరవండి", "వెళ్ళు"
    ),
    SEARCH(
        false, "search", "find", "look for", "look up", "dhundo", "dhoondo", "vetuku",
        "खोजो", "खोजें", "ढूंढो", "ढूँढो", "వెతుకు", "వెతకండి"
    ),
    BACK(
        false, "back", "go back", "previous screen", "peeche", "wapas", "venakki",
        "पीछे", "वापस", "వెనక్కి", "వెనుకకు"
    ),
    THAT(
        true, "that", "it", "this", "this one", "that one", "wahi", "wo wala", "adi", "यह", "ये", "इस",
        "वही", "वो वाला", "ఈ", "అది", "దాన్ని"
    ),
    PREVIOUS(false, "previous one", "the one before", "पिछला वाला", "पिछली वाली", "ఇంతకు ముందు"),
    COUNT(false, "how many", "count", "kitne", "kitni", "enni", "कितने", "कितनी", "ఎన్ని", "ఎంతమంది", "ఎంత మంది"),
    MARK_DONE(
        false, "mark", "visit done", "is done", "done with", "visit completed", "complete the visit",
        "completed the visit", "finish the visit", "finished the visit", "ho gaya", "ho gayi", "ayipoyindi",
        "हो गया", "हो गई", "पूरी करो", "पूरा करो", "पूरा हो", "అయిపోయింది", "పూర్తయింది", "పూర్తి చేయి",
        "పూర్తి చేయండి"
    ),
    SCHEDULE(
        false, "schedule", "follow up", "follow-up", "followup", "remind me", "add a visit", "add visit",
        "new visit", "book a visit", "agli visit", "अगली विजिट", "फॉलो अप", "फॉलोअप", "विजिट जोड",
        "ఫాలో అప్", "ఫాలోఅప్", "తదుపరి భేటీ", "విజిట్ చేర్చు"
    ),
    RECORD(
        false, "record", "note", "enter", "save", "write", "likho", "darj", "namodu", "नोट",
        "लिखो", "लिखें", "दर्ज", "నమోదు", "రాయి"
    ),
    BLOOD_PRESSURE(false, "bp", "blood pressure", "बीपी", "रक्तचाप", "బీపీ", "రక్తపోటు"),
    TEMPERATURE(false, "temperature", "temp", "तापमान", "ఉష్ణోగ్రత", "టెంపరేచర్"),
    DUE_DATE(
        false, "due date", "edd", "delivery date", "last period", "last menstrual", "lmp",
        "डिलीवरी की तारीख", "प्रसव की तारीख", "आखिरी माहवारी", "आखिरी पीरियड",
        "డెలివరీ తేదీ", "ప్రసవ తేదీ", "చివరి నెలసరి"
    ),

    RESCHEDULE(
        false, "reschedule", "postpone", "move the visit", "move visit", "put off", "टाल", "आगे बढ़ा",
        "बाद में करो", "వాయిదా"
    ),
    TOMORROW(false, "tomorrow", "kal", "repu", "कल", "రేపు", "రేపటి"),
    DAY_AFTER(false, "day after tomorrow", "parso", "ellundi", "परसों", "ఎల్లుండి"),
    ADD(true, "add", "जोड़ो", "जोड़ें", "చేర్చు", "చేర్చండి"),
    FINISH(true, "complete", "finish", "close"),
    NEXT_WEEK(false, "next week", "agle hafte", "vachche vaaram", "अगले हफ्ते", "अगले सप्ताह", "వచ్చే వారం"),

    // Settings
    LANGUAGE_WORD(false, "language", "bhasha", "भाषा", "భాష"),
    SPEAK(false, "speak", "talk in", "reply in", "change to", "switch to", "bolo", "matladu", "बोलो", "మాట్లాడు"),
    ENGLISH(false, "english", "अंग्रेजी", "अंग्रेज़ी", "इंग्लिश", "ఇంగ్లీష్", "ఆంగ్లం"),
    TELUGU(false, "telugu", "तेलुगु", "तेलुगू", "తెలుగు"),
    HINDI(false, "hindi", "हिंदी", "हिन्दी", "హిందీ"),
    DARK(false, "dark mode", "dark theme", "night mode", "डार्क मोड", "డార్క్ మోడ్"),
    LIGHT(false, "light mode", "light theme", "day mode", "लाइट मोड", "లైట్ మోడ్"),
    BIG_TEXT(
        false, "big text", "large text", "bigger text", "bigger letters", "letters bigger", "text bigger",
        "बड़े अक्षर", "अक्षर बड़े", "పెద్ద అక్షరాలు", "అక్షరాలు పెద్ద"
    ),
    BATTERY_SAVER(
        false, "battery saver", "save battery", "बैटरी सेवर", "बैटरी बचा", "బ్యాటరీ సేవర్", "బ్యాటరీ ఆదా"
    ),

    SWITCH_OFF(false, "off", "disable", "band karo", "बंद", "ఆఫ్"),

    // Filters
    F_ALL(true, "all", "everything", "sab", "anni", "सब", "सभी", "అన్ని", "అన్నీ"),
    F_OVERDUE(
        false, "overdue", "missed", "late visits", "chhooti", "छूटी", "छूट गई", "पिछली बाकी",
        "తప్పిన", "ఆలస్యమైన", "గడువు దాటిన"
    ),
    F_URGENT(false, "urgent", "priority", "high risk", "important", "zaroori", "अर्जेंट", "जरूरी", "ముఖ్యమైన"),
    F_COMPLETED(false, "completed", "finished", "done ones", "पूरी हुई", "पूरे हुए", "పూర్తయిన", "అయిపోయిన"),
    F_PENDING(false, "pending", "remaining", "left", "baaki", "baki", "बाकी", "మిగిలిన", "పెండింగ్"),
    F_PREGNANCY(
        false, "pregnant", "pregnancy", "pregnancies", "anc", "antenatal", "garbhini", "garbhvati",
        "गर्भवती", "गर्भावस्था", "గర్భిణి", "గర్భిణీ", "గర్భవతి"
    ),
    F_NEWBORN(false, "newborn", "newborns", "new born", "babies", "hbnc", "नवजात", "నవజాత", "పసికందు"),
    F_IMMUNISATION(
        false, "immunisation", "immunization", "immunisations", "vaccine", "vaccines", "vaccination", "teeka",
        "टीका", "टीकाकरण", "టీకా", "టీకాలు"
    ),
    F_HYPERTENSION(false, "hypertension", "high bp", "bp patients", "bp patient", "bp wala", "bp wale",
        "bp walon", "bp families", "bp visits", "bp unna", "बीपी वाले", "बीपी वाला", "బీపీ ఉన్న", "हाई बीपी", "अधिक रक्तचाप", "హై బీపీ", "రక్తపోటు ఉన్న"),
    F_DIABETES(false, "diabetes", "diabetic", "sugar patients", "sugar wala", "sugar wale", "sugar families", "sugar visits",
        "sugar unna", "शुगर वाले", "షుగర్ ఉన్న", "मधुमेह", "शुगर", "మధుమేహం", "షుగర్"),

    // Things and screens
    VISITS(false, "visit", "visits", "विजिट", "भेंट", "విజిట్", "భేటీ"),
    TODAY(false, "today", "todays", "aaj", "ee roju", "iroju", "आज", "ఈ రోజు", "ఈరోజు", "నేడు"),
    FAMILIES(
        false, "family", "families", "household", "households", "house", "houses", "register", "parivar", "kutumbam",
        "ghar", "परिवार", "घर", "रजिस्टर", "కుటుంబ", "ఇళ్ళు", "ఇల్లు", "రిజిస్టర్"
    ),
    S_HOME(false, "home", "main screen", "होम", "मुख्य स्क्रीन", "హోమ్"),
    S_EMERGENCY(false, "emergency", "danger signs", "इमरजेंसी", "आपातकाल", "ఎమర్జెన్సీ", "అత్యవసర"),
    S_OUTBOX(
        false, "outbox", "referrals", "referral", "messages", "sms", "रेफरल", "संदेश", "आउटबॉक्स",
        "రెఫరల్", "సందేశాలు", "అవుట్‌బాక్స్", "ఔట్‌బాక్స్"
    ),
    S_PROFILE(false, "profile", "my details", "प्रोफाइल", "ప్రొఫైల్"),
    S_PROTOCOLS(false, "protocol", "protocols", "guide book", "guidebook", "प्रोटोकॉल", "ప్రోటోకాల్"),
    S_LEARN(false, "learn", "learning", "practice", "practise", "quiz", "training", "सीखें", "अभ्यास", "నేర్చు", "అభ్యాసం"),
    S_DEVICE(false, "device", "settings", "storage", "डिवाइस", "सेटिंग", "డివైస్", "సెట్టింగ్", "పరికరం"),
    S_CALCULATORS(false, "calculator", "calculators", "calculate", "कैलकुलेटर", "కాలిక్యులేటర్", "లెక్క"),
    S_CARE(false, "care tracking", "appointments", "care", "अपॉइंटमेंट", "అపాయింట్"),
    S_AI_MODEL(false, "ai model", "model", "मॉडल", "మోడల్"),
    S_ASK(false, "ask sakhi", "ask a question", "सवाल पूछ", "ప్రశ్న అడ")
}

/** Words that carry no name when looking for a person or family in a command. */
internal val FILLER_WORDS: Set<String> = setOf(
    "a", "an", "the", "of", "for", "to", "in", "on", "me", "my", "please", "and", "with", "named", "called",
    "s", "is", "are", "mrs", "mr", "number", "one", "ones", "only", "now", "can", "you", "i", "want",
    "ka", "ki", "ke", "ko", "ek", "karo", "kar", "do", "hai", "wala", "wali", "ji", "se", "mein", "me",
    "cheyyi", "cheyandi", "lo", "ki", "ni", "nu", "ivvu",
    "over", "by", "bata", "at", "degree", "degrees", "celsius", "fahrenheit", "reading", "her", "his", "she",
    "he", "their", "this", "that", "it", "has", "have", "had", "done", "complete", "update", "details",
    "pressure", "blood", "meant", "mean", "instead", "actually", "wrong", "thanks", "thank", "family",
    "no", "yes", "not", "was", "just", "also", "again", "her's",
    "mera", "meri", "mere", "hamara", "hamare", "hamari", "apna", "apne", "apni", "unka", "uska", "iska",
    "unke", "sab", "saare", "sare", "sabhi", "wale", "walon", "naa", "maa", "mana", "anni", "andaru",
    "unna", "our", "all", "मेरा", "मेरी", "मेरे", "हमारे", "सब", "सभी", "सारे", "वाले",
    "నా", "మా", "మన", "అన్ని", "అందరూ", "ఉన్న",
    "day", "days", "din", "after", "visit's", "दिन", "बाद", "రోజుల", "రోజు", "తర్వాత",
    "का", "की", "के", "को", "एक", "करो", "करें", "दो", "है", "वाला", "वाली", "में", "से", "और", "सिर्फ",
    "కి", "ని", "లో", "యొక్క", "చేయి", "చేయండి", "ఒక", "మాత్రమే",
    // Words around a command that are never part of a name.
    "as", "am", "be", "been", "will", "would", "could", "should", "let", "need", "like", "down", "put",
    "screen", "page", "section", "read", "baby's", "पर", "पे", "बटा", "बाय", "చేయగలవా", "బై", "కోసం",
    "स्क्रीन", "पेज", "भाग", "सूची", "लिस्ट", "चाहिए", "స్క్రీన్", "పేజీ", "విభాగం", "జాబితా", "లిస్ట్",
    "కావాలి", "लिए", "के", "వాళ్ళ",
    // Helping verbs: "वाయిదా వేయండి", "కि పెట్టండి", "टाल रखो".
    "move", "shift", "push", "pettu", "pettandi", "వేయి", "వేయండి", "పెట్టు", "పెట్టండి", "మార్చు", "మార్చండి",
    "रखो", "रखें", "रख"
)

/** Words that may sit next to "yes" or "no" without turning the answer into a new command. */
internal val ANSWER_WORDS: Set<String> = setOf(
    "please", "save", "it", "do", "go", "ahead", "that", "right", "sir", "madam", "didi", "ji", "kar",
    "karo", "karein", "cheyyi", "cheyandi", "कर", "करो", "करें", "दो", "జీ", "చేయి", "చేయండి"
)

internal val ORDINAL_WORDS: Map<String, Int> = buildMap {
    listOf(
        listOf("first", "1st", "pehla", "pehli", "modati", "पहला", "पहली", "पहले", "మొదటి", "మొదటిది"),
        listOf("second", "2nd", "doosra", "dusra", "doosri", "rendava", "दूसरा", "दूसरी", "దूसरे", "రెండవ", "రెండో"),
        listOf("third", "3rd", "teesra", "teesri", "moodava", "तीसरा", "तीसरी", "మూడవ", "మూడో"),
        listOf("fourth", "4th", "chautha", "nalugava", "चौथा", "चौथी", "నాలుగవ", "నాల్గవ"),
        listOf("fifth", "5th", "paanchva", "aidava", "पांचवां", "पांचवीं", "ఐదవ", "ఐదో")
    ).forEachIndexed { index, words -> words.forEach { put(it, index + 1) } }
}

internal val ENGLISH_QUESTION_WORDS: Set<String> =
    setOf("how", "what", "when", "why", "which", "who", "where", "can", "should", "does", "is", "are", "may")

internal val QUESTION_WORDS: Set<String> = ENGLISH_QUESTION_WORDS + setOf(
    "kya", "kaise", "kab", "kyun", "kitna", "ela", "eppudu", "enduku", "emi",
    "क्या", "कैसे", "कब", "क्यों", "कितना", "कौन", "कहां", "कहाँ",
    "ఎలా", "ఎప్పుడు", "ఎందుకు", "ఏమి", "ఏది", "ఎంత", "ఎక్కడ"
)

internal val ROMAN_HINDI_WORDS: Set<String> = setOf(
    "kholo", "kholiye", "dikhao", "dikhaiye", "karo", "hai", "mein", "aaj", "kitne", "kitni", "nahi", "haan",
    "kya", "kaise", "peeche", "wapas", "dhundo", "wala", "wali", "sab", "baaki", "baki", "gaya", "gayi", "likho",
    "pehle", "tha", "bolo", "batao", "ghar"
)

internal val ROMAN_TELUGU_WORDS: Set<String> = setOf(
    "chupinchu", "choopinchu", "cheyyi", "cheyandi", "ivvu", "ee", "roju", "iroju", "enni", "avunu", "kaadu",
    "vaddu", "ledu", "venakki", "vetuku", "ela", "eppudu", "sare", "malli", "cheppu", "ayipoyindi", "namodu",
    "vellu", "repu", "pettu", "matladu", "cheyali", "unnayi", "teruvu", "chey"
)
