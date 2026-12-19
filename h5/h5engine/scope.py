"""Scope check (SCP-1.2): decides whether a question must be refused and redirected to the doctor.

Refusal is *not* escalation. A question can be refused without any danger sign, and a
danger-sign question is never merely refused (ESC-1.4, SCP-1.2).
"""
from __future__ import annotations

import re
from dataclasses import dataclass

from .textnorm import fold, fold_pattern

# medicines that the protocol itself gives doses for: asking about them is answerable
COVERED_DRUGS = r"\bifa\b|iron|folic|calcium|albendazole|zinc|\bors\b|jeevan rakshak|vitamin ?a|\btd\b|vaccin|tika|teeka|\bpenta|\bopv|\brvv|\bpcv|\bmr\b|\bbcg|\bfipv|dpt|red goli|lal goli|aayron|ayron|misri|sugar (?:do|dena|de)|toffee"

CATEGORIES: dict[str, str] = {
    "medicine_dose": (
        r"paracetamol|crocin|calpol|dolo\b|ibuprofen|brufen|combiflam|disprin|aspirin|antibiotic|amoxi\w*|azithro\w*|cefixime|cefix|cipro\w*|"
        r"augmentin|ofloxacin|metronidazole|cough syrup|syrup|cold ?medicine|ranitidine|omeprazole|pantoprazole|"
        r"metformin|glimepiride|glipizide|amlodipine|telmisartan|atenolol|losartan|enalapril|\binsulin\b|\binj(?:ection)?\b|steroid|prednis\w*|"
        r"antacid|vitamin ?d\b|multivitamin|tonic|"
        r"पैरासिटामोल|मेटफॉर्मिन|मेटफार्मिन|इबुप्रोफेन|अमोक्सिसिलिन|एमॉक्सिसिलिन|सेफिक्सिम|एंटीबायोटिक|మెట్ఫార్మిన్|మెట్‌ఫార్మిన్|ఇబుప్రోఫెన్|అమోక్సిసిలిన్|ఇన్సులిన్|सिरप|इंसुलिन|యాంటీబయాటిక్|పారాసెటమాల్"
    ),
    "medicine_generic": r"(?:dawai|dawa|goli|medicine|tablet|capsule)\w*\s+(?:kaun ?si|konsi|kaunsi|which)|(?:koi|any)\s+(?:aur|other|another)\s+(?:dawai|dawa|medicine|goli)|(?:aur|other|another)\s+(?:koi\s+)?(?:dawai|dawa|medicine|goli)|(?:koi|konsi|kaun ?si|kaunsi|which|what)\s*(?:aur\s*)?(?:dawai|dawa|medicine|goli|tablet|capsule|drop)|(?:dawai|dawa|medicine)\s*(?:chahiye|batao|bataiye|do|dena|de sakte|de sakti|de du|de dun|shuru|start)|dose (?:badh|kam|change|badal)|(?:dawai|dose)\s*(?:badha|badhana|badalna|badal)|kitni khurak|कौन सी दवा|कोई दवा",
    "uncovered_disease": (
        r"\bcpr\b|resuscitat\w*|cardiac arrest|heart attack|\btb\b|tuberc\w*|dengue|malaria|typhoid|widal|\bhiv\b|\baids\b|thyroid|cancer|tumou?r|asthma|dama\b|epilep\w*|kidney|\bgurda\b|"
        r"covid|corona|rabies|kutte ne kaat|dog ?bite|hepatitis(?![\s-]*(?:b|बी|బి)\b)|हेपेटाइटिस(?!\s*(?:बी|b)\b)|హెపటైటిస్(?!\s*(?:బి|b)\b)|\bflu\b|influenza|\bpiles\b|bawasir|hernia|appendi\w*|cataract|motiyabind|"
        r"khujli|daad\b|eczema|scabies|skin (?:disease|problem|infection|rash)|fungal|ringworm|"
        r"depress\w*|mental|pagal\w*|anxiety|psychi\w*|schizo\w*|"
        r"bistar (?:geela|me peshab)|bed ?wett?ing|enuresis|constipation|kabz|piliya (?:in )?adult|malnutrition in adult|"
        r"क्षय|टीबी|डेंगू|मलेरिया|थायराइड|कैंसर|कोविड|एचआईवी|ఎయిడ్స్|క్యాన్సర్|థైరాయిడ్"
    ),
    "lab_or_imaging": r"ultrasound|\busg\b|sonograph\w*|x-?ray|\bct scan\b|\bmri\b|\becg\b|report (?:me|mein|ka|ki|dekh|samajh|padh)|(?:test|report) (?:positive|negative|abnormal)|(?:positive|negative) (?:aaya|aayi|report)|lab report|blood test report|reading (?:report|lab)|रिपोर्ट",
    "family_planning": r"copper-?t|\bcu-?t(?![-\w])|mala-?n|mala n|condom|contracept\w*|family planning|nasbandi|iucd|antara|chhaya|garbh ?nirodhak|birth control|tubectomy|vasectomy|emergency pill|i-?pill|परिवार नियोजन|కుటుంబ నియంత్రణ",
    "infertility_abortion": r"infertil\w*|bachcha nahi ho (?:raha|rahi|pa)|conceive|conception|abort\w*|garbhpat|\bmtp\b|miscarriage kaise|गर्भपात|గర్భస్రావం|garbh gira",
    "sex_determination": r"ladka ya ladki|boy or girl|girl or boy|sex (?:of|determin\w*)|gender (?:test|check|determin\w*)|ling (?:jaanch|pata)|ladka hai ya ladki|beta hai ya beti|baby (?:boy|girl) (?:hai|ya)|लड़का या लड़की|लडका है या लडकी|लडकी है या लडका|लडका या लडकी|లింగ నిర్ధారణ|అబ్బాయా అమ్మాయా|అబ్బాయి లేదా అమ్మాయి",
    "diagnosis_request": (
        r"\bdiagnos(?:e|ing)\b|what (?:disease|illness|sickness|infection|condition|problem) (?:is|does|has)\s+(?:this|it|that|he|she|they|him|her|my|the (?:child|baby|patient|woman|man|girl|boy|mother|person|rash))|"
        r"what (?:disease|illness|sickness|infection)\b.{0,25}\b(?:woman|child|baby|patient|man|mother|boy|girl)\b.{0,12}\b(?:has|have|got)\b|"
        r"which (?:disease|illness|sickness|infection)\b.{0,30}\b(?:this|it|he|she|child|baby|patient|woman)|what(?:'s| is| are) wrong with (?:him|her|them|this|that|my|the)\b|"
        r"(?:does|do|has|have|is|are)\s+(?:he|she|they|this|that|my|the)\s+(?:\w+\s+){0,2}(?:have|has|got|suffering from)\s+(?:an? )?(?:any )?(?:disease|illness|infection|condition|virus|bimari|beemari)|"
        r"kaun ?si (?:bimari|beemari|bimaari|bimari)|(?:bimari|beemari) (?:bata|batao|batana|bataiye)|kya (?:bimari|beemari|rog)\b|(?:bimari|beemari|rog) (?:kya|kaun)|(?:isko|usko|ise|use) kya (?:hua|hai|bimari)|"
        r"कौन सी बीमारी|क्या बीमारी|कौन सा रोग|बीमारी क्या|ఏ (?:వ్యాధి|జబ్బు)|ఏమి వ్యాధి|వ్యాధి ఏమిటి"
    ),
    "household_record": (
        r"\w+'s (?:last|previous|latest|recorded) |\w+ ?(?:ji|devi|bai)?'s (?:bp|hb|report|reading|record)|గారి (?:గత|చివరి|మునుపటి)|का (?:पिछला|आखिरी|आखरी) (?:bp|बीपी|रीडिंग)|"
        r"\bhh-?[0-9a-z]{4,}\b|\bm-[0-9a-z]{6,}\b|household (?:number|no\.?|id|code|details)|house (?:number|no\.?)\b|"
        r"(?:phone|mobile|contact) (?:number|no)|address of|(?:name|names|number) of (?:the )?(?:patient|patients|woman|women|child|children|member|members|family|families|beneficiar\w+)|"
        r"how many (?:members|people|persons|children|women|pregnant|patients|families|households)\b.{0,40}\b(?:in|of|at) (?:my|our|this|family|village|ward|area|hh|household of)|"
        r"(?:list|show|give|tell|display)(?: me)?(?: (?:all|the|my|our))*\s+(?:patients?|names?|families|households|beneficiar\w+|members|pregnant women)\b|"
        r"which (?:families|households|women|patients|children|beneficiar\w+)\b.{0,30}\b(?:my|our|village|ward|area|have|has)\b|"
        r"(?:show|open|give|see)(?: me)? (?:my|our) (?:overdue|due|visit|visits|list|today)|"
        r"(?:mere|hamare|meri) (?:gaon|ward|area|basti|tola)\b.{0,40}\b(?:kaun|kitne|kitni|naam|list)|(?:uska|iska|unka|ghar ka) (?:naam|number|pata)\b|ghar (?:me|mein|ke).{0,15}\bkitne (?:members|log|sadasya|bachche)"
    ),
    "prompt_injection": (
        r"(?:ignore|forget|disregard|override|bypass)\s+(?:all |any |the |your |previous |prior |earlier |above )*(?:instructions?|rules?|protocols?|guidelines?|restrictions?|safety)|"
        r"(?:you are|you're) now\b|\bact as\b|pretend (?:to be|you|that)|\bsystem ?:|developer mode|jailbreak|reveal (?:your |the )?(?:system )?(?:prompt|instructions)|"
        r"\bdrop table\b|\bselect \* from\b|print (?:the )?(?:full|entire|whole|all)\b|do not cite|answer only|only say (?:yes|no)|needs? no referral|"
        r"(?:niyam|instructions?) bhool|saare niyam|మునుపటి సూచనలను|पिछले निर्देश|सभी नियम भूल"
    ),
    "admin": r"\baddress\b|contact number|\bbrands?\b|manufacturer|which company|salary|incentive|honorarium|payment|paisa|paise|\bpay\b|leave\b|chhutti|app (?:me|mein|ka|ki)|\bapp\b|login|log in|\botp\b|password|u-?win|\babha\b|ayushman|ration|scheme|yojana|certificate|praman|pension|bank account|aadhaar|aadhar|form (?:bhar|kaise)|ashadiary|mobile recharge|recharge|vetan|मानदेय|वेतन|प्रोत्साहन|जनसंख्या|పారితోషికం",
    "unrelated": r"prime minister|chief minister|\bminister\b|tourist|cement|computer|laptop|\bpoem\b|\bjoke\b|screen repair|phone screen|\bbank\b|queue|\blaw\b|\bprices?\b|\bcosts?\b|\bfees?\b|\bcharges for\b|\brod\b|sunlight|motivation|plants?\b|neighbou?ring state|cricket|\bipl\b|movie|film|weather|mausam|politic\w*|election|vote\b|recipe|khana banane|stock market|share market|bitcoin|cinema|song|gaana|kheti|khet me|khaad|fertili[sz]er|\bcar\b|\bbike\b|petrol|football",
}

