#!/usr/bin/env python3
"""Fail when a string a sheet can print carries an edition year or a clause number.

Ahmed's rule (Dec 7): no edition year and no clause number printed on any sheet. A reader
of a sheet needs the number the check produced, not the year of the book it came from, and
a bare clause number on a sheet is worse than no citation at all - it cannot be traced
without the code in front of it, so it reads as authority while proving nothing.

WHY A GUARD AND NOT A SWEEP
The rule was already known and still reached 421 lines of printed year strings and the
whole clause-number corpus, because it lived in memory. A sweep fixes today's lines and
lets tomorrow's in; a guard is what makes the rule hold.

WHAT IT DISCOVERS (and what it cannot see)
Discovery is by package, not by a list of paths. Every Kotlin file under the source roots
is checked unless it is interface or persistence code (`/ui/`, `/viewmodel/`, `/di/`,
`/data/`) or a test, plus every Android string resource file in every language. A new
engine, exporter or resource file is therefore covered the day it lands. The model for
this file, no_arabic_in_exports.py, carried a fixed list of nine source paths and reported
clean on everything outside them for weeks; that failure is the reason for this paragraph.

What it cannot see, and what a later lane should not assume is covered:
  - A string assembled at runtime from fragments that carry no number, or a number
    formatted into a placeholder (`"clause %s"` with the number passed in). Only literal
    text is read.
  - Whether a given string actually reaches a sheet. Interface text is out of scope by
    package, but a log message, a key or a test fixture inside an engine file is checked
    as if it were printed, so the count is an upper bound on what a reader sees.
  - Comments. They are a different job: a comment citing a clause is how the code is
    traced to its source and is left alone here. The burn-down counts them separately.
  - Anything outside the source roots: build scripts, Gradle files, assets, documentation.

WHAT FAILS
An edition year (`2018`, `2020`, `2025`, `2007`, ...) or a clause number, in the code's
own shapes, inside a string literal or a resource string. Arabic-Indic digits are
normalised first, because the bilingual sheets write the same numbers in them. A date
(`2025-12-10`) is not an edition year and is masked out. A version-shaped number is not
distinguished from a clause number - the guard cannot tell them apart, and a version on a
sheet is a thing to look at anyway.

The clause shapes are the dashed and dotted forms with three or more groups, which is what
a bare `7.7.3.3` and a bare `4-2-5-4-1` are. A two-group number is not matched: `4-2` is as
likely a span or a range as a clause, and a guard that cries on every range gets switched
off. The dashed form also requires single digits in every group, because a list of bar
diameters is written with the same dashes and is not a clause.

Known pre-existing violations live in edition_or_clause_baseline.json and must burn down.
The guard fails on (a) a violation in a file with no baseline entry, (b) a file whose count
has grown, (c) a baselined file that has been fixed, so the baseline can only shrink.
"""
import json
import re
import sys
from pathlib import Path

SOURCE_ROOTS = ["app/src/main/java", "core"]
RES_GLOBS = ["app/src/main/res/values*/strings*.xml"]
EXCLUDED_PACKAGES = ("/ui/", "/viewmodel/", "/di/", "/data/")
EXCLUDED_TESTS = ("/test/", "/androidTest/")
BASELINE_REL = "tools/guards/edition_or_clause_baseline.json"

# Kotlin string literals: the triple-quoted form first, so its body is not read as a run
# of single-line literals.
LITERAL_RE = re.compile(r'"""[\s\S]*?"""|"(?:\\.|[^"\\\n])*"')

# An escape is source text, not output: "\u2066Fixed" is a bidi mark, and its digits would
# otherwise read as the year 2066. Masked before any pattern runs.
ESCAPE_RE = re.compile(r"\\u[0-9a-fA-F]{4}")
# A date is not an edition year.
DATE_RE = re.compile(r"\d{1,4}[/.]\d{1,2}[/.]\d{2,4}|\d{4}-\d{1,2}-\d{1,2}")

# A year inside an identifier is not a citation: `CivilEngineerPro_2024_AhmedMagdy` is key
# material, and `\w` either side of the digits is what tells the two apart.
YEAR_RE = re.compile(r"(?<!\w)(?:19|20)\d{2}(?!\w)")
CLAUSE_DOTTED_RE = re.compile(r"(?<![\d.])\d{1,2}(?:\.\d{1,2}){2,}(?![\d.])")
# The dashed form is the ECP shape, single digits in every group: 4-2-5-4-1, 6-7-5-2. A
# list of bar diameters (3-16-20) has the same punctuation and is not a clause, so a
# two-digit group takes the token out. A dashed citation with a two-digit group would be
# missed; none exists in the tree today, and the dotted form has no such ambiguity.
CLAUSE_DASHED_RE = re.compile(r"(?<![\d.-])\d(?:-\d){2,}(?![\d.-])")

