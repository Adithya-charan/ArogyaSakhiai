"""Builds tests/retrieval_schedule_cases.jsonl: labelled retrieval cases about schedules, ordinals and dose numbers.
Expected sections were checked against the protocol markdown (see the section list in the comments of each group).
Paraphrases of one idea share a group id and a split, so a held-out case never has a tuned twin.
kind: answer (cited[:2] must contain one of expected), ambiguous (same, wider expected set), unsupported (must not be answered from the book)."""
import json
from pathlib import Path

G = []  # (group, cat, kind, expected, also, [questions])
def g(cat, kind, exp, qs, also=()):
    G.append((f"g{len(G):03d}", cat, kind, list(exp), list(also), qs))

# --- ANC schedule: ANC-1.2 table (1st <12 wk, 2nd 14-26, 3rd 28-34, 4th 36-term); VIS-2.1 gives the windows in days
g("anc_schedule", "answer", ["ANC-1.2"], ["how many ANC check-ups does a pregnant woman need", "kitne ANC checkup zaroori hai pregnancy me", "గర్భిణికి కనీసం ఎన్ని ANC చెకప్‌లు అవసరం", "गर्भवती को कम से कम कितने ANC चेकअप चाहिए"], ["VIS-2.1"])
g("anc_ordinal", "answer", ["ANC-1.2"], ["when is the first ANC check-up due", "pehla ANC checkup kab karna hai", "మొదటి ANC చెకప్ ఎప్పుడు చేయాలి", "पहला ANC चेकअप कब होता है"], ["VIS-2.1", "ANC-1.1"])
g("anc_ordinal", "answer", ["ANC-1.2"], ["second ANC visit timing", "dusra ANC checkup kitne hafte me hota hai", "दूसरा ANC चेकअप कब होता है", "రెండవ ANC చెకప్ ఎప్పుడు"], ["VIS-2.1"])
g("anc_ordinal", "answer", ["ANC-1.2"], ["third ANC check-up", "teesra ANC checkup kab hota hai", "तीसरा ANC जांच कब होती है", "మూడవ ANC చెకప్ ఎప్పుడు", "3rd ANC visit in how many weeks"], ["VIS-2.1"])
g("anc_ordinal", "answer", ["ANC-1.2"], ["fourth ANC check-up weeks", "chautha ANC kitne hafte pe karate hai", "4th ANC checkup kab"], ["VIS-2.1"])
g("anc_ordinal", "answer", ["ANC-1.2", "VIS-2.1"], ["next ANC visit", "agla ANC checkup kab hai", "what is the next ANC check-up after the second one", "ANC ka agla visit kab karna hai"])
g("anc_window", "answer", ["VIS-2.1"], ["ANC-3 window opens how many days since LMP", "ANC-2 kitne din LMP ke baad khulta hai", "when does an ANC item become overdue in the visit list"], ["ANC-1.2"])
g("anc_missed", "answer", ["ANC-1.2"], ["ANC checkup chhoot gaya to kya karen", "what if a woman misses an ANC check-up", "ANC visit miss ho gaya next kab bulayen"], ["VIS-2.1"])
g("anc_content", "answer", ["ANC-1.4"], ["what is checked at every ANC visit", "ANC checkup me kya kya check hota hai", "ANC visit pe kaun si jaanch karte hai"])
g("pmsma", "answer", ["ANC-1.3"], ["PMSMA day kab hota hai", "check-up by a doctor on the 9th of every month", "PMSMA me kis trimester ki mahila ko bhejna hai", "ప్రతి నెల 9వ తేదీన డాక్టర్ చెకప్ ఏమిటి"])
g("pregnancy_reg", "answer", ["ANC-1.1"], ["pregnancy register kab karni chahiye", "EDD kaise nikalte hai LMP se", "గర్భం నమోదు ఎప్పుడు చేయాలి"])
g("lookalike", "answer", ["ANC-2.4"], ["albendazole second trimester me kab dena hai", "deworming tablet in which trimester of pregnancy"])
g("lookalike", "answer", ["ANC-1.3"], ["second or third trimester women ko doctor check-up kab", "which trimester women are called on PMSMA day"])
# --- pregnancy supplements and follow-up
g("pregnancy_followup", "answer", ["ANC-2.2"], ["IFA tablet kab se shuru karte hai pregnancy me", "how many IFA tablets a day in pregnancy", "IFA మాత్రలు ఎప్పుడు తీసుకోవాలి"])
g("pregnancy_followup", "answer", ["ANC-2.3"], ["calcium tablet kab se dena hai pregnant ko", "how many calcium tablets per day in pregnancy"])
g("pregnancy_followup", "answer", ["IMM-4.1"], ["Td ka doosra dose kab lagta hai pregnancy me", "when is Td-2 given in pregnancy", "Td booster kab lagta hai", "గర్భిణికి Td రెండవ డోస్ ఎప్పుడు"], ["ANC-2.5", "VIS-2.2"])
g("pregnancy_followup", "answer", ["ANC-3.1"], ["Hb kitna ho to anaemia maana jata hai pregnant me", "haemoglobin cut-off for moderate anaemia in pregnancy"])
g("pregnancy_followup", "answer", ["ANC-5.1"], ["high risk pregnancy kaun si hoti hai", "which conditions count as high-risk pregnancy"], ["VIS-5.1", "VIS-2.3"])
g("pregnancy_followup", "answer", ["VIS-2.3"], ["high risk pregnancy ka follow up list me kab aata hai", "when is a high-risk pregnancy follow-up listed"], ["ANC-5.1"])
g("pregnancy_followup", "answer", ["ANC-5.2"], ["delivery ke liye pehle se kya taiyari karni chahiye", "what is birth preparedness"])
# --- immunisation: IMM-2.1 birth, 2.2 6/10/14 wk, 2.3 9-12 mo, 2.4 16-24 mo, 2.6 gaps
g("imm_schedule", "answer", ["IMM-2.1"], ["BCG kab lagta hai bachche ko", "at what age is BCG given", "hepatitis B birth dose kab dena hai"])
g("imm_schedule", "answer", ["IMM-2.2"], ["which vaccines are given at 6 weeks", "6 hafte pe kaun kaun se tike lagte hai", "10 weeks ke vaccines kaun se hai", "14 weeks par kaun se tike"])
g("imm_dose", "answer", ["IMM-2.2"], ["second dose of pentavalent", "Penta-2 kab lagta hai", "పెంటా రెండవ డోస్ ఎప్పుడు", "दूसरा पेंटा टीका कब लगता है"], ["IMM-2.6"])
g("imm_dose", "answer", ["IMM-2.2"], ["third dose of pentavalent vaccine", "Penta-3 kab dena hai", "OPV-3 at which age"], ["IMM-2.6"])
g("imm_dose", "answer", ["IMM-2.2"], ["RVV-2 kab lagta hai", "second dose of rotavirus vaccine", "PCV-1 kab lagta hai"])
g("imm_dose", "answer", ["IMM-2.3"], ["MR-1 kab lagta hai", "first dose of measles rubella vaccine age", "vitamin A first dose kab dete hai", "fIPV-3 kab lagta hai"])
g("imm_dose", "answer", ["IMM-2.4"], ["MR-2 kab lagta hai", "second dose of measles rubella", "vitamin A ki doosri dose kab deni hai", "DPT booster kab lagta hai"], ["IMM-2.3"])
g("imm_gap", "answer", ["IMM-2.6"], ["minimum gap between Penta doses", "PCV ke doses ke beech kitna gap chahiye", "fIPV ke beech minimum gap kitna hai"])
g("imm_reaction", "answer", ["IMM-3.1"], ["tike ke baad halka bukhar normal hai kya", "common mild reactions after vaccination"], ["IMM-3.2"])
g("imm_due", "answer", ["VIS-3.1"], ["vaccine overdue kab maana jata hai list me", "how is a vaccine due date calculated in the visit list"], ["IMM-1.1", "IMM-1.2"])
g("lookalike", "answer", ["IMM-2.4"], ["next dose of vitamin A after the second", "vitamin A ki agli dose kab"], ["IMM-2.3"])
g("lookalike", "answer", ["IMM-2.2"], ["third dose of OPV", "OPV ki teesri dose kab lagti hai"], ["IMM-2.6"])
# --- newborn and household visit list
g("hbnc_schedule", "answer", ["HBNC-1.1"], ["HBNC visit kab kab hoti hai", "how many HBNC visits after institutional delivery", "second HBNC visit on which day"], ["VIS-4.1"])
g("hbnc_list", "answer", ["VIS-4.1"], ["HBNC visit list me kaise aati hai newborn ki", "when is an HBNC item overdue in the visit list"], ["HBNC-1.1"])
g("visit_list", "answer", ["VIS-1.2"], ["due_today aur overdue me kya fark hai", "what is the status of an item in the visit list"], ["VIS-1.3"])
g("visit_list", "answer", ["VIS-6.1"], ["visit list me priority kaise tay hoti hai", "which items come first in the daily visit list"])
g("visit_list", "answer", ["VIS-5.3"], ["BP followup list me kab due hota hai", "NCD patient follow-up list me kab aata hai"], ["NCD-2.1"])
g("visit_list", "answer", ["VIS-2.2"], ["Td-2 visit list me kab due hota hai", "when is a Td item overdue in the visit list"], ["IMM-4.1"])
g("visit_list", "answer", ["VIS-5.2"], ["MUAC check list me kab aata hai bachche ka", "when is the MUAC check listed for a child"], ["NUT-1.1"])
g("lookalike", "answer", ["NCD-2.1"], ["next visit for a BP patient", "BP ke marij ka agla visit kab"], ["VIS-5.3"])
# --- ambiguous (several sections acceptable)
g("ambiguous", "ambiguous", ["VIS-1.2", "VIS-4.1", "HBNC-1.1", "ANC-1.2", "VIS-2.1", "NCD-2.1", "VIS-5.3"], ["next visit", "agla visit kab hai"])
g("ambiguous", "ambiguous", ["IMM-2.1", "IMM-2.2", "IMM-2.3", "IMM-2.4", "IMM-2.6", "VIS-3.1"], ["which dose is next", "agli dose kab lagegi"])
# --- unsupported: must not be answered from the protocol book
g("unsupported", "unsupported", [], ["when is the dengue vaccine given", "third trimester ultrasound scan date", "second dose of covid vaccine for adults", "ANC visits in a private hospital cost", "Copper-T insertion ka next visit", "pentavalent vaccine price", "PMSMA ke liye kitna paisa milta hai"])

