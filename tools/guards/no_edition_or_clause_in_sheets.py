#!/usr/bin/env python3
"""Fail when a string a sheet can print carries an edition year or a clause number.

Ahmed's rule (Dec 7): no edition year printed on any sheet, and no clause number unless the
code that owns it is named in the same string. A reader of a sheet needs the number the check
produced, not the year of the book it came from; and a bare clause number cannot be looked up
by a reader and cannot be questioned, so it reads as authority while proving nothing.

So the rule has two halves and one deliberate pass:

    FAILS   an edition year, four digits or the two-digit suffix of a code designation
            ("ECP 203-2025", "SBC 304-CR-18", "ACI 318M-14")
    FAILS   a clause number with no code named in the same string ("7.7.3.3", "(6-2-5-5)")
    PASSES  a code and a clause together, with no year ("ECP 6-2-1-1-1(a)",
            "SBC 304 7.7.3.8.1-2", "SBC 304 Table 7.6.1.1")

The pass is the point of the rule, not an exception to it: the citation stays on the sheet and
the reader knows whose number it is. The year is what goes.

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
    text is read, and an interpolation is read as a value rather than as text.
  - Whether a given string actually reaches a sheet. Interface text is out of scope by
    package, but a log message, a key or a test fixture inside an engine file is checked
    as if it were printed, so the count is an upper bound on what a reader sees.
  - Comments, permanently, in both of their forms. A comment citing a clause is how the code
    is traced to its source, and a comment saying which printed page a table was read on is
    the only record that the number was read at all. Stripping those to satisfy a guard would
    delete the evidence the guard exists to protect. This guard covers strings that reach a
    reader, not the notes that say where they came from, and it must not be widened to cover
    them. That holds for `//` and equally for `/* */` and KDoc: a literal quoted inside a
    documentation block is an example, not a citation, and the string it quotes is counted
    where it is declared. Block-comment spans are computed rather than assumed, and the scan
    respects string literals first, so a `/*` inside a string does not open a comment that
    would swallow the rest of the file.
  - Anything outside the source roots: build scripts, Gradle files, assets, documentation.

WHAT A VIOLATION IS, IN MECHANICS
Arabic-Indic digits are normalised first, because the bilingual sheets write the same numbers
in them. A date (`2025-12-10`), a copyright notice (`\u00a9 2024-2025`) and a four-digit number in a
division (`t / 2000`) are not edition years and are masked out. A code is named by
`ECP`, `SBC` or `ACI`, by "Egyptian Code" or "Saudi Building Code", or by the Arabic names of
the Egyptian and Saudi codes; a string that names none of them and carries a clause number is
bare. A version-shaped number is not distinguished from a clause number - the guard cannot tell
them apart, and a version on a sheet is a thing to look at anyway.

The clause shapes are the dashed and dotted forms with three or more groups, which is what
a bare `7.7.3.3` and a bare `4-2-5-4-1` are. A two-group number is not matched: `4-2` is as
likely a span or a range as a clause, and a guard that cries on every range gets switched
off. The dashed form also requires single digits in every group, because a list of bar
diameters is written with the same dashes and is not a clause.

THE RECOGNISED STANDARDS ARE DATA
A standard is one line in STANDARDS: the abbreviation a sheet writes, and the designation that
follows it. The edition rule then applies to every entry identically - a designation followed by
a two-digit year is an edition, whatever the code is - so ECP, SBC, ACI, ASCE and AISC are all
covered by one pattern, and the next standard is a line rather than a change to a regular
expression. The names a sheet may write instead of the abbreviation ("Egyptian Code", "Saudi
Building Code" and their Arabic forms) are data for the same reason.

A VERSION IS NOT A CLAUSE, AND THE SHAPE TELLS THEM APART
A clause number and a version are the same shape: groups joined by dots. They are separated by
the shape of a version and by nothing else - a `v` prefix, or a group that is zero. A clause
number is one-based and has no zero group; "1.0.0" and "v1.7.0" do. The rule is about shape
rather than about the file a version happens to live in, so a version in a new file is covered
the day it lands and no file has to be excused for being the one that holds it.

A PLACEHOLDER IS A NAME OR A VALUE
A plain placeholder at the head of a string ("$codeName 25.4.2") stands where the code goes and
may be the code, so the string is not judged bare; the name itself is not text and is not
scanned. A placeholder anywhere else is a value ("$MAX_STUD_LINES stud lines"), and a value
cannot name a code. An expression placeholder (${...}) is always a value, and a clause number
next to one is judged like any other.

A PATTERN LITERAL SAYS SO ON ITS LINE
A regular expression is matched against text; it is never printed, so a clause number inside one
cannot reach a reader. The guard cannot tell a pattern from a note by its shape - both are string
literals - so the line that carries one says so, on the line, with a reason:

    rule(\"\"\"^Minimum wall thickness 120 mm \(6-5-1-1\)$\"\"\") {  // no-citation: a regex, never printed

The reason is required, and the marker excuses one string and only one: a marker on a line that
begins two strings excuses neither, because a guard that looks away from a line has to look away
from everything on it. An exclusion with no reason beside it is how a guard rots - the next
reader finds a file that was excused and cannot tell whether the excuse was right.

A baselined entry that is not a citation is named in BASELINE_NOTES, so that when the entry
goes clean the message says what it was instead of inviting someone to "fix" it. The entry
still counts: this guard explains, it does not carve out. Nothing else is exempt - a string
that reaches only a test stays in the baseline rather than in a carve-out list, because the
carve-out is what rots.

Known pre-existing violations live in edition_or_clause_baseline.json and must burn down.
The guard fails on (a) a violation in a file with no baseline entry, (b) a file whose count
has grown, (c) a baselined file that has been fixed, so the baseline can only shrink.
"""
import bisect
import json
import re
import sys
from pathlib import Path