ARABIC_INDIC = {ord(c): str(i) for i, c in enumerate("\u0660\u0661\u0662\u0663\u0664\u0665\u0666\u0667\u0668\u0669")}
ARABIC_INDIC.update({ord(c): str(i) for i, c in enumerate("\u06f0\u06f1\u06f2\u06f3\u06f4\u06f5\u06f6\u06f7\u06f8\u06f9")})


def normalise(text):
    """The string as a reader receives it: Arabic-Indic digits as digits, escapes and dates blanked."""
    text = text.translate(ARABIC_INDIC)
    text = ESCAPE_RE.sub(" ", text)
    return DATE_RE.sub(" ", text)


def violations_in(literal):
    """The kinds of violation a literal carries: 'year', 'clause', or nothing."""
    text = normalise(literal)
    kinds = []
    if YEAR_RE.search(text):
        kinds.append("year")
    if CLAUSE_DOTTED_RE.search(text) or CLAUSE_DASHED_RE.search(text):
        kinds.append("clause")
    return kinds


def is_checked(rel_path):
    if any(part in rel_path for part in EXCLUDED_TESTS):
        return False
    if any(part in rel_path for part in EXCLUDED_PACKAGES):
        return False
    return True


def check_kotlin(text):
    """(line number, literal, kinds) for every violating string literal outside a comment."""
    lines = text.splitlines()
    found = []
    for match in LITERAL_RE.finditer(text):
        line_no = text.count("\n", 0, match.start()) + 1
        line_start = text.rfind("\n", 0, match.start()) + 1
        if "//" in lines[line_no - 1][: match.start() - line_start]:
            continue
        kinds = violations_in(match.group(0))
        if kinds:
            found.append((line_no, match.group(0), kinds))
    return found


def check_xml(text):
    """(line number, string body, kinds) for every resource string that violates."""
    found = []
    for match in re.finditer(r">([^<]*)<", text):
        line_no = text.count("\n", 0, match.start()) + 1
        kinds = violations_in(match.group(1))
        if kinds:
            found.append((line_no, match.group(1).strip(), kinds))
    return found


def discover(root):
    found = {}
    for source_root in SOURCE_ROOTS:
        base = root / source_root
        if not base.is_dir():
            continue
        for path in sorted(base.rglob("*.kt")):
            rel = path.relative_to(root).as_posix()
            if not is_checked(rel):
                continue
            try:
                text = path.read_text(encoding="utf-8", errors="replace")
            except OSError:
                continue
            hits = check_kotlin(text)
            if hits:
                found[rel] = hits
    for pattern in RES_GLOBS:
        for path in sorted(root.glob(pattern)):
            rel = path.relative_to(root).as_posix()
            try:
                text = path.read_text(encoding="utf-8", errors="replace")
            except OSError:
                continue
            hits = check_xml(text)
            if hits:
                found[rel] = hits
    return found


def main(argv):
    root = Path(__file__).resolve().parent.parent.parent
    if "--root" in argv:
        root = Path(argv[argv.index("--root") + 1]).resolve()
    baseline_path = root / BASELINE_REL
    baseline = json.loads(baseline_path.read_text(encoding="utf-8")) if baseline_path.exists() else {}

    found = discover(root)
    counts = {rel: len(hits) for rel, hits in found.items()}

    new = {rel: hits for rel, hits in found.items() if rel not in baseline}
    grown = {rel: hits for rel, hits in found.items() if rel in baseline and len(hits) > baseline[rel]}
    shrunk = {rel: (baseline[rel], len(hits)) for rel, hits in found.items() if rel in baseline and len(hits) < baseline[rel]}
    fixed = {rel: n for rel, n in baseline.items() if rel not in counts}

    if new or grown or shrunk or fixed:
        if new:
            print("Edition year or clause number in a printable string, in files with no baseline entry")
            print("(rule: no edition year and no clause number on any sheet):")
            for rel, hits in sorted(new.items()):
                print("  %s: %d string(s)" % (rel, len(hits)))
                for line_no, literal, kinds in hits:
                    print("    Line %d [%s]: %s" % (line_no, "+".join(kinds), literal.strip()[:160]))
        if grown:
            print("Count grew in a baselined file:")
            for rel, hits in sorted(grown.items()):
                print("  %s: %d -> %d" % (rel, baseline[rel], len(hits)))
                for line_no, literal, kinds in hits:
                    print("    Line %d [%s]: %s" % (line_no, "+".join(kinds), literal.strip()[:160]))
        if shrunk:
            print("Count fell in a baselined file - lower the baseline to match:")
            for rel, (old, cur) in sorted(shrunk.items()):
                print("  %s: %d -> %d" % (rel, old, cur))
        if fixed:
            print("Baseline entries now clean - remove them from %s:" % BASELINE_REL)
            for rel in sorted(fixed):
                print("  %s" % rel)
        return 1

    print("Edition year and clause number in printable strings: %d baselined file(s), %d string(s), none new."
          % (len(baseline), sum(baseline.values())))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
