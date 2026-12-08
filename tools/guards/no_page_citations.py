#!/usr/bin/env python3
"""Guard: no page numbers from reference documents in the app or the code.

Ahmed's rule (Dec 2): no reference author names, no book titles and no page
numbers anywhere in the app or inside the code. Clause numbers, equation
numbers and table numbers stay - they are how a check is traced to its source.

The shapes a page citation takes in this repo:

    (printed p.3-5)      printed pp.6-61/6-62      p.16.1-26
    PDF page 79          footer 5-3               printed page 4-23
    printed 4-19         printed 4-43 to 4-47      PDF p.4-6
    صفحة 4-10            صفحة 3-3               p.169

The last shape is a bare "p." followed by digits. It was outside the guard
until Dec 7, and ten files were carrying eighteen of them - the guard was
teaching the safe phrasings rather than the rule. A bare "p." with a letter
after it (p.depth, p.weight) is a variable, not a citation, so the pattern
needs digits; and a dotted or ranged number is left to the pattern below, so
this one stops at a single number.

Two more shapes were outside the guard until Dec 8, and they were outside it
for a structural reason: every pattern above is Latin and every one of them
needs a "p." prefix. So "printed 6-29" and the Arabic page mark (ص 96,
مطبوع ص.169, ص.197) both passed it, and the app is bilingual - the Arabic half
of a note can carry a page number while the English half does not.

    printed 6-29      printed 4-43 to 4-47      printed page 4-51
    ص 96              ص.169                      مطبوع ص.169

The Arabic pattern needs a boundary before the ص so it does not read a ص
inside a word (نص, خاص) as a page mark, and it accepts both Arabic-Indic and
Latin digits because the same repo writes both. "printed" is required in the
Latin shapes: a bare "page 3" is interface prose, not a citation.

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
    re.compile(r"printed\s+pp?\.\s*\d"),
    re.compile(r"PDF\s+page\s+\d"),
    re.compile(r"footer\s+\d+[-\u2013]\d+"),
    re.compile(r"(?<![\w.])pp?\.\s*\d+(?:\.\d+)*-\d+"),
    re.compile(r"(?<![\w.])p\.\s?\d{1,3}(?![\d-])"),
    # The same locator in the shapes the lanes actually write. Each of these
    # requires a page shape, not merely the word "printed" before a number:
    # the naive "printed <digits>" rule also matches the English verb ("they
    # printed 0.00 / 0.00", "printed 13T16", "printed 60 db", a test named
    # "takes the printed 0_65") and would fail the build on prose.
    re.compile(r"printed\s+page\s*\d"),
    re.compile(r"printed\s+\d+[-\u2013]\d+"),
    re.compile(r"\u0635\u0641\u062d\u0629\s*\d+[-\u2013]\d+"),
    # A bare Arabic page mark: ص 96, ص.169, صفحة 4. The lookbehind keeps a ص
    # inside a word (نص, خاص) from reading as a citation, and the digits may be
    # Arabic-Indic or Latin because the repo writes both.
    re.compile(r"(?<![\u0621-\u064A\u064B-\u0652])ص(?:فحة|فحات|\.)?[\s\u200e\u200f]*[\u0660-\u06690-9]{1,4}"),
    re.compile(r"PDF\s+p(?:age|p)?\.?\s*\d"),
]


def cites(examined=None):
    """Return {file: cited line count}. If a dict is passed it receives, per
    root, how many files were read, so main() can refuse an empty walk."""
    found = {}
    for root in ROOTS:
        base = Path(root)
        if examined is not None:
            examined[root] = 0
        if not base.exists():
            continue
        for path in base.rglob("*"):
            if path.suffix not in EXTS or not path.is_file():
                continue
            if examined is not None:
                examined[root] += 1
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
    examined = {}
    found = cites(examined)
    # A guard that examined nothing has not passed. Refuse, as
    # resource_strings_compile does.
    empty = [r for r in ROOTS if examined.get(r, 0) == 0]
    if empty:
        print("guard: no source files under %s; run this from the repository root" % ", ".join(empty), file=sys.stderr)
        return 2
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