SOURCE_ROOTS = ["app/src/main/java", "core"]
RES_GLOBS = ["app/src/main/res/values*/strings*.xml"]
EXCLUDED_PACKAGES = ("/ui/", "/viewmodel/", "/di/", "/data/")
EXCLUDED_TESTS = ("/test/", "/androidTest/")
BASELINE_REL = "tools/guards/edition_or_clause_baseline.json"

# Baselined entries that are not citations. Counted like everything else; named so the
# message that reports them going clean does not read as "one citation removed".
BASELINE_NOTES = {
    "app/src/main/java/com/civileg/app/utils/exporters/ProfessionalEnglishPdfReporter.kt":
        "seven steel references in the beam report's PDF, held for the beam report lane that owns "
        "that surface - not a citation to delete here, and the count must fall by seven in the "
        "commit that takes them",
    "app/src/main/java/com/civileg/app/utils/exporters/SteelWarehouseProPdfExporter.kt":
        "the bracing paragraph names the steel code through an interpolated value, so the clause "
        "numbers beside it read as bare to a static scan while a reader sees the code - the fix is "
        "to name the code in the literal text, not to delete the entry",
}


def baseline_note(rel_path):
    return BASELINE_NOTES.get(rel_path, "")

# Kotlin string templates are read whole, not in pieces. A note written as
# "... clause (6.6.4.5.2)" + " on the first-order moment (${fmt(x)})" is one string to a reader,
# and a clause number that sits next to an interpolation is not bare because the interpolation
# happens to end the literal. Interpolated expressions are collapsed to a space: what a reader
# sees there is a value, not the code text, so a clause number that exists only inside the
# expression is neither credited nor counted.
def kotlin_strings(text):
    """(start offset, rendered text, leading plain placeholder) for every string outside a comment."""
    out = []
    i = 0
    n = len(text)
    leading_placeholder = False
    seen_text = False
    while i < n:
        c = text[i]
        if c == "/" and i + 1 < n and text[i + 1] == "/":
            j = text.find("\n", i)
            i = n if j == -1 else j
            continue
        if c == "/" and i + 1 < n and text[i + 1] == "*":
            j = text.find("*/", i + 2)
            i = n if j == -1 else j + 2
            continue
        if c == '"':
            start = i
            triple = text.startswith('"""', i)
            i += 3 if triple else 1
            parts = []
            while i < n:
                if triple and text.startswith('"""', i):
                    i += 3
                    break
                if not triple and text[i] == '"':
                    i += 1
                    break
                if not triple and text[i] == "\n":
                    break
                if not triple and text[i] == "\\":
                    parts.append(text[i:i + 2])
                    i += 2
                    continue
                if text.startswith("${", i):
                    depth = 0
                    i += 2
                    while i < n:
                        ch = text[i]
                        if ch == "{":
                            depth += 1
                        elif ch == "}":
                            if depth == 0:
                                i += 1
                                break
                            depth -= 1
                        elif ch == '"':
                            j = text.find('"""', i + 3) if text.startswith('"""', i) else -1
                            if j != -1:
                                i = j + 3
                            else:
                                j = i + 1
                                while j < n:
                                    if text[j] == "\\":
                                        j += 2
                                        continue
                                    if text[j] == '"':
                                        j += 1
                                        break
                                    j += 1
                                i = j
                            continue
                        i += 1
                    parts.append(" ")
                    continue
                if text[i] == "$" and i + 1 < n and (text[i + 1].isalpha() or text[i + 1] == "_"):
                    # A plain placeholder is a name, and the name may be the code: "$codeName
                    # 25.4.2" reaches a reader as "ACI 318 25.4.2". The name is not text and is
                    # not scanned; it is remembered, because a name can carry the code a
                    # clause number needs. An expression placeholder is a value and never a code.
                    j = i + 1
                    while j < n and (text[j].isalnum() or text[j] == "_"):
                        j += 1
                    i = j
                    parts.append(" ")
                    if not seen_text:
                        # A plain placeholder at the head of a string is standing where the code
                        # goes: a sheet's code line opens with the code ("$codeName 25.4.2").
                        # A placeholder in the middle is a value - "$MAX_STUD_LINES stud lines"
                        # cannot name a code - so it does not excuse the clause beside it.
                        leading_placeholder = True
                    continue
                if not text[i].isspace():
                    seen_text = True
                parts.append(text[i])
                i += 1
            out.append((start, "".join(parts), leading_placeholder))
            leading_placeholder = False
            seen_text = False
            continue
        i += 1
    return out

