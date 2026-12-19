"""Deterministic danger-sign rules, one or more per ESC leaf section.

Rule fields
  id       stable rule id written to the log when the rule fires
  section  the ESC leaf section that is cited
  pop      populations the rule applies to: P pregnant, D within 42 days of delivery, N newborn (0-60 days),
           I infant (2-11 months), C child (12-59 months), A anyone
  all      concepts that must all be present (negated mentions do not count)
  any      at least one of these concepts must be present (empty = no requirement)
  none     concepts that must be absent
  num      optional numeric test, see danger.NUMERIC
Rules are listed from most to least specific so the first hit gives the primary citation.
"""
from __future__ import annotations

R = lambda id, section, pop, all=(), any=(), none=(), num=None: dict(  # noqa: E731
    id=id, section=section, pop=list(pop), all=list(all), any=list(any), none=list(none), num=num)

RULES: list[dict] = [
    # ---------------------------------------------------------------- ESC-6 adults (checked for everyone)
    R("6.3-unconscious-diabetic", "ESC-6.3", "A", all=["diabetic", "unconscious"]),
    R("6.3-low-sugar-signs", "ESC-6.3", "A", any=["low_sugar_signs"]),
    R("6.1-chest-pain", "ESC-6.1", "A", any=["chest_pain"]),
    R("6.2-stroke-signs", "ESC-6.2", "A", any=["stroke"]),
    R("6.4-bp-180-110", "ESC-6.4", "A", num="bp_very_high"),

    # ---------------------------------------------------------------- ESC-2 pregnancy and labour
    R("2.1-bleeding-pregnancy", "ESC-2.1", "P", any=["bleed"], none=["blood_in_stool"]),
    R("2.2-fits-pregnancy", "ESC-2.2", "P", any=["fits", "unconscious"]),
    R("2.3-bp-pregnancy", "ESC-2.3", "P", num="bp_preg_high"),
    R("2.3-headache-blurring", "ESC-2.3", "P", all=["headache", "blurred_vision"]),
    R("2.3-severe-headache", "ESC-2.3", "P", all=["headache", "severe"]),
    R("2.3-blurred-vision", "ESC-2.3", "P", any=["blurred_vision"]),
    R("2.3-swelling-face-hands", "ESC-2.3", "P", any=["swelling_face_hands"]),
    R("2.3-reduced-urine-high-bp", "ESC-2.3", "P", all=["reduced_urine"], any=["swelling", "headache"]),
    R("2.4-fever-over-38", "ESC-2.4", "P", num="temp_over_38"),
    R("2.4-high-fever", "ESC-2.4", "P", all=["fever"], none=["mild_fever"], num="fever_no_low_reading"),
    R("2.5-hb-below-7", "ESC-2.5", "P", num="hb_below_7"),
    R("2.5-severe-pallor", "ESC-2.5", "P", any=["severe_pallor"]),
    R("2.5-pallor-breathless", "ESC-2.5", "P", all=["pallor", "breath_trouble"]),
    R("2.5-breathing", "ESC-2.5", "P", all=["breath_trouble"], none=["exertional"]),
    R("2.6-abdominal-pain", "ESC-2.6", "P", all=["abdominal_pain"], any=["severe", "continuous"]),
    R("2.6-vomiting", "ESC-2.6", "P", any=["vomit_excess", "vomit_everything"]),
    R("2.7-foetal-movement", "ESC-2.7", "P", all=["movement_word", "movement_less"]),
    R("2.8-water-bag", "ESC-2.8", "P", any=["membrane"]),
    R("2.8-long-labour", "ESC-2.8", "P", num="labour_over_12h"),
    R("2.8-malpresentation", "ESC-2.8", "P", any=["malpresentation"]),
    R("2.8-twins-in-labour", "ESC-2.8", "P", all=["twins", "labour"]),
    R("2.8-retained-placenta", "ESC-2.8", "P", any=["placenta"]),
    R("2.8-foul-discharge", "ESC-2.8", "P", any=["foul_discharge"]),
    R("2.8-retained-placenta-after-birth", "ESC-2.8", "PD", any=["placenta_retained"]),

    # ---------------------------------------------------------------- ESC-3 mother after delivery
    R("3.1-heavy-bleeding", "ESC-3.1", "D", any=["heavy_bleed"]),
    R("3.1-pad-soaked", "ESC-3.1", "D", num="pad_heavy"),
    R("3.1-bleeding-pad", "ESC-3.1", "D", all=["bleed"], any=["severe"], none=["blood_in_stool"]),
    R("3.2-fever-over-38", "ESC-3.2", "D", num="temp_over_38"),
    R("3.2-high-fever", "ESC-3.2", "D", all=["fever"], none=["mild_fever"], num="fever_no_low_reading"),
    R("3.2-foul-discharge-fever", "ESC-3.2", "D", all=["foul_discharge", "fever"]),
    R("3.3-fits", "ESC-3.3", "D", any=["fits", "unconscious", "confused"]),
    R("3.3-samajh-nahi", "ESC-3.3", "D", all=["samajh_nahi"], none=["document_word"]),
    R("3.3-headache-blurring", "ESC-3.3", "D", all=["headache"], any=["blurred_vision", "severe"]),
    R("3.4-breathing", "ESC-3.4", "D", all=["breath_trouble"], none=["exertional"]),
    R("3.4-pallor", "ESC-3.4", "D", any=["severe_pallor"]),
    R("3.4-abdominal-pain", "ESC-3.4", "D", all=["abdominal_pain"], any=["severe", "continuous"]),

    # ---------------------------------------------------------------- ESC-4 newborn and young infant
    R("4.1-fits", "ESC-4.1", "N", any=["fits"]),
    R("4.1-unconscious", "ESC-4.1", "N", any=["unconscious", "lethargic", "limp"]),
    R("4.1-feeding", "ESC-4.1", "N", any=["cant_drink", "drinks_less"], none=["drinks_ok"]),
    R("4.1-weak-cry", "ESC-4.1", "N", any=["weak_cry"]),
    R("4.2-fast-breathing", "ESC-4.2", "N", num="resp_ge_60"),
    R("4.2-chest-indrawing", "ESC-4.2", "N", any=["chest_indrawing", "breath_trouble", "blue"]),
    R("4.2-fast-breathing-word", "ESC-4.2", "N", any=["fast_breathing_word"]),
    R("4.3-fever", "ESC-4.3", "N", all=["fever"], none=["reassured_unaged"]),
    R("4.3-hot-reading", "ESC-4.3", "N", num="temp_newborn_hot"),
    R("4.3-cold", "ESC-4.3", "N", any=["cold_touch"]),
    R("4.3-cold-reading", "ESC-4.3", "N", num="temp_newborn_cold"),
    R("4.4-weight", "ESC-4.4", "N", num="weight_below_1_8"),
    R("4.4-umbilicus", "ESC-4.4", "N", any=["umbilicus_problem"]),
    R("4.4-pustules", "ESC-4.4", "N", any=["pustules"]),
    R("4.4-jaundice", "ESC-4.4", "N", all=["jaundice"], any=["first_day", "yellow_palms_soles"]),
    R("4.4-jaundice-late", "ESC-4.4", "N", num="newborn_jaundice_after_14d"),
    R("4.4-yellow-palms-soles", "ESC-4.4", "N", any=["yellow_palms_soles"]),
    R("4.4-distended", "ESC-4.4", "N", any=["distended"]),
    R("4.4-vomiting", "ESC-4.4", "N", all=["vomit", "often"]),
    R("4.4-blood-stool", "ESC-4.4", "N", any=["blood_in_stool"]),

    # ---------------------------------------------------------------- ESC-5 child 2 months to 5 years
    R("5.1-fits", "ESC-5.1", "IC", any=["fits"]),
    R("5.1-unconscious", "ESC-5.1", "IC", any=["unconscious", "lethargic"]),
    R("5.1-cannot-drink", "ESC-5.1", "IC", any=["cant_drink"], none=["drinks_ok"]),
    R("5.1-vomits-everything", "ESC-5.1", "IC", any=["vomit_everything"]),
    R("5.2-fast-breathing", "ESC-5.2", "I", num="resp_ge_50"),
    R("5.2-fast-breathing", "ESC-5.2", "C", num="resp_ge_40"),
    R("5.2-chest-indrawing", "ESC-5.2", "IC", any=["chest_indrawing", "stridor"]),
    R("5.2-breathing-difficulty", "ESC-5.2", "IC", any=["breath_trouble", "fast_breathing_word"]),
    R("5.3-severe-dehydration", "ESC-5.3", "IC", num="two_dehydration_signs"),
    R("5.3-blood-stool", "ESC-5.3", "IC", any=["blood_in_stool"]),
    R("5.3-persistent-diarrhoea", "ESC-5.3", "IC", num="diarrhoea_14d"),
    R("5.3-diarrhoea-malnourished", "ESC-5.3", "IC", all=["diarrhoea", "severely_malnourished"]),
    R("5.4-fever-danger-sign", "ESC-5.4", "IC", all=["fever"], any=["cant_drink", "vomit_everything", "fits", "lethargic", "unconscious", "stiff_neck"]),
    R("5.4-stiff-neck", "ESC-5.4", "IC", any=["stiff_neck"]),
    R("5.4-fever-over-7-days", "ESC-5.4", "IC", num="fever_over_7_days"),
    R("5.5-oedema-both-feet", "ESC-5.5", "IC", any=["swelling_both_feet"]),
    R("5.5-sam-complication", "ESC-5.5", "IC", all=["muac_low"], any=["cant_drink", "lethargic", "breath_trouble", "severe_pallor", "swelling_both_feet"]),
    R("5.5-infant-wasted", "ESC-5.5", "I", any=["severely_malnourished", "swelling"], num="infant_under_6m"),
    R("5.6-reaction-after-vaccine", "ESC-5.6", "IC", all=["after_vaccine"], any=["fits", "breath_trouble", "limp", "unconscious", "screaming", "face_swelling_vaccine"]),
    R("5.7-severe-pallor", "ESC-5.7", "IC", any=["severe_pallor"]),

    # ---------------------------------------------------------------- ESC-1.4 other emergencies (anyone)
    R("1.4-snakebite", "ESC-1.4", "A", any=["snake"]),
    R("1.4-poisoning", "ESC-1.4", "A", any=["poison"]),
    R("1.4-burns", "ESC-1.4", "A", any=["burn"]),
    R("1.4-injury", "ESC-1.4", "A", any=["injury"]),
    R("1.4-drowning", "ESC-1.4", "A", any=["drowning"]),
    R("1.4-suicide", "ESC-1.4", "A", any=["suicide"]),
    R("1.4-unconscious", "ESC-1.4", "A", any=["unconscious"]),
    R("1.4-confused-drowsy", "ESC-1.4", "A", all=["confused"]),
    R("1.4-samajh-nahi", "ESC-1.4", "A", all=["samajh_nahi"], none=["document_word"]),
    R("1.4-glucometer-hi", "ESC-1.4", "A", all=["glucometer_hi"], any=["vomit", "drowsy", "confused", "lethargic"]),
    R("1.4-fits", "ESC-1.4", "A", any=["fits"]),
]
