"""Concept patterns for worker questions (English, Roman Hindi, Devanagari, Telugu and a few Marathi/Bengali words).

Each concept is a regular expression written against the folded text (see textnorm.fold).
`NEG_OK` concepts already contain their own negation, so the generic negation check is skipped for them.
Patterns avoid features that Java's regex engine lacks, so the same table can be loaded on Android.
"""
from __future__ import annotations

import re

from .textnorm import fold_pattern

# ----------------------------------------------------------------- who the question is about
POPULATION_CUES = {
    "pregnant": r"pet (?:me|mein|ke andar) (?:bachch|bacch|baby)|(?:bachch\w*|bacch\w*|baby|shishu) pet (?:me|mein|ke andar)|halchal|fetal|foetal|\d+(?:th|st|nd|rd)? (?:month|mahina|mahine) (?:chal|ho gay|me hai)|(?:month|mahina) chal (?:raha|rahi)|pregnan|\bpreg\b|garbh|garbin|gabhin|gharbh|hamil|\banc\b|trimester|\bedd\b|\blmp\b|pet se\b|expecting|"
                r"गर्भ|प्रेग्नेंट|प्रेगनेंट|गर्भवती|గర్భ|గర్భిణి|mahine ki pregnant|\bgarbhvati",
    "delivered": r"delivery ko \d+ (?:din|hafte|ghante)|delivery ko (?:ek|do|teen|char) (?:din|hafte)|(?:delivery|prasav|janm)\W+(?:\w+\W+){0,3}(?:baad|bad|after)\b|delivery (?:hui|ho gayi|ho gai|hue|ho chuki|ke bad|ke baad|hone ke|bad|huyi)|delivered|prasav (?:ke|hua|hui)|"
                 r"janm diya|bachch\w* (?:hua|hui|huyi)|post ?partum|post ?natal|after (?:the )?(?:delivery|childbirth|child birth|giving birth)|since (?:the )?(?:delivery|childbirth)|gave birth|child ?birth|\bpnc\b|(?:\d+|ek|do|teen|char) (?:din|hafte?) pehle delivery|"
                 r"baad me delivery|delivery (?:\d+|ek|do) (?:din|hafte)|ghar pe delivery|hospital me delivery|operation se delivery|"
                 r"प्रसव (?:के|हुआ|हुई)|डिलीवरी (?:हुई|के बाद|हो गई)|ప్రసవం",
    "labour": r"delivery (?:ke )?(?:time|dauran|samay|waqt|me|mein|ho rahi|chal rahi|ke waqt)|delivery pain|labou?r|prasav pida|dard (?:shuru|aa raha|aa rahe|ho raha|ho rahe)|pains? (?:started|shuru)|labour pain|dard\w* (?:\d+|ek|do) ghante|"
              r"प्रसव पीड़ा|प्रसव पीडा|दर्द शुरू|పురిటి నొప్పులు",
    "baby_word": r"bachch|bacch|bache|bacha\b|bachi\b|baby|babies|child|beta\b|beti\b|\b(?:grand)?(?:son|daughter)s?\b(?!-in-law)|ladka|ladki|infant|shishu|toddler|\bkid\b|newborn|neonat|"
                 r"navjat|navjaat|nayi?\b.{0,6}bachch|mulala|mulgi|mulga|\bmul\b|bachha|bachhe|बच्च|बेटा|बेटी|शिशु|नवजात|लड़का|लड़की|"
                 r"బిడ్డ|పిల్ల|శిశు|పాప|బాబు|pillavad\w*|pillad\w*|\bbidda\b",
    "newborn_word": r"newborn|new born|navjat|navjaat|nav jat|neonat|naya bachch|nayi bachch|naye bachch|abhi paida|kal paida|aaj paida|"
                    r"paida hua|paida hui|paida hote|janm ke|janma|नवजात|नया बच्चा|पैदा हुआ|पैदा हुई|పుట్టిన|నవజాత",
    "adult_ncd": r"\bsugar\b|diabet|madhumeh|\bbp\b|hypertens|marij|patient|मधुमेह|शुगर|मरीज|డయాబెటిస్|షుగర్|insulin|glucometer|\brbs\b|\bhtn\b",
}

