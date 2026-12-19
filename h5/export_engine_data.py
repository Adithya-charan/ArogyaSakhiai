"""Export the rule table, vocabulary and protocol text to the JSON file the Kotlin engine bundles.

    python -I export_engine_data.py <protocols dir> <output dir>

Python is the reference implementation; core:h5-engine loads this file and must give identical answers
(see ParityTest / VisitParityTest). Re-run it whenever a rule, a word list or a protocol changes.
"""
import json, sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from h5engine import danger_rules, hinglish, lexicon, scope
from h5engine.answer import CONCEPT_WORDS, REFER, _units
from h5engine.hinglish import doc_aliases
from h5engine.qu import doc_ordinals
from h5engine.pipeline import Engine
from h5engine.retrieval import STOP, _words
from h5engine.textnorm import fold_pattern


def _pat(x):
    return x.pattern if hasattr(x, "pattern") else x


def main(protocols: str, out: str) -> None:
    e = Engine(protocols)
    sections = []
    for sid, s in e.corpus.sections.items():
        sections.append(dict(
            id=sid, title=s.title, group_title=s.group_title, clean=s.clean_text,
            bm25=_words(f"{s.title} {s.title} {s.title} {s.group_title} {s.clean_text}") + [s.id.lower()] + doc_aliases(f"{s.title} {s.clean_text}") + doc_ordinals(s.clean_text),
            char=f" {s.id} {s.title} {s.group_title} {s.clean_text}".strip(), units=_units(s)))
    data = dict(
        concepts={k: fold_pattern(v) for k, v in lexicon.CONCEPTS.items()},
        population={k: fold_pattern(v) for k, v in lexicon.POPULATION_CUES.items()},
        neg_ok=sorted(lexicon.NEG_OK), rules=danger_rules.RULES,
        scope=dict(categories={k: fold_pattern(v) for k, v in scope.CATEGORIES.items()}, covered=fold_pattern(scope.COVERED_DRUGS),
                   stop_medicine=_pat(scope.STOP_MEDICINE), dose_change=_pat(scope.DOSE_CHANGE), high_risk=_pat(scope.HIGH_RISK_LIST)),
        hinglish=dict(hinglish._MAP), stop=sorted(STOP), concept_words=CONCEPT_WORDS, refer=REFER,
        refusal_text=e.composer.for_refusal().text, nothing_text=e.composer.for_nothing_found().text, sections=sections)
    dest = Path(out); dest.mkdir(parents=True, exist_ok=True)
    (dest / "engine_data.json").write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
    from h5engine.schedule import export_config
    cat = dict(config=export_config(), records=[r.asdict() for r in e.catalogue])
    (dest / "schedule_catalogue.json").write_text(json.dumps(cat, ensure_ascii=False, indent=1), encoding="utf-8")
    print("wrote", dest / "engine_data.json", len(sections), "sections;", len(e.catalogue), "schedule records")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
