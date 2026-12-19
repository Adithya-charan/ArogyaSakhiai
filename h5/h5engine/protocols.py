"""Parse the nine protocol Markdown files into addressable sections.

`## ANC-1 Title`   -> group  (never cited)
`### ANC-1.2 Title` -> leaf  (cite these)
Section IDs are kept exactly as written.
"""
from __future__ import annotations

import re
from dataclasses import dataclass, field
from pathlib import Path

GROUP_RE = re.compile(r"^##\s+([A-Z]{2,4}-\d+)\s+(.*\S)\s*$")
LEAF_RE = re.compile(r"^###\s+([A-Z]{2,4}-\d+\.\d+)\s+(.*\S)\s*$")


@dataclass
class Section:
    id: str
    title: str
    group_id: str
    group_title: str
    doc: str
    text: str = ""
    order: int = 0

    @property
    def clean_text(self) -> str:
        return strip_markdown(self.text)


@dataclass
class Corpus:
    sections: dict[str, Section] = field(default_factory=dict)
    groups: dict[str, str] = field(default_factory=dict)
    docs: dict[str, str] = field(default_factory=dict)  # doc prefix -> file name

    def leaf_ids(self) -> list[str]:
        return list(self.sections)

    def __getitem__(self, sid: str) -> Section:
        return self.sections[sid]

    def __contains__(self, sid: str) -> bool:
        return sid in self.sections


def strip_markdown(text: str) -> str:
    t = re.sub(r"\*\*|__|`", "", text)
    t = re.sub(r"(?<!\w)\*(?!\s)|(?<!\s)\*(?!\w)", "", t)
    t = re.sub(r"^\s*[-*]\s+", "", t, flags=re.M)
    t = re.sub(r"^\s*>\s?", "", t, flags=re.M)
    t = re.sub(r"\|", " ", t)
    t = re.sub(r"^\s*[-: ]{3,}\s*$", "", t, flags=re.M)
    return re.sub(r"[ \t]+", " ", re.sub(r"\n{2,}", "\n", t)).strip()


def load_corpus(protocol_dir: str | Path) -> Corpus:
    corpus = Corpus()
    order = 0
    for path in sorted(Path(protocol_dir).glob("*.md")):
        prefix = path.name.split("_")[1] if "_" in path.name else path.stem
        corpus.docs[prefix] = path.name
        group_id = group_title = ""
        current: Section | None = None
        in_sources = False
        for line in path.read_text(encoding="utf-8").splitlines():
            g, leaf = GROUP_RE.match(line), LEAF_RE.match(line)
            if leaf:
                group_title = corpus.groups.get(leaf.group(1).split(".")[0], group_title)
                order += 1
                current = Section(leaf.group(1), leaf.group(2), leaf.group(1).split(".")[0],
                                  group_title, prefix, "", order)
                corpus.sections[current.id] = current
                in_sources = False
            elif g:
                group_id, group_title = g.group(1), g.group(2)
                corpus.groups[group_id] = group_title
                current = None
            elif line.startswith("## "):  # "## Sources"
                current, in_sources = None, True
            elif current is not None and not in_sources:
                current.text += line + "\n"
    for s in corpus.sections.values():
        s.text = s.text.strip()
    return corpus