# An escape is source text, not output: "\u2066Fixed" is a bidi mark, and its digits would
# otherwise read as the year 2066. Masked before any pattern runs.
ESCAPE_RE = re.compile(r"\\u[0-9a-fA-F]{4}")
# A date is not an edition year.
# KNOWN AND ACCEPTED: blanking date-shaped strings also blanks a bare clause written as three
# groups of one or two digits each - "12.12.12" reads as a date and passes clean. The hole is
# kept deliberately. That shape is far more often a real date on a sheet than a clause, and a
# guard whose failures block merges must not trade a rare miss for frequent false failures on
# documents full of dates. Do not tighten this without that trade in mind.
DATE_RE = re.compile(r"\d{1,4}[/.]\d{1,2}[/.]\d{2,4}|\d{4}-\d{1,2}-\d{1,2}")
# A copyright notice carries a year that is not an edition: "Copyright \u00a9 2024-2025".
# The notice may be the character or the Android escape for it, and the escape is masked later,
# so this runs first.
COPYRIGHT_RE = re.compile(r"(?:[\u00a9\u00ae]|\\u00a9|\\u00ae)\s*(?:19|20)\d{2}(?:\s*[-\u2013]\s*(?:19|20)\d{2})?")
# So does a four-digit number in a division: "Pu x lambda^2 x t / 2000" is a coefficient. A
# space either side of the operator is what separates it from a code designation, where the
# slash has none ("ECP 203/2025").
DIVISION_RE = re.compile(r"(?<=\s[/\u00d7*]\s)(?:19|20)\d{2}(?!\w)")