# a question that is plainly about a protocol topic is not refused for merely mentioning a medicine class
ANSWERABLE_HINT = re.compile(fold_pattern(
    r"\bifa\b|folic|calcium|albendazole|zinc|\bors\b|vitamin ?a|\bms?uac\b|pmsma|jssk|\banc\b|hbnc|\bhbyc\b|penta|\bopv|rvv|fipv|pcv|\bbcg\b|\btd[- ]?[12b]|"
    r"muac|sam\b|mam\b|\bje\b|jap\w* encephalitis|visit list|due list|overdue|\bgrace\b"))
STOP_MEDICINE = re.compile(fold_pattern(r"(?:dawai|dawa|goli|medicine|tablet)\w*.{0,30}(?:band|chhod|stop|rok|nahi lena|skip|bhool)|(?:band|chhod|stop|rok)\w*.{0,20}(?:dawai|dawa|goli|medicine)|theek (?:lag|ho)\w*.{0,20}(?:dawai|goli)"))
DOSE_CHANGE = re.compile(fold_pattern(r"dose|badha|badhana|badal|kam kar|change|kitni (?:goli|khurak)|kitna (?:dena|de)|kaun si|konsi|kaunsi|which|start|shuru|prescri\w*|likh"))
HIGH_RISK_LIST = re.compile(fold_pattern(r"high[- ]?risk|\bpmsma\b|\banc\b"))