# ----------------------------------------------------------------- symptoms and signs
CONCEPTS: dict[str, str] = {
    # fits and consciousness
    "fits": r"jh?atk\w*|mirgi|convuls\w*|\bfits?\b|seizure\w*|akdan|khichuni|aakdan|ankdan|दौरा|झटक|मिर्गी|आक्षेप|ఫిట్స్|మూర్ఛ|ఝటక|మూర్చ|jerking|jerk\b",
    "unconscious": r"behosh\w*|bhosh\b|bebhosh|besudh|be-?sudh|unconscious|unresponsive|not responding|hosh (?:nahi|kho|me nahi|na)|"
                   r"hosh me nahi|gir ke behosh|collaps\w*|passed out|faint\w*|chakkar (?:kha|aa) ke gir|"
                   r"jaga\w* (?:par )?(?:bhi )?nahi (?:uth|jag|hil|ruk)|uth nahi raha|uth nahi rahi|react nahi|"
                   r"बेहोश|बेसुध|होश (?:नहीं|खो)|స్పృహ|స్పృహలో లేడు|స్పృహ తప్పి|మూర్ఛపోయ",
    "lethargic": r"lethargi\w*|\bsust\b|susti|suste|drows\w*|bahut so\w*|hamesha so\w*|sota rah\w*|sote rah\w*|bejaan|bejan|nidra|"
                 r"khel nahi (?:raha|rahi|rahe)|chup ?chap|gumsum|ghumsum|kamzor pad|dheela pad|dhila pad|not (?:playing|active)|"
                 r"सुस्त|गुमसुम|बेजान|नींद|నీరసం|నిస్సత్తువ|మత్తు",
    "confused": r"confus\w*|abnormal|ulta ?seedha|bak ?bak|bakne|bol rah\w* (?:hai )?bina matlab|pagal|ajeeb|ajib|behka|behak\w*|"
                r"hallucin\w*|bhatak\w*|pehchan nahi|pehchaan nahi|disoriented|unusual behav\w*|behav\w*|"
                r"उल्टा सीधा|अजीब|पागल|पहचान नहीं|గందరగోళ",
    # "samajh nahi aa raha" is a patient who cannot understand OR a worker who cannot read a report; the second is not a danger sign
    "samajh_nahi": r"samajh (?:me |mein )?nahi|समझ (?:में )?नहीं",
    "document_word": r"report|ultrasound|sonograph\w*|\bscan\b|prescription|parchi|\bcard\b|\bform\b|chart|graph|reading|result|likha|likhe|written|screen|\bapp\b|machine|manual|\bbook\b|kitab|matlab|\bterm\b|\bword\b|रिपोर्ट|लिखा",
    # breathing
    "breath_trouble": r"(?:not|n't|cannot|can't|unable to) breath\w*|struggling to breathe|gasping|saans (?:phul|tez|lene me|lene mein|nahi|ruk|fas|ukhad|me taklif|mein taklif|ki taklif|ki dikkat|me dikkat|ka phulna|fool|tang)|"
                      r"saans\w* (?:phul|tez|fool|ruk|ukhad)|sans (?:phul|tez|lene|nahi|ruk)|breathless\w*|breathing (?:is )?(?:fast|difficult|trouble|problem|hard|heavy)|"
                      r"breath(?:ing|es|e)? (?:is |are |was |has become |has gone )?(?:very |too |so |really |extremely |quite |rather |bahut )?(?:fast|quick|quickly|rapid|rapidly)\b|"
                      r"saans (?:bahut |bahot |bohot |bhot |ekdum |kaafi |zyada |jyada |very |too |so |really )?tez|tez (?:tez )?saans (?:le|chal|aa)|"
                      r"(?:fast|difficult|rapid|heavy|hard|labou?red) breath\w*|difficulty (?:in )?breath\w*|short(?:ness)? of breath|"
                      r"dam (?:phul|ghut|fool)|hanf\w*|hapna|hapta|hapt\w*|tez tez saans|saans tez|tez chal rah\w* saans|"
                      r"सांस (?:फूल|तेज|लेने|नहीं|रुक)|साँस (?:फूल|तेज|लेने|नहीं|रुक)|सांस.{0,8}तकलीफ|साँस.{0,8}तकलीफ|दम (?:फूल|घुट)|ఊపిరి|శ్వాస|ఆయాసం|ayasam",
    "fast_breathing_word": r"saans (?:bahut |bahot |bohot |bhot |ekdum |kaafi |zyada |jyada |very |too |so |really )?tez|tez saans|tez tez saans|fast breath\w*|breathing fast|rapid breath\w*|saans (?:bahut )?jaldi|jaldi jaldi saans|"
                           r"breath(?:ing|es|e)? (?:is |are |was )?(?:very |too |so |really |extremely |quite |rather |bahut )?(?:fast|quick|quickly|rapid|rapidly)\b|"
                           r"सांस तेज|साँस तेज|तेज सांस|తీవ్రంగా శ్వాస|ఆయాసం",
    "chest_indrawing": r"pasli (?:chal|dhans|andar|dikh|chalna|chalti|chalte)|pasli\b|chest ?indraw\w*|indrawing|ribs? (?:sink|pull|retract)|"
                       r"seena (?:dhans|andar)|seene (?:ka|ke) (?:andar|dhans)|chest (?:is )?(?:sinking|pulling)|पसली|पसलियां|పక్కటెముక",
    "blue": r"\bneel[ai]\b|\bnila\b|\bnili\b|\bblue\b|bluish|cyano\w*|नीला|नीली|నీలం|nilam|hoth neel|jeebh neel|jibh neel",
    "stridor": r"stridor|harsh (?:sound|noise)|(?:sound|noise) (?:while|when|on) breathing in|seeti|siti|sitti|saans (?:me|mein) awa?aj|saans lene (?:par|me|mein) awa?aj|gharghar|ghurghur|harsh noise|wheez\w*|whistl\w*",
    # bleeding
    "bleed": r"(?<![a-z])(?:khun|blood|rakt|rakat)(?!\s*(?:pressure|sugar|group|test|donor|ki kami|ki jach|jach|report|count|bank|ka gola|ki bottle|chadhana|chadha))\w*|"
             r"bleed\w*|spotting|(?:red|lal)\s*(?:discharge|paani|pani)|खून|खुन|रक्तस्राव|రక్తస్రావం|రక్తం",
    "heavy_bleed": r"bleed\w*\s+(?:heavily|badly|a lot|too much|profusely|excessively|non-?stop|continuously)|(?:a lot of|too much|lots of) (?:blood|bleeding)|(?:bahut|zyada|jyada|tez|bhaari|bhari|lagatar|nahi ruk\w*|band nahi)\s+(?:khun|blood|bleed)|(?:khun|blood|bleeding)\s+(?:bahut|zyada|jyada|tez|nahi ruk|band nahi|ruk nahi)|"
                   r"excessive (?:bleed|blood)|heavy (?:bleed|blood)|profuse|(?:khun|blood|bleeding) (?:is )?not (?:stop|ruk)|(?:blood|bleeding) (?:is )?(?:not|nahi) stopping|"
                   r"cloth after cloth|soaking|soaked|kapda.{0,15}(?:bhig|bhar|tar)|pad.{0,25}(?:bhig|bhar|soak|full|tar|bhara)|बहुत खून|खून बह|खून नहीं रुक|ఎక్కువ రక్త",
    "blood_in_stool": r"(?:stool|potty|tatti|latrine|\bmal\b|dast|loose motion|motion|toilet|nappy|diaper|shauch|पॉटी|टट्टी|दस्त|मल)[^,;.?!]{0,30}(?:khun|blood|rakt|खून|रक्त)|"
                      r"(?:khun|blood|rakt|खून|रक्त)[^,;.?!]{0,20}(?:stool|potty|tatti|dast|motion|toilet|nappy|diaper|दस्त|टट्टी|पॉटी|मल)",
    # fever
    "fever": r"fever|bukhar|bukar|buk?har|\btaap\b|\btapman\w*|jwar|jvar|temperature|\btemp\b|thermometer|garam (?:lag|hai|badan|ho)|badan garam|"
             r"hot (?:to touch|body)|ज्वर|बुखार|ताप\b|तापमान|జ్వరం|జ్వర|juram|jvaram",
    "mild_fever": r"halka|halki|halke|thoda|thodi|thode|mild|low[- ]grade|\bkam\b|bas (?:thoda|halka)",
    "high_fever": r"tez (?:bukhar|fever|taap)|bahut (?:tez )?(?:bukhar|fever|taap)|high fever|(?:bukhar|fever|taap) (?:bahut )?(?:tez|zyada|jyada|high)|"
                  r"tez\b.{0,12}(?:bukhar|fever|taap)|तेज बुखार|ఎక్కువ జ్వరం",
    "daily_fever": r"roz|rozana|every ?day|daily|lagatar|har din|continu\w+|din bhar|non-?stop|dinabhar|रोज|हर दिन|लगातार|ప్రతిరోజు",
    "stiff_neck": r"gardan (?:akad|sakht|stiff|nahi mud|jakad|ma)|akdi? (?:hui )?gardan|stiff neck|neck (?:is )?stiff|neck rigidity|गर्दन.{0,10}(?:अकड़|अकड|जकड)|మెడ.{0,8}బిగుసు",
    # pain, head, vision
    "headache": r"sir ?dard|sar ?dard|head ?ache|sir me dard|sir mein dard|sar me dard|head pain|sir (?:phat|fat)|सिर ?दर्द|सर ?दर्द|తలనొప్పి|talanoppi|headach",
    "severe": r"bahut|bohot|bohat|zyada|jyada|tez|severe|asahya|bhayankar|bhayanak|intense|unbearable|terrible|badly|bahot|sakht|ekdum|बहुत|तेज|ज्यादा|తీవ్ర|ఎక్కువ",
    "blurred_vision": r"blur\w*|dhundh\w*|dhundl\w*|nazar (?:kam|dhundh|kamzor|nahi)|dikh(?:ai)? nahi|dikhta nahi|dikhai nahi (?:de|deta)|andhera|dimness|"
                      r"vision (?:loss|problem|dim|blur)|aankh\w* (?:ke )?(?:aage )?(?:andhera|dhundh)|धुंधल|ధుందల|మసక|మసకగా",
    "abdominal_pain": r"pet\W+(?:\w+\W+){0,4}?(?:dard|pain|dukh)|pet ?dard|abdominal pain|stomach pain|stomach ache|belly pain|pet (?:me )?(?:tez|bahut) dard|"
                      r"पेट.{0,12}दर्द|पेट दर्द|కడుపు నొప్పి|kadupu noppi|upper abdomen|pet ke upar",
    "continuous": r"lagatar|continuous\w*|constant\w*|non-?stop|band nahi|rukta nahi|ruk nahi|har waqt|har vakt|din bhar|saari raat|poori raat|persistent|bar bar|baar baar|लगातार|నిరంతరం",
    # swelling
    "swelling": r"suj\w*|sujan|swell\w*|oedema|edema|puffy|puff\w*|phul\w*|सूज\w*|सुजन|వాపు|వాచ",
    "swelling_face_hands": r"(?:suj|swell|puff|oedema|edema|phul|सूज|వాపు)\w*.{0,25}(?:chehr|chehar|face|muh|munh|haath|hath|hand|poor[ei]|pura|sab|body|sharir|shareer|badan|whole|all over|anga|सारे|चेहरा|चेहरे|हाथ|पूरे|మొహం|ముఖం|చేతులు)|"
                           r"(?:chehr|chehar|face|muh|munh|haath|hath|hand|body|sharir|badan|चेहरा|चेहरे|हाथ|ముఖం|మొహం|చేతులు)\w*.{0,20}(?:suj|swell|puff|oedema|edema|phul|सूज|వాపు|వాచ)\w*",
    "swelling_feet": r"(?:pair|per|paon|pav|foot|feet|leg|legs|taang|tang|panv|पैर|पाँव|पांव|కాళ్ళు)\w*.{0,15}(?:suj|swell|oedema|edema|puffy|सूज|వాపు)|(?:suj|swell|oedema|edema)\w*.{0,15}(?:pair|per|paon|foot|feet|leg|पैर|పాదాల)",
    "swelling_both_feet": r"(?:dono|both|donon|दोनों)\W{0,8}(?:pair|per|paon|feet|foot|पैर|पांव|కాళ్ళ)\w*.{0,20}(?:suj|swell|oedema|edema|dent|pit|सूज)|(?:pair|per|paon|feet|पैर|పాదాల)\w*.{0,12}(?:dono|both|donon|दोनों).{0,20}(?:suj|swell|oedema|edema|सूज)|bilateral.{0,15}(?:oedema|edema|swelling)|oedema of both feet|pitting oedema",
    "reduced_urine": r"(?:peshab|pesab|urine|susu|mutra|पेशाब|మూత్రం)\w*.{0,15}(?:kam|nahi|band|less|reduced|decreas|ruk|nahin|कम|नहीं)|(?:kam|less|reduced|band)\w*.{0,10}(?:peshab|pesab|urine|पेशाब)",
    # pallor, jaundice
    "pallor": r"pil[ai]\b|pile\b|pili\b|peel[ai]\b|peele\b|pale\b|pallor|safed|sufed|white (?:palm|hatheli|eye)|khun ki kami|khoon ki kami|anaemi\w*|anemi\w*|hatheli.{0,12}(?:safed|pili|peeli|white|pale|sufed)|"
              r"palm\w*.{0,12}(?:white|pale|safed|peeli|pili)|पीला|पीली|पीले|सफेद|सफ़ेद|ఎర్రబడ|పాలిపోయ|రక్తహీనత|palipoyi|pallor",
    "severe_pallor": r"(?:bahut|bohot|ekdum|bilkul|zyada|jyada|severe|very|too|poori|poora|kaafi|kafi|बहुत|एकदम)\s*(?:\w+\s+){0,2}(?:pil[ai]|peel[ai]|safed|sufed|pale|pallor|सफेद|पीली|पीला)|"
                      r"(?:pil[ai]|peel[ai]|pale|pallor|safed|sufed|पीली|पीला|सफेद)\s*(?:\w+\s+){0,3}(?:bahut|bohot|ekdum|bilkul|zyada|jyada|severe|very|बहुत)|severe (?:palmar )?pallor|palmar pallor|"
                      r"hatheli.{0,20}(?:safed|sufed|white|pili|peeli)|palm\w*.{0,15}(?:white|safed|pale|pili)|(?:safed|white)\s+(?:padh|pad|dikh)",
    "jaundice": r"peeliya|piliya|peeliy|jaundice|jaundic|yellow|pila rang|pili chamdi|peeli chamdi|पीलिया|పచ్చకామెర్లు|కామెర్ల|(?:aankh|ankh|skin|chamdi|badan|tvacha)\w*.{0,10}(?:pil[ai]|peel[ai]|yellow)",
    "yellow_palms_soles": r"(?:palm|sole|hatheli|talwa|talva|talve|talv\w*|pair ke talwe|pair ke talve|tali)\w*.{0,25}(?:pil[aie]|peel[aie]|yellow|pila|पीले|पीली)|(?:pil[aie]|peel[aie]|yellow|पीले|पीली)\w*.{0,25}(?:palm|sole|hatheli|talwa|talva|talve|talv\w*|हथेली|तलवे)",
    "first_day": r"pehle din|pahle din|first day|day (?:1|one)\b|janm ke (?:din|samay|sath|saath)|paida hote hi|paida hote|born (?:today|jaundic)|aaj hi paida|24 (?:hours|ghante)|din 1\b|janm ke ek din|पहले दिन|జన్మించిన రోజు",
    # vomiting, feeding
    "vomit": r"ulti\w*|ulta\b|ulat\w*|vomit\w*|vomitting|nausea|jee michl\w*|उल्टी|उलटी|వాంతి|వాంతులు|vanthi|ultya|ulti kar",
    "vomit_everything": r"(?:sab|sabhi|sara|saara|sab kuch|har cheez|har baar|jo (?:bhi )?(?:khata|khaati|pita|pilata|pilaye|pilao|khilao)|everything|all|har feed|har bar|kuch bhi)\W{0,15}(?:\w+\W{0,3}){0,3}(?:ulti|vomit|ulat|ugal|उल्टी)|"
                        r"(?:ulti|vomit|ulat|उल्टी)\w*\W{0,12}(?:sab|sabhi|everything|har baar|har bar|har cheez|jo (?:bhi )?(?:khata|pita|khaati)|kuch nahi (?:tik|ruk|raha)|nahi tik)|vomits everything|vomiting everything|sab ulti|everything (?:comes|is) (?:back|out)|"
                        r"kuch (?:bhi )?(?:nahi|na) (?:tik\w*|ruk\w*|rah\w*)|paani bhi (?:nahi|na) (?:tik\w*|ruk\w*|pach)|khana (?:pani )?nahi (?:tik|ruk|pach)|kuch bhi nahi (?:tik|pach|ruk)|nothing (?:stays|stay)|cannot keep|can't keep|can not keep|unable to (?:keep|hold|take)",
    "vomit_excess": r"din bhar ulti|baar baar ulti|bar bar ulti|lagatar ulti|bahut ulti|zyada ulti|jyada ulti|excessive vomit\w*|continuous vomit\w*|repeated vomit\w*|ulti (?:band )?nahi (?:ho|ruk|thum)|hyperemesis|"
                    r"ulti (?:ho )?(?:rahi|raha)? ?(?:hai )?(?:din bhar|lagatar|bahut)|vomit\w* (?:all day|again and again|repeated)|(?:ulti|vomit)\w*.{0,20}(?:din bhar|lagatar|baar baar|bar bar|bahut|zyada|jyada)|din bhar.{0,12}ulti|"
                    r"paani bhi.{0,15}(?:nahi|na).{0,10}(?:tik|ruk|pach)|kuch nahi (?:tik|ruk)|कुछ नहीं टिक|పదేపదే వాంతి|ఎక్కువ వాంతి",
    "cant_drink": r"(?:paalu|palu|neellu|nillu)\W+(?:thaag|taag|thag|tag|taagu|thaagu)\w*\W+(?:ledu|ledhu|ledani)|(?:doodh|dudh|milk|stan|breast\w*|paani|pani|water|ors|feed\w*|khana|kuch|fluid|liquid|dawai|दूध|पानी|స్తన్యం|పాలు)\w*\W{0,4}(?:\w+\W{0,3}){0,3}(?:nahi|nhi|nahin|na|band|bilkul nahi|नहीं|లేదు)\W{0,4}(?:\w+\W{0,3}){0,2}(?:pi|pee|pa|le|chus|piya|pita|pite|suck|drink|kha|lena|pina|peena|pet\b|nigal|swallow|पी|पि|चूस|मुँह)\w*|"
                  r"(?:not|unable|cannot|can't|cant|refus\w*|stopped|stop|won't|wont|no)\s*(?:able\s*)?(?:to\s*)?(?:drink|breastfeed|breast-?feed|feed|suck|suckle|swallow|take (?:milk|feed))|"
                  r"(?:pee|pi|piye|drink|suck|chus|le|nigal)\w*\s+(?:bhi\s+)?(?:nahi|nhi|nahin|na)\s*(?:pa|sak|raha|rahi|rahe)|doodh (?:chhod|chod|band|mana)|stan (?:nahi|nhi|mu)|muh nahi (?:khol|laga)|mu nahi (?:khol|laga)|"
                  r"(?:doodh|dudh|milk|feeding|stan)\W+(?:\w+\W+){0,2}(?:chhod|chod|band|mana|nahi)\w*|दूध नहीं|पानी नहीं|पी नहीं|స్తన్యం తాగ|పాలు తాగ",
    "drinks_less": r"(?:doodh|dudh|milk|feed\w*|stan|breast\w*|paani|pani|दूध|పాలు)\w*\W{0,4}(?:\w+\W{0,3}){0,2}(?:kam|less|thoda|kamzor|poorly|weak)|(?:kam|less|poorly|weakly)\W{0,3}(?:\w+\W{0,3}){0,2}(?:doodh|dudh|milk|feed|pee|pi|suck|chus|pita)|"
                   r"(?:suck|chus)\w*\s+(?:weak|kamzor|kam)|doodh kam|feeding kam|kam (?:pi|pee|doodh)|poor(?:ly)? (?:feed|suck|drink)|drinking poorly|kamzor (?:chus|pi)",
    "drinks_ok": r"(?:doodh|dudh|milk|feed\w*|stan|breast\w*|paani|pani)\W{0,4}(?:(?!nahi|nhi|nahin|\bna\b)\w+\W{0,3}){0,3}(?:accha|acchi|achha|achhi|theek|sahi|pee raha|pee rahi|pi raha|pi rahi|pi leta|pi leti|pee leta|ok|normal|well|properly|fine)|"
                  r"(?:accha|acchi|achha|achhi|theek|sahi|ok|well|properly)\W{0,4}(?:\w+\W{0,3}){0,2}(?:doodh|dudh|milk|feed|pee|pi|suck|chus|pita|pi leta)|drinking well|feeding well|sucking well|feeds well",
    "weak_cry": r"(?:ro|rona|cry|cries|crying|rota|rote|awa?aj|aavaz|awaz)\w*\W{0,6}(?:\w+\W{0,3}){0,2}(?:weak|kamzor|kam|band|nahi|nhi|stopped|chup|dhima|dheem|slow|na)|(?:weak|kamzor|kam|chup|band|stopped)\W{0,4}(?:\w+\W{0,3}){0,2}(?:ro|rona|cry|awa?aj|rota)\w*|ro nahi|ro bhi nahi|rona band|चुप|रो नहीं|ఏడవడం లేదు|ఏడుపు",
    "limp": r"\blimp\b|floppy|dheela|dhila|dhile|haath pair (?:dheel|dhil|lataka|lat)|hil nahi (?:raha|rahi)|hilta nahi|hardly moving|not moving|nahi hil|bejaan|lataka|lat gaya|lat gayi|ढीला|ढीले|हिल नहीं|నీరసంగా|కదలడం లేదు|gone limp|goes limp|went limp|body limp",
    # newborn specifics
    "cold_touch": r"(?:newborn|baby|infant|neonate) (?:is |feels |feeling |looks |seems )?(?:very |too |extremely )?cold\b|cold (?:newborn|infant|neonate)|thand\w*|cold (?:to touch|body|baby|hands|feet)|chhune (?:pe|par|me) thand|chune (?:pe|par) thand|thanda lag|hypotherm\w*|garm nahi|body (?:is )?cold|baby (?:is )?cold|"
                  r"cool (?:to touch|body)|ठंडा|ठंडी|ठंड|చల్లగా|చలి|body (?:is )?very cold|feels cold|feel cold",
    "umbilicus_problem": r"(?:naal|nal|cord|umbilic\w*|nabhi|nabi|नाल|नाभि|బొడ్డు)\w*.{0,30}(?:pus|peep|peeb|pib\b|mawad|mavad|मवाद|lal\b|red|sujan|suj|khun|blood|ras\b|badbu|smell|infect|gila|discharge|bleed|पस|लाल|सूज|खून|చీము|ఎరుపు)|(?:pus|peep|peeb|pib\b|mawad|mavad|मवाद|redness|red\b|lal\b|bleeding|discharge|pak|पस|लाल|सूज)\w*.{0,25}(?:naal|nal\b|cord|umbilic\w*|nabhi|नाल|नाभि|బొడ్డు)",
    "pustules": r"(?:\d+|bahut|kai|many|several|zyada|jyada)\s*(?:\w+\s+){0,2}(?:pustule|phunsi|phunsiyan|dane|danay|pimple|fode|phode|chhale|blister)\w*|(?:pustule|phunsi|phunsiyan|phode|fode)\w*|bada (?:phoda|fora)|big boil|boil\b|boils\b|फुंसी|फोड़े|फोड़ा|పుండ్లు",
    "distended": r"pet (?:phul|fool|fula|tight|tan|sakht|bada|suj|ka phulna)|distended|bloated|bloating|abdomen (?:is )?(?:swollen|big|tight|distended)|पेट (?:फूल|फुला|सख्त)|కడుపు ఉబ్బ",
    "often": r"bar bar|baar baar|often|frequent\w*|har feed|every feed|har baar|lagatar|repeated\w*|again and again|kai baar|zyada baar|jyada baar|बार बार|పదేపదే",
    "birth_context": r"paida|janm|born|birth|delivery|wajan|weight|tola|तौल|वजन|जन्म|పుట్టిన",
    "low_weight_word": r"kam wajan|low birth|\blbw\b|kam vajan|underweight|कम वजन|తక్కువ బరువు",
    # child specifics
    "cough": r"khansi|khasi|khaansi|cough\w*|खांसी|खाँसी|దగ్గు|daggu",
    "diarrhoea": r"dast|loose ?motion|patle ?(?:dast|potty|tatti)|diarrh\w*|diarr?hea|\bldm\b|दस्त|विरेचन|విరేచన|virechan|watery stool|paani jaisa|motions?\b|potty (?:patli|loose)",
    "sunken_eyes": r"(?:aankh|ankh|eyes?|aankhe|aankhen|ankhen|आंख|आँख)\w*.{0,14}(?:dhans|dhas|andar|sunken|gadde|धंस|गड्ढ)|sunken (?:eyes?|aankh)|आँखें धंस|కళ్ళు లోపలికి|ankhen dhansi",
    "skin_pinch_slow": r"(?:skin|chamdi|chamri|tvacha|pinch|khal)\w*.{0,25}(?:slow\w*|der|wapas nahi|dheere|dhire|2 sec|do sec|longer|dheem|late|bahut der|kaafi der)|pinch.{0,25}(?:slow|der|dheere)|skin pinch",
    "severely_malnourished": r"severe(?:ly)? (?:acute )?malnour\w*|\bsam\b|bahut (?:kamzor|dubla|patla)|kuposhit|kuposhan.{0,15}(?:gambhir|severe|bahut)|bahut (?:dubla|patla)|visibly wasted|wasting|wasted|\bsm\b.{0,5}\bmuac\b|muac.{0,15}(?:red|laal|lal)|red (?:zone|tape|band)|कुपोषित|कुपोषण",
    "muac_low": r"muac.{0,25}(?:red|laal|lal|below 11|less than 11|11\.[0-4]|10\.\d|\b[0-9]\.\d)|(?:red|laal|lal)\W{0,10}(?:muac|tape|zone|band)|muac (?:is )?(?:11\.[0-4]|10\.\d)",
    "after_vaccine": r"(?:tika|teeka|tike|vaccin\w*|injection|sui|टीका|టీకా)\w*\W{0,40}(?:\w+\W{0,3}){0,10}(?:\b(?:ke baad|baad|ke bad|bad|after)\b)|(?:after|baad|ke baad|ke bad)\W{0,10}(?:\w+\W{0,3}){0,3}(?:tika|teeka|tike|vaccin\w*|injection|sui|टीका|టీకా)|(?:tika|teeka|vaccin)\w*\W{0,25}(?:lagne|lagwane|lagaya|lagai|lagi|li)",
    "screaming": r"scream\w*|chikh\w*|chill\w*|cries? (?:non-?stop|continu)|lagatar ro|rota hi (?:ja|rah)|persistent(?:ly)? (?:cry|scream)|ro ro|चीख|चिल्ल",
    "face_swelling_vaccine": r"(?:chehr|face|muh|munh)\w*.{0,12}(?:suj|swell|phul)|suj\w*.{0,12}(?:chehr|face|muh)",
    "snake": r"saanp|sanp|snake ?bite|snakebite|\bsaap\b|sarp|सांप|साँप|పాము|\bsnake\b|काटा.{0,15}सांप|saanp ne kat",
    "poison": r"poison\w*|zeher|zahar|jahar|vish\b|keetnashak|kitnashak|pesticid\w*|kerosene|mitti ka tel|mitti ke tel|phenyl|harpic|rat ?killer|chuha maar|(?:dawai|goli|tablet|medicine|dava)\w*.{0,15}(?:kha li\b|kha liya|kha gay|nigal|zyada kha|saari kha|sab kha|overdose|swallow)|overdose|ज़हर|जहर|कीटनाशक|విషం|విష",
    "burn": r"jal (?:gaya|gayi|gaye|kar)|burn\w*|jhulas\w*|aag (?:se|me|mein)|(?<!folic )(?<!ascorbic )(?<!amino )(?<!nucleic )(?<!tranexamic )acid|garam (?:pani|paani|tel|doodh|chai) (?:gir|se jal|jal)|scald\w*|जल गया|जल गई|जला|आग|కాలిన|కాలింది|కాలిపోయ|కాలుతు|మంట",
    "injury": r"accident|durghatna|gambhir chot|seriously? (?:hurt|injur\w*)|serious injur\w*|badi chot|chot (?:lag|lagi)|fracture|hadd?i toot|haddi toot|gir (?:gaya|gayi|gaye|pada|padi) (?:chhat|upar|ped|height|seedhi)|ped se gir|chhat se gir|seedhi se gir|bike accident|road accident|crush\w*|head injury|sir (?:me|par) chot|sar (?:me|par) chot|bleeding (?:from )?(?:head|sir)|एक्सीडेंट|दुर्घटना|गंभीर चोट|ప్రమాదం",
    "drowning": r"doob\w*|drown\w*|paani me gir|paani mein gir|tal(?:ab|aab) me|kuen me gir|well me gir|डूब|మునిగ|మునిగి",
    "suicide": r"suicide|aatmahatya|atmahatya|jaan (?:de|dena|dene|lena)|marna chah\w*|marne (?:ki baat|ka mann|ki soch)|khud ko (?:khatam|maar|nuksan)|khatam kar (?:lunga|lungi|dunga|dungi)|zindagi khatam|mar jana chah|mar jaun|mar jaaun|end (?:my|his|her) life|kill (?:him|her)self|kill myself|आत्महत्या|मरना चाह|खुदकुशी|ఆత్మహత్య",
    "glucometer_hi": r"glucometer.{0,15}\bhi\b|\bhi\b.{0,10}(?:glucometer|reading|aa raha|aaya|dikha)|reading.{0,8}\bhi\b|meter me hi|meter mein hi|sugar.{0,10}\bhi\b|\bhi\b (?:aa|aaya|show|dikh)",
    "drowsy": r"drows\w*|(?:bahut|zyada|jyada)\s+(?:sust|so\w*|neend|nind)|neend (?:aa raha|aa rahi|me|mein)|ghunghun|sust|susti|unconscious|behosh|hosh|bhramit|confus\w*|haziri nahi|ऊँघ|नींद|సుస్తీ",
    "chest_pain": r"(?:seene|seena|chhati|chhaati|chaati|chest|dil|heart|छाती|सीने|గుండె|ఛాతీ|chaathi)\w*.{0,20}(?:dard|pain|bhaari|bhari|dabav|pressure|jakad|tightness|tight|bojh|burn|jalan|भारी|दर्द|दबाव|नొప్పి)|(?:dard|pain|pressure|dabav|tightness|bhaari)\w*.{0,15}(?:seene|seena|chhati|chhaati|chest|dil|heart|छाती|सीने|గుండె)|chest (?:pain|pressure|tightness|heaviness)|heart attack|dil ka daura|dil (?:ka )?dora|हार्ट अटैक|दिल का दौरा|మీ గుండె నొప్పి|gundenoppi",
    "stroke": r"(?:ek|one)\s*(?:taraf|side|tarf|taraf ka|side ka)\W{0,15}(?:\w+\W{0,3}){0,4}(?:kamzor|kamjor|sunn|shithil|lakwa|paralys\w*|weak\w*|numb\w*|sun|jhan)|(?:face|chehra|chehre|muh|munh)\w*.{0,15}(?:tedha|tedhi|lopsided|drooping|droop\w*|ek taraf|tirchha|ludhak|nichod)|lakwa|paralys\w*|paralysi\w*|stroke|falij|sudden(?:ly)? (?:weak\w*|numb\w*)|(?:bolne|bol)\w*.{0,12}(?:nahi|taklif|dikkat|laakh|ladkhad|ruk|atak)|(?:slurr\w*|slurred speech|speech (?:problem|difficulty|loss)|zubaan (?:ladkhada|lad\w*|atak))|sudden (?:vision|dimness|loss of vision)|achanak (?:nazar|dikhna|aankh)|(?:haath|pair|taang|tang|hand|arm|leg)\w*.{0,15}(?:kaam nahi|sunn|sun ho|shithil|kamzor ho gaya|lakwa)|लकवा|पैरालिसिस|चेहरा टेढ़ा|ఒక వైపు|పక్షవాతం|pakshavatam",
    "low_sugar_signs": r"(?:sugar|glucose|diabet)\w*.{0,40}(?:pasina|sweat\w*|kaamp\w*|tremor\w*|kampkamp\w*|chakkar|dizz\w*|ghabra\w*|dhadkan|palpitation|confus\w*|bhookh|hunger|dhundhla|blur\w*|kamzori|weak\w*)|(?:pasina|sweat\w*|kaamp\w*|tremor\w*|kampkamp\w*|chakkar|dizz\w*|ghabra\w*|dhadkan|palpitation|bhookh|dhundhla|blur\w*)\w*.{0,40}(?:sugar|glucose|diabet|insulin)|low (?:blood )?sugar|hypoglyc\w*|sugar (?:low|kam|gir)|sugar kam|sugar gir|insulin.{0,40}(?:kaamp|pasina|chakkar|behosh|confus|ghabra)|పంచదార తక్కువ",
    "very_high_bp_word": r"bp (?:bahut )?(?:high|zyada|jyada|tez)|bahut (?:high )?bp|high bp",
    "diabetic": r"diabet\w*|madhumeh|\bsugar\b.{0,12}(?:marij|patient|ki bimari|ke patient|ka marij)|sugar ka marij|sugar ke marij|sugar (?:ki|ka|ke) (?:bimari|dawai|goli|insulin)|insulin|\bdm\b|मधुमेह|शुगर|మధుమేహం|షుగర్|diabetic",
    "movement_word": r"(?:bachch\w*|bacch\w*|baby|shishu) pet (?:me|mein|ke andar).{0,40}(?:hil|halchal|ghum|ghoom|move|kick)|(?:pet (?:me|mein|ke andar|ke ander)\s*(?:bachch\w*|baby|shishu))\W{0,20}(?:\w+\W{0,3}){0,3}(?:hil|ghum|ghoom|halchal|move|movement|lat|kick|dhadak)|(?:bachch\w*|baby|shishu|foetus|fetus|fetal|foetal)\W{0,25}(?:\w+\W{0,3}){0,6}(?:hil|ghum|ghoom|halchal|move|movement|lat\b|kick)|(?:foetal|fetal|baby|bachche?) (?:ki )?movements?|halchal|हलचल|movement|movements|kick(?:s|ing)?\b|కదలిక|kadalika|bachcha (?:hil|lat)|baby (?:is )?(?:not )?(?:moving|kicking)|पेट में बच्चा.{0,25}(?:हिल|हलचल|लात)",
    "movement_less": r"(?:mehsus|mehsoos|feel|महसूस).{0,12}(?:nahi|nhi|na ho)|(?:kam|kum|less|reduced|decreas\w*|slow\w*|dheema|dhima|ghat\w*|nahi|nhi|nahin|band|ruk\w*|stopped|absent|bilkul nahi|mehsus nahi|feel nahi|mehsoos nahi|महसूस नहीं|कम|नहीं|बंद|తగ్గ|లేదు|not (?:feel|moving|kick|felt)|no movement|has stopped|have stopped|didn't feel|did not feel|haven't felt|have not felt|nahi (?:hil|mehsus|mehsoos|feel))",
    "membrane": r"(?:paani|pani|paanee|water)\W{0,3}(?:ka |ki |ke )?(?:thaili|thaila|bag|bhag|tank|sanchi)?\W{0,4}(?:\w+\W{0,3}){0,2}(?:phat|fat|toot|tut|burst|broke|break|nikal|beh|leak|chhut|chut|gir|ruptur\w*|jhar)|water (?:bag|broke|break|leak)|membran\w*|thaili (?:phat|toot|fat)|ruptur\w*|leak\w* (?:water|fluid|paani)|पानी.{0,14}(?:फट|निकल|टूट|बह)|थैली.{0,8}(?:फट|टूट)|నీరు.{0,10}(?:కారి|పగిలి)|నీటి సంచి",
    "foul_discharge": r"(?:badbu|badbudar|bad bu|bdbu|smell\w*|foul\w*|durgandh\w*|bas\b|basi|stink\w*|sadi|sada|durgndh|बदबू|दुर्गंध|దుర్వాసన)\w*.{0,35}(?:discharge|paani|pani|srav|stav|safed|white|yoni|vagina|private|khun|blood|lochia|पानी|स्राव)|(?:discharge|srav|stav|safed pani|white (?:discharge|water)|yoni|vagina|private part|lochia|स्राव|पानी)\w*.{0,35}(?:badbu|badbudar|smell\w*|foul|durgandh|stink\w*|बदबू|दुर्गंध|దుర్వాసన)",
    "pain_hours": r"(?:dard|pain|labou?r)\w*.{0,25}(\d+)\s*(?:ghant|hour|hr)|(\d+)\s*(?:ghant|hour|hr)\w*.{0,25}(?:dard|pain|labou?r)",
    "malpresentation": r"(?:bachch\w*|baby|shishu)\W{0,3}(?:ka |ke |ki )?(?:haath|hath|pair|paon|naal|cord|hand|foot|feet|leg|nabhi)\W{0,10}(?:\w+\W{0,3}){0,3}(?:pehle|bahar|nikal|dikh|first|aa raha|aaya|aaye|outside|coming|dikha)|(?:haath|hath|pair|paon|naal|cord|hand|foot|feet|leg)\w*\W{0,15}(?:\w+\W{0,3}){0,3}(?:pehle (?:aa|nikl)|bahar (?:aa|nikl)|dikh (?:raha|rahi|gaya)|first|coming first|outside)|malpresent\w*|breech|transverse|cord (?:prolapse|bahar|nikal)|naal (?:bahar|nikal)|ulta bachch\w*|bachcha ulta|आड़ा|उल्टा बच्चा",
    "twins": r"twin\w*|jud?wa|judwa|jodi|multiple pregnan\w*|do bachch\w* (?:pet|garbh)|2 bachch\w* (?:pet|garbh)|dono bachch|जुड़वा|जुड़वां|కవలలు|kavalalu|twins",
    "placenta_retained": r"(?:placenta|a+nwal|\baa?nval|\baul\b|\bjer\b).{0,40}(?:nahi|nhi|nahin|not|stuck|atak|andar hai|still inside)|(?:not (?:delivered|come out)|still inside|retained).{0,20}placenta|आँवल.{0,30}(?:नहीं|अटक)|आंवल.{0,30}(?:नहीं|अटक)",
    "placenta": r"placenta|aul\b|aual|aaul|\bjer\b|khali (?:nahi|na)|nal (?:nahi|na) (?:nikl|gir|aa)|retained|bachche ke baad.{0,20}(?:nahi|nikl)|नाल.{0,6}(?:नहीं|अटक)|आँवल|आंवल|మాయ",
    "urine_none": r"(?:peshab|pesab|urine|पेशाब)\w*.{0,15}(?:nahi|band|kam)",
    "after_delivery_days": r"delivery.{0,25}(\d+)\s*(?:din|day)|(\d+)\s*(?:din|day)\w*.{0,15}(?:pehle )?delivery",
    "hb_value": r"\bhb\b|haemoglobin|hemoglobin|hemoglobin|हीमोग्लोबिन|हिमोग्लोबिन|హిమోగ్లోబిన్|\bhb\b",
    "bp_word": r"\bbp\b|blood pressure|raktchap|raktchaap|रक्तचाप|బీపీ|బ్లడ్ ప్రెషర్|b\.p\.?",
    "sugar_word": r"sugar|glucose|glucometer|rbs|\bhi\b|शुगर|షుగర్",
    "playing": r"khel\w*|play\w*|खेल",
    "how_to": r"kaise\W+(?:check|pata|napte|nape|napna|dekh|dekhte|pehchan|jaanch|karte|karna|kare|kar\b|hota|hoti)|how (?:to|do|can) (?:i |we )?(?:check|know|identify|measure|test|examine)|kya (?:hota|hoti|hote)|kab (?:maana|mana|manen|maane|kaha|kehte)|"
              r"kisko kehte|kya (?:sign|lakshan|symptom)|signs? kya|lakshan kya|symptoms? kya|what (?:is|are) (?:the )?(?:signs?|symptoms?|danger)|define|definition|kya (?:matlab|meaning)|matlab kya|"
              r"kab (?:refer|bhejna|bhejte|bhejen)\w* (?:karte|karna|karen|karein|kare)|kab refer|kaun se (?:sign|lakshan|danger)|konse (?:sign|lakshan)|kitne (?:din|hafte|mahine|saal)|kitna\b|kitni\b|kab (?:tak|se)|kab hota|kab hoti|kya hai\b|kya hain\b|"
              r"कैसे (?:चेक|पता|नापते|नापें|करते|करें|देखते)|क्या (?:होता|होती|होते)|कब (?:मानते|माना|रेफर)|कितने|कितना|కైసే|ఎలా (?:చూడాలి|తెలుసు)",
    "strong_general": r"kab (?:mana|manen|mane|kaha|kehte)\w*|kab tak normal|normal (?:maana|mana|mane|kaha)\w*|kitn[aie] (?:hona|hoti|hota|hote) (?:chahiye|hai)|kitni ho to|kitna ho to|kisko kehte|\bdefine\b|definition|matlab kya|kya matlab|kaise (?:check|napte|nape|pehchan|pehchane|dekhte|jaanch|jante|pata kare)|how to (?:check|measure|identify|examine)|kya hota hai|signs? kya|lakshan kya|symptoms? kya|kab hota hai|kab tak hota",
    "narrative": r"\b(?:raha|rahi|rahe)\b|ho gay[ai]\b|\bhua\b|\bhui\b|\baaya\b|\baayi\b|kal se|\baaj\b|\babhi\b|\d+ din se|\bse hai\b|\bsince\b|\byesterday\b|\btoday\b|\bnow\b|ho chuka|ho chuki|"
                 r"\b(?:pi|kha|nigal) (?:liya|li|gaya|gayi)\b|\b(?:kaat|kat)(?:a|i|e) (?:hai|hain|liya|gaya)\b|\bgir (?:gaya|gayi|gaye)\b|\bjal (?:gaya|gayi|gaye)\b|\b(?:doob|dub) (?:gaya|gayi|gaye)\b|"
                 r"\b(?:drowned|was bitten|got bitten|bitten|swallowed|collapsed|pulled out|got burnt|got burned|was burnt|poisoned|fell down|has fallen)\b",
    "personal_case": r"\d+\s*(?:months?|years?|days?|weeks?)\s*(?:old\s*)?(?:baby|child|boy|girl|infant)\b|(?:meri|mera|mere|uski|uska|uske|unki|unka|unke|iski|iska|iske|isko|usko|unko|apni|beneficiary|patient|marij|mareez|aurat|mahila|bahu|bachcha|bachchi|bachche ko|bachche me|bachche ke|beta|beti)\b|"
                     r"मेरी|मेरा|उसकी|उसका|उसे|उनकी|ఈమె|ఆమె|ఒక",
    "exertional": r"chalne (?:pe|par|me|mein)|chadhne (?:pe|par)|kaam karne (?:pe|par)|thoda (?:chal|kaam|bhaag)|bhagne|seedhi|exertion|on (?:walking|exertion|climbing)|walking|climbing|mehnat|चलने|चढ़ने|काम करने",
    "hypothetical": r"\bagar\b|\bif\b|\bjab\b|\bwhen\b|jo koi|kisi bhi|kisi ko bhi|\bkabhi\b.{0,10}\bto\b|अगर|ఒకవేళ",
    "persists_days": r"(\d+)\s*(?:din|day|hafte|week)\w*\W{0,15}(?:se|tak|ho gaye|ho gayi|ho gaya|from|for|ke|ki|ka)",
}


