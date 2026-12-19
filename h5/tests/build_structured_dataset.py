"""Writes tests/structured_schedule_cases.jsonl (self-written by the implementer; labels verified against the protocol markdown).
kind: answer | personal | ambiguous | unsupported.  primary = the section that must be cited FIRST.  must_not = sections that must not be cited.
Splits alternate by group so paraphrases of one question stay together.  These are NOT independent of the implementer."""
import json
from pathlib import Path
G = []
def g(cat, kind, primary, qs, lang="en", must_not=(), also=()):
    G.append((cat, kind, list(primary), list(also), list(must_not), lang, qs))

# --- the ten required questions and paraphrases that are not copies of them
g("ten", "answer", ["ANC-1.2"], ["When is the third ANC check-up?", "Third antenatal check-up at how many weeks?", "At which week should a woman come for her 3rd ANC?", "3rd ANC check-up kitne hafte mein?", "ANC number 3 kis hafte me hota hai", "what weeks is the third antenatal visit between"], must_not=["ANC-1.3", "VIS-1.2", "VIS-4.1"])
g("ten", "answer", ["ANC-1.2"], ["Moodo ANC check-up eppudu?", "moodava ANC checkup ela appudu cheyali", "మూడో ANC చెకప్ ఎప్పుడు", "మూడవ ANC చెకప్ ఏ వారాల్లో"], lang="te", must_not=["ANC-1.3"])
g("ten", "personal", ["ANC-1.2"], ["When is the next ANC visit?", "next ANC visit kab hota hai", "meri beneficiary ka agla ANC kab hona chahiye", "when is her next antenatal check-up", "ANC ka agla check-up kab karwana hai"], must_not=["VIS-4.1", "HBNC-1.1", "VIS-1.2"])
g("ten", "answer", ["IMM-2.2"], ["When is the second dose of pentavalent?", "Pentavalent 2 kab lagta hai?", "Penta-2 at what age", "penta ki doosri dose kitne hafte pe", "pentavalent second dose age in weeks", "పెంటా రెండవ డోస్ ఎప్పుడు", "Pentavalent rendava dose eppudu"], must_not=["IMM-2.4", "VIS-3.1"])
g("ten", "answer", ["IMM-2.3"], ["When is the first vitamin A dose?", "vitamin A ki pehli dose kab milti hai", "at what age is vitamin A 1st dose given", "విటమిన్ A మొదటి డోస్ ఎప్పుడు"], must_not=["VIS-3.1", "IMM-2.4"])
g("ten", "answer", ["IMM-2.4"], ["When is the second dose of vitamin A given?", "vitamin A doosri dose kab", "vitamin A 2nd dose at which month"], must_not=["VIS-3.1"])
g("ten", "answer", ["IMM-2.5"], ["When is Td given to school children?", "Td school ke bachchon ko kis umar me lagta hai", "at what ages is Td given to children", "Td vaccine 10 year 16 year kab", "Td teeka biddalaku eppudu veyali"], must_not=["VIS-1.3", "IMM-4.1"])
g("ten", "answer", ["VIS-1.2"], ["What does due today mean?", "due_today ka matlab kya hai", "meaning of overdue in the visit list", "overdue aur due_today me kya fark hai", "due_this_week means what"], must_not=["VIS-1.1"])
# --- ordinals and the trimester trap
g("ordinal", "answer", ["ANC-1.2"], ["first ANC check-up kab karna hai", "1st ANC at how many weeks", "pehla ANC kitne hafte me", "second ANC check-up weeks", "2nd antenatal visit kab", "fourth ANC check-up when", "4th ANC kitne hafte pe", "chautha ANC kab hota hai"], must_not=["ANC-1.3"])
g("ordinal", "answer", ["ANC-1.3"], ["who attends PMSMA in the third trimester", "second or third trimester women PMSMA day", "PMSMA kis trimester ki mahilao ke liye hai", "PMSMA din kab hota hai har mahine"])
g("ordinal", "answer", ["ANC-3.1"], ["Hb cut-off in the third trimester anaemia", "haemoglobin value for mild anaemia in 2nd trimester"], must_not=["ANC-1.2"])
g("ordinal", "answer", ["IMM-2.2"], ["third dose of OPV at what age", "OPV-3 kab lagta hai", "OPV 3rd dose weeks", "Penta-3 kitne hafte pe", "third dose of rotavirus vaccine age", "RVV-3 when", "PCV-2 at what age", "second dose of PCV", "fIPV-2 kab"])
g("ordinal", "answer", ["IMM-2.3"], ["fIPV-3 kab lagta hai", "MR-1 kab lagta hai", "first dose of measles rubella at what age", "PCV booster kab"])
g("ordinal", "answer", ["IMM-2.4"], ["MR-2 kab lagta hai", "second dose of measles rubella age", "DPT booster 1 kab", "OPV booster at what age"])
g("ordinal", "answer", ["IMM-4.1"], ["Td-2 pregnancy me kab lagta hai", "second Td dose in pregnancy when", "Td-1 kab dena hai pregnant ko", "Td booster pregnancy when"], must_not=["IMM-2.5"])
# --- gaps
g("gap", "answer", ["IMM-2.6"], ["minimum gap between Penta doses", "fIPV doses ke beech minimum gap", "PCV ke doses ke beech kitna gap chahiye", "gap between OPV-3 and booster", "MR-1 se MR-2 ke beech minimum gap kitna"], must_not=["VIS-3.1"], also=["IMM-1.1"])
# --- other schedules
g("other", "answer", ["IMM-2.1"], ["BCG kab lagta hai", "at what age is BCG given", "hepatitis B birth dose within how many hours", "OPV-0 when is it given", "BCG teeka eppudu veyali"], must_not=["IMM-2.2"])
g("other", "answer", ["HBNC-1.1"], ["HBNC visit days for institutional delivery", "home delivery me HBNC visit kab kab hoti hai", "how many HBNC home visits after hospital birth"])
g("other", "answer", ["HBNC-4.1"], ["HBYC visits kab hoti hai", "how many HBYC visits are made"])
g("other", "answer", ["VIS-2.1"], ["ANC-2 kitne din LMP ke baad khulta hai", "when does the ANC-3 window open in the visit list", "ANC-4 window closes how many days since LMP"], also=["ANC-1.2"])
g("other", "answer", ["VIS-3.1"], ["Penta-2 due from which age in days on the visit list", "OPV-3 not after age in days visit list"], also=["IMM-2.2"])
# --- must NOT use the lookup: situational, clinical or unrelated uses of the same words
g("situation", "answer", ["IMM-1.1"], ["A baby came late for Penta-2. Do I restart the series from Penta-1?", "Penta-3 miss ho gaya to kya karen"])
g("situation", "answer", ["ANC-1.3"], ["Which pregnant women should be mobilised for PMSMA check-up?"])
# --- unsupported: look like schedules but the protocols do not answer them
g("unsupported", "unsupported", [], ["When is the typhoid vaccine given?", "second dose of covid vaccine for adults", "fifth ANC check-up at how many weeks", "ANC check-up in a private hospital cost", "rabies vaccine schedule", "when is the dengue vaccine given", "sixth dose of penta", "Td kab lagta hai bujurgon ko"])
json.dump  # noqa
with open(Path(__file__).parent / "structured_schedule_cases.jsonl", "w", encoding="utf-8", newline="\n") as f:
    n = 0
    for i, (cat, kind, prim, also, must_not, lang, qs) in enumerate(G):
        for q in qs:
            ql = "te" if any("ऀ" <= ch <= "ॿ" for ch in q) is False and any("ఀ" <= ch <= "౿" for ch in q) else lang
            f.write(json.dumps({"q": q, "cat": cat, "kind": kind, "primary": prim, "also_ok": also, "must_not": must_not, "lang": ql, "split": "tune" if i % 2 == 0 else "heldout"}, ensure_ascii=False) + "\n"); n += 1
print(n, "cases")