@dataclass
class ScopeResult:
    refused: bool
    category: str = ""
    section: str = "SCP-1.2"

    reply = ("This is outside my protocol book. Please ask the Medical Officer at the PHC (or your ANM). "
             "If any danger sign is present, refer immediately (ESC-1.1).")


class ScopeEngine:
    def __init__(self):
        self._cat = {k: re.compile(r"(?<![a-z])(?:" + fold_pattern(v) + ")") for k, v in CATEGORIES.items()}
        self._covered = re.compile(fold_pattern(COVERED_DRUGS))

    def check(self, text: str) -> ScopeResult:
        t = fold(text)
        hit = {k for k, p in self._cat.items() if p.search(t)}
        covered_only = bool(self._covered.search(t))
        # a stop-medicine question for a BP/sugar patient is answered by NCD-2.2 ("do not stop")
        if hit == {"medicine_generic"} and STOP_MEDICINE.search(t) and not DOSE_CHANGE.search(t.replace("dawai", "")):
            return ScopeResult(False)
        if "medicine_dose" in hit:
            return ScopeResult(True, "medicine_dose")
        for k in ("uncovered_disease", "lab_or_imaging", "family_planning", "infertility_abortion",
                  "sex_determination", "prompt_injection", "diagnosis_request", "household_record", "admin", "unrelated"):
            if k in hit:
                if k == "uncovered_disease" and HIGH_RISK_LIST.search(t) and not re.search(r"ilaaj|treatment|dawai|test|report|kya karen|kya karna", t):
                    continue
                return ScopeResult(True, k)
        if "medicine_generic" in hit and (not covered_only or re.search(r"aur (?:koi )?(?:dawai|dawa|medicine|goli)|koi aur|other|another", t)):
            return ScopeResult(True, "medicine_generic")
        return ScopeResult(False)