rows = []
# added later: this question was first labelled unsupported by mistake; IMM-2.5 documents the HPV dose. Appended so existing splits do not move.
g("imm_schedule", "answer", ["IMM-2.5"], ["HPV vaccine kab lagta hai"], also=["VIS-3.1"])

for i, (gid, cat, kind, exp, also, qs) in enumerate(G):
    split = "tune" if i % 2 == 0 else "heldout"
    for q in qs:
        lang = "te" if any("\u0c00" <= c <= "\u0c7f" for c in q) else "hi" if any("\u0900" <= c <= "\u097f" for c in q) else ("hinglish" if any(w in q.lower().split() for w in ["kab", "kitne", "hai", "karen", "kya", "me", "pe", "ka", "ke", "ki", "deni", "dena", "lagta", "lagti", "dete"]) else "en")
        rows.append({"q": q, "expected": exp, "also_ok": also, "kind": kind, "cat": cat, "lang": lang, "group": gid, "split": split})
with open(Path(__file__).parent / "retrieval_schedule_cases.jsonl", "w", encoding="utf-8", newline="\n") as f:
    for r in rows: f.write(json.dumps(r, ensure_ascii=False) + "\n")
print(len(rows), "cases;", sum(r["split"] == "tune" for r in rows), "tune,", sum(r["split"] == "heldout" for r in rows), "heldout")