# A year inside an identifier is not a citation: `CivilEngineerPro_2024_AhmedMagdy` is key
# material, and `\w` either side of the digits is what tells the two apart.
YEAR_RE = re.compile(r"(?<!\w)(?:19|20)\d{2}(?!\w)")
# A code designation carries its edition as a two-digit suffix: SBC 304-CR-18, ACI 318M-14,
# ACI 318-19. It is the same edition year in a shorter coat, and it goes with the rest.
# The recognised standards, as data. A standard is one line: the abbreviation a sheet writes,
# and the designation that follows it. The edition rule is then the same rule for every entry,
# because it is the same rule: a designation followed by a two-digit year is an edition, and an
# edition goes, whatever the code is. A new standard is a line here, not a change to a pattern.
STANDARDS = [
    ("ECP", r"\d{3}"),
    ("SBC", r"\d{3}"),
    ("ACI", r"\d{3}[A-Z]?"),
    ("ASCE", r"\d{1,2}"),
    ("AISC", r"\d{3}"),
]
# Names a sheet may use instead of the abbreviation. Arabic-Indic digits elsewhere in a string
# are normalised; these names are letters and need no normalising.
STANDARD_NAMES = [
    "Egyptian Code",
    "Saudi Building Code",
    "\u0627\u0644\u0643\u0648\u062f \u0627\u0644\u0645\u0635\u0631\u064a",
    "\u0627\u0644\u0643\u0648\u062f \u0627\u0644\u0633\u0639\u0648\u062f\u064a",
]
CODE_EDITION_RE = re.compile(
    r"(?<![A-Za-z])(?:"
    + "|".join(ab + r"\s*" + des for ab, des in STANDARDS)
    + r")(?:-[A-Z]+)*-(?:1[0-9]|2[0-9])(?!\d)"
)
# The code that owns a clause number. A clause number with none of these in the same string
# is bare, and bare is what a reader cannot trace.
CODE_RE = re.compile(
    r"(?<![A-Za-z])(?:" + "|".join(ab for ab, _ in STANDARDS) + r")(?![A-Za-z])"
    + "".join("|" + re.escape(name) for name in STANDARD_NAMES)
)
CLAUSE_DOTTED_RE = re.compile(r"(?<![\d.])\d{1,2}(?:\.\d{1,2}){2,}(?![\d.])")
# The dashed form is the ECP shape, single digits in every group: 4-2-5-4-1, 6-7-5-2. A
# list of bar diameters (3-16-20) has the same punctuation and is not a clause, so a
# two-digit group takes the token out. A dashed citation with a two-digit group would be
# missed; none exists in the tree today, and the dotted form has no such ambiguity.
CLAUSE_DASHED_RE = re.compile(r"(?<![\d.-])\d(?:-\d){2,}(?![\d.-])")

# A pattern literal is not a surface. A regular expression is matched against text; it is never
# printed, so a clause number inside one cannot reach a reader. The guard cannot tell a pattern
# from a note by its shape - both are string literals - so the line that carries one says so,
# on the line, with a reason:
#
#     rule("""^Minimum wall thickness 120 mm \(6-5-1-1\)$""") {  // no-citation: a regex, not a printed note
#
# The reason is required, and the marker excuses one string and only one. An exclusion with no
# reason beside it is how a guard rots: the next reader finds a file that was excused and cannot
# tell whether the excuse was right. A marker on a line that begins two strings excuses neither,
# because a guard that looks away from a line has to look away from everything on it.
NO_CITATION_RE = re.compile(r"//\s*no-citation\s*:(.*)$")

ARABIC_INDIC = {ord(c): str(i) for i, c in enumerate("\u0660\u0661\u0662\u0663\u0664\u0665\u0666\u0667\u0668\u0669")}
ARABIC_INDIC.update({ord(c): str(i) for i, c in enumerate("\u06f0\u06f1\u06f2\u06f3\u06f4\u06f5\u06f6\u06f7\u06f8\u06f9")})