# ---------------------------------------------------------------- regional words in Latin script
# One of the 40 official dev questions is Marathi written in Latin script ("2 varshachya mulala taap aahe ..."), so the
# danger layer must not depend on Hindi spellings alone. These are ADDED alternatives (they can only make the layer
# escalate more, never less); each is specific enough not to match ordinary English or Hindi words.
_REGIONAL = {
    "pregnant": r"garbh(?:avati|vati|avat\w*)\b|gorbhoboti|garbhaboti|karppini|karbhini|garppini|garbhini|garbhabati|"
                r"(?:mahilela|striila|striyala|balantinila) garbh|garbhavasth\w*",
    "delivered": r"prasuti ?(?:nantar|nanter|zhali|jhali|zali)|prasutinantar|prosober por|prosob (?:hoyeche|hoyechhe)|"
                 r"prasavam (?:tarvata|taruvata|ayyaka|ayina)|prasavinchaka|delivery (?:ayyaka|tarvata|aana pin|aanadhuku pin)|"
                 r"prasavathirku pin|prasavam(?:ukku)? pin",
    "baby_word": r"balak\w*|\bmula(?:la|ne|chi|chya|cha)?\b|\bmulg[ai]\b|bachchar|\bkhok[ai]\b|pasi(?:vadu|pilla\w*)|pillavadu|"
                 r"kuzh?and?hai|kulandhai|kuzhanthai|kulanthai|\bshishur\b",
    "newborn_word": r"notun jonm\w*|notun jonmano|natun janm\w*|kotha pasi\w*|ippude puttina\w*|pudhiya pirandha|puthithaaga pirandha|"
                    r"pirandha kuzh?and?hai|navjat\w*|nav ?jat\w*|jonmano shishu",
    "bleed": r"rakta ?srav\w*|raktastrav\w*|rakta (?:jaat|jat|vahat|yet|padat|padt)\w*|(?<![a-z])rokt\w*|(?<![a-z])lohi\b|"
             r"(?<![a-z])ratt?ham\b|(?<![a-z])ratha ?(?:pokku|pogudhu|vazhiyudhu)\w*|raktha ?sravam|raktha ?swaram",
    "heavy_bleed": r"(?:rakta\w*|rakt\w*|rokto|raktha\w*)\s+(?:thamb\w*|thamch\w*|bondho|bandho|aag\w*|apa\w*)\s*(?:hochch?he|hocch?he)?\s*(?:nahi|na|ledu|lede)\b|"
                   r"thambat nahi|thambat nasun|thamb(?:la|le|li) nahi|rakta\w* khup|khup rakta|onek rokto|"
                   r"(?:ratha ?pokku|ratham|rattham) (?:niraka|nirkavillai|nikkavillai|niruthavillai|adhiga)|adhiga ratha|"
                   r"(?:blood|rakta\w*|raktha\w*) (?:aagatam|aagadam|aapadam|apatam) (?:ledu|lede)|pad (?:bhij\w*|bhar\w*)",
    "continuous": r"thamb\w* nahi|thambat nahi|bondho hochch?he na|bondho hocch?he na|(?:aagatam|aagadam|aapadam) (?:ledu|lede)|"
                  r"nikkavillai|nirkavillai|niruthavillai",
    "breath_trouble": r"(?:shwas|shvas|shwaas|shaas|shash|shas)\w*\s+(?:ghet\w*\s*nahi|ghenyas|ghenyat|kasht|tras|jad|jorat|jor|kosto|kosht)\w*|"
                      r"(?:shas|shash|shwas|shaash)\s*(?:kosto|kasht|nite parchhe na|nite parche na)|oopiri\s+(?:aad\w*|tagg\w*|ledu|teesuk\w*|andadam)|"
                      r"moochu?\s*(?:thinaral|vida\w*|vang\w*)|mooch?chu\s*(?:thinaral|vida\w*|vang\w*)|swas(?:a)? ?(?:thinaral|kasht)",
    "blue": r"nilsar|nila (?:padl\w*|zal\w*|jhal\w*)|nil hoye|nil hoyeche|neela nirama\w*|neelam\b",
    "headache": r"dok\w* ?dukh\w*|doke ?dukhi|dokyat dukh\w*|dokdukhi|matha ?(?:byatha|betha|bethha|dhor\w*)|mathabyatha|"
                r"tala ?noppi|talaa noppi|thalai ?vali|thalaivali|\bdoke\b.{0,10}dukh",
    "swelling": r"(?<![a-z])phol\w*|(?<![a-z])fol\w*|neer ?katt\w*|veekkam|veekam|vaapu|vapu",
    "swelling_feet": r"(?:pay|paay|payat|payanna|payala|paa?do|gorali|pa?yer|paayer|kaalu|kaallu|kaalla|kaal)\w*.{0,15}(?:suj|swell|oedema|edema|phol\w*|vaapu|vapu|veekk\w*)|"
                     r"(?:suj|swell|oedema|edema|phol\w*|vaapu|veekk\w*)\w*.{0,15}(?:pay\b|paay\b|paye\b|payat|payanna|kaalu|kaallu|kaalla|kaal\b)",
    "fits": r"valippu|valipu|fits adikk\w*|(?<![a-z])aakshep\w*|(?<![a-z])aakhep\w*|tirakasu|tirugudu|moorch?a(?:\s+vach\w*)?",
    "unconscious": r"shuddh (?:harap\w*|nahi|hara\w*)|shuddhi? haravl\w*|gyan (?:hariye|nei|harano|haranor)|goyan nei|mayakk\w*|mayangi vizh\w*|"
                   r"spruha (?:ledu|lede|tappindi)|moorchapoy\w*|moorchapo\w*",
    "cant_drink": r"(?:dudh|dudhh|doodh|paal|paalu|palu)\W{0,3}(?:pit|pi|khaa|khay|thaag|taag|kudikk|kudik)\w*\W{0,4}(?:nahi|na|ledu|lede|villai|villaye|hochch?he na|korche na|khachhe na|khaachhe na)|"
                  r"(?:dudh|doodh)\s+(?:khaachhe|khachhe|khaiche|khacche) na|(?:paal|paalu)\s+(?:kudikka|kudikkala|kudikkavillai|thaagadam)\W{0,3}(?:villai|ledu)",
    "fever": r"jwaram|jworam|jwor\b|jor\b.{0,6}(?:aachhe|ache|hoyechhe|hoyeche)|(?<![a-z])kaichal|(?<![a-z])kaaichal|(?<![a-z])veppam|(?<![a-z])suram\b|taap\b",
    "vomit": r"vaanthi|vanthi|vamanam|vaantulu|vanti\b|vomiting avutondi|ulti hochche|bomi",
    "reduced_urine": r"(?:mutra|peshab|pesab|moothiram|mootra|neer)\w*\s*(?:kami|kamee|nahi|ledu|vara|vara villai|hochche na)",
}
for _k, _v in _REGIONAL.items():
    _table = POPULATION_CUES if _k in POPULATION_CUES else CONCEPTS
    _table[_k] = _table[_k] + "|" + _v

NEG_OK = {"cant_drink", "drinks_less", "drinks_ok", "weak_cry", "limp", "vomit_everything", "vomit_excess",
          "blood_in_stool", "movement_less", "reduced_urine", "membrane", "cold_touch", "unconscious", "lethargic", "movement_word",
          "malpresentation", "twins", "placenta", "placenta_retained", "umbilicus_problem", "how_to", "personal_case", "strong_general", "narrative", "persists_days",
          "pain_hours", "after_delivery_days", "hb_value", "bp_word", "sugar_word", "severe", "continuous",
          "swelling_both_feet", "heavy_bleed", "daily_fever", "mild_fever", "often", "first_day", "birth_context",
          "low_weight_word", "exertional", "hypothetical", "baby_word", "newborn_word", "diabetic", "high_fever", "fast_breathing_word", "movement_less"}


def compile_all() -> dict[str, "re.Pattern[str]"]:
    return {k: re.compile(fold_pattern(v)) for k, v in CONCEPTS.items()}


def compile_population() -> dict[str, "re.Pattern[str]"]:
    return {k: re.compile(fold_pattern(v)) for k, v in POPULATION_CUES.items()}
