#!/usr/bin/env python3
"""Guard: no page numbers from reference documents in the app or the code.

Ahmed's rule (Dec 2): no reference author names, no book titles and no page
numbers anywhere in the app or inside the code. Clause numbers, equation
numbers and table numbers stay - they are how a check is traced to its source.

The shapes a page citation takes in this repo:

    (printed p.3-5)      printed pp.6-61/6-62      p.16.1-26
    PDF page 79          footer 5-3               p.169

The last shape is a bare "p." followed by digits. It was outside the guard
until Dec 7, and ten files were carrying eighteen of them - the guard was
teaching the safe phrasings rather than the rule. A bare "p." with a letter
after it (p.depth, p.weight) is a variable, not a citation, so the pattern
needs digits; and a dotted or ranged number is left to the pattern below, so
this one stops at a single number.

The patterns are compiled case-insensitively. They were case-sensitive until Dec 8,
and five lines in three files were outside the guard because of a capital letter alone:
"Printed page 4-58" in SlabBarDetailingTest (three lines), "Printed172/182/169" in
WaffleSBCSourceTest (one), and the "P. 6-80" / "P. 6-84" note string in
InclinedColumnElevation (one, where the page token is capitalised and the clause letters
are transliterated). One of those five was hiding a clause number the print does not
contain, so a guard that reports 116 while the tree holds 121 is teaching the safe
phrasing rather than the rule.

Known pre-existing citations live in page_citations_baseline.json and must
burn down. The guard fails on (a) any citation NOT in the baseline and (b) any
baseline entry that has been fixed - so the baseline can only shrink.
"""
import json
import re
import sys
from pathlib import Path

ROOTS = ["app/src/main", "app/src/test", "core/calculations/src/main"]
EXTS = {".kt", ".xml", ".java"}
BASELINE = Path("tools/guards/page_citations_baseline.json")

PATTERNS = [
    re.compile(r"printed\s+pp?\.\s*\d", re.I),
    re.compile(r"PDF\s+page\s+\d", re.I),
    re.compile(r"footer\s+\d+[-\u2013]\d+", re.I),
    re.compile(r"(?<![\w.])pp?\.\s*\d+(?:\.\d+)*-\d+", re.I),
    re.compile(r"(?<![\w.])p\.\s?\d{1,3}(?![\d-])", re.I),
]


def cites():
    found = {}
    for root in ROOTS:
        base = Path(root)
        if not base.exists():
            continue
        for path in base.rglob("*"):
            if path.suffix not in EXTS or not path.is_file():
                continue
            try:
                lines = path.read_text(encoding="utf-8", errors="replace").splitlines()
            except OSError:
                continue
            n = 0
            for line in lines:
                if any(p.search(line) for p in PATTERNS):
                    n += 1
            if n:
                found[str(path)] = n
    return found


def main():
    found = cites()
    if BASELINE.exists():
        baseline = json.loads(BASELINE.read_text(encoding="utf-8"))
    else:
        baseline = {}

    new = {f: c for f, c in found.items() if f not in baseline}
    grown = {f: (baseline[f], c) for f, c in found.items() if f in baseline and c > baseline[f]}
    shrunk = {f: (baseline[f], c) for f, c in found.items() if f in baseline and c < baseline[f]}
    fixed = {f: c for f, c in baseline.items() if f not in found}

    if new or grown or shrunk or fixed:
        if new:
            print("Page citations in files with no baseline entry (rule: no page numbers in the app or the code):")
            for f, c in sorted(new.items()):
                print("  %s: %d line(s)" % (f, c))
        if grown:
            print("Page citations increased in baselined files:")
            for f, (old, cur) in sorted(grown.items()):
                print("  %s: %d -> %d" % (f, old, cur))
        if shrunk:
            print("Page citations decreased in baselined files - lower the baseline to match:")
            for f, (old, cur) in sorted(shrunk.items()):
                print("  %s: %d -> %d" % (f, old, cur))
        if fixed:
            print("Baseline entries now clean - remove them from %s:" % BASELINE)
            for f in sorted(fixed):
                print("  %s" % f)
        return 1

    print("Page citations: %d baselined file(s), none new." % len(baseline))
    return 0


if __name__ == "__main__":
    sys.exit(main())