# A version is not a clause. The two are the same shape - groups joined by dots - so they are
# separated by the shape of a version and nothing else: a `v` prefix, or a group that is zero.
# A clause number is one-based and has no zero group; a version usually does ("1.0.0",
# "v1.7.0"), and a build number does too. This is a shape rule, not a file list, so a version
# in a new file is covered the day it lands, and a file does not have to be excused for being
# the one that holds the version.
DOTTED_TOKEN_RE = re.compile(r"(?<![\w.])(?:[vV])?\d+(?:\.\d+)+(?![\w.])")


def _mask_versions(text):
    def repl(match):
        token = match.group(0)
        if token[0] in "vV" or any(part == "0" for part in token.split(".")):
            return " "
        return token
    return DOTTED_TOKEN_RE.sub(repl, text)


def normalise(text):
    """The string as a reader receives it: Arabic-Indic digits as digits, escapes and dates blanked."""
    text = text.translate(ARABIC_INDIC)
    text = COPYRIGHT_RE.sub(" ", text)
    text = ESCAPE_RE.sub(" ", text)
    text = DATE_RE.sub(" ", text)
    text = _mask_versions(text)
    return DIVISION_RE.sub(" ", text)


def violations_in(literal, leading_placeholder=False):
    """The kinds of violation a literal carries: 'year', 'bare-clause', or nothing.

    A clause number is not a violation when the code that owns it is named in the same string:
    that is the wording the sheets use and the wording the rule allows. A plain placeholder at
    the head of the string is that same case seen from the source: "$codeName 25.4.2" prints
    the code, and the source cannot show it, so the string is not judged bare. A placeholder
    anywhere else is a value, and a value cannot name a code.
    """
    text = normalise(literal)
    kinds = []
    if YEAR_RE.search(text) or CODE_EDITION_RE.search(text):
        kinds.append("year")
    if (CLAUSE_DOTTED_RE.search(text) or CLAUSE_DASHED_RE.search(text)) and not CODE_RE.search(text) \
            and not leading_placeholder:
        kinds.append("bare-clause")
    return kinds


def is_checked(rel_path):
    if any(part in rel_path for part in EXCLUDED_TESTS):
        return False
    if any(part in rel_path for part in EXCLUDED_PACKAGES):
        return False
    return True


def check_kotlin(text):
    """(line number, rendered string, kinds) for every violating string template outside a comment."""
    strings = kotlin_strings(text)
    starts_on = {}
    for start, _rendered, _flag in strings:
        line_no = text.count("\n", 0, start) + 1
        starts_on[line_no] = starts_on.get(line_no, 0) + 1
    marked = {}
    for line_no, line in enumerate(text.split("\n"), start=1):
        match = NO_CITATION_RE.search(line)
        if match:
            marked[line_no] = match.group(1).strip()

    found = []
    for start, rendered, leading_placeholder in strings:
        line_no = text.count("\n", 0, start) + 1
        if line_no in marked:
            if not marked[line_no]:
                found.append((line_no, rendered, ["exclusion-without-reason"]))
            elif starts_on.get(line_no, 0) > 1:
                found.append((line_no, rendered, ["ambiguous-exclusion"]))
            continue
        kinds = violations_in(rendered, leading_placeholder)
        if kinds:
            found.append((line_no, rendered, kinds))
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
            print("Edition year or bare clause number in a printable string, in files with no baseline entry")
            print("(rule: no edition year, and no clause number without its code named in the same string):")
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
                note = baseline_note(rel)
                print("  %s: %d -> %d%s" % (rel, old, cur, (" - " + note) if note else ""))
        if fixed:
            print("Baseline entries now clean - remove them from %s:" % BASELINE_REL)
            for rel in sorted(fixed):
                note = baseline_note(rel)
                print("  %s%s" % (rel, (" - " + note) if note else ""))
        return 1

    print("Edition year and bare clause number in printable strings: %d baselined file(s), %d string(s), none new."
          % (len(baseline), sum(baseline.values())))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
