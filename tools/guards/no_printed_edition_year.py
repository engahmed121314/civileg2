#!/usr/bin/env python3
"""Guard: no printed edition year reaches a reader.

Ahmed's rule: no printed edition year appears anywhere a reader sees. The code is
still named - "ECP 203", "SBC 304", "الكود المصري" - but the edition year printed
on the cover of the copy we read is not part of the code's name, and printing it
tells a reader we checked a specific edition we may not have checked.

What this guard looks at, and what it deliberately does not:

- It reads STRING CONTENT only: the text inside Kotlin string literals, and the
  text of Android string resources. A comment is not a
  string, so comments are outside this count by construction - they are a separate
  job with a separate number, and mixing them would make the burn-down meaningless.
- Dead code is not separated here. A string literal in a file nobody calls is
  counted the same as one on a sheet. That is the honest count of what the app
  could print; reachability is a different sweep.

The shapes it counts:

    "ECP 203-2025 ..."          "SBC 304-CR-2018 ..."       "ACI 318-2019 ..."
    "ACI 318-14 ..."            "ACI 318M-19 ..."           "SBC 304-CR-18 ..."
    "AISC 360-16 ..."           "الكود المصري ٢٠٢٥"          "... 2025 ..." beside a code family name

A bare clause number such as 24.2, a table number such as 7.3.1.1, and a copyright
year with no code family in front of it are outside this guard.

The two-digit edition suffix was outside this guard until it was widened, and that
was a mistake worth recording: a shear wall sheet printed "ACI 318-14 evaluated from
SBC 304-CR-18 text" - the only edition years on any surface - and this guard was
green, because it only knew the four-digit shape. A green guards job was therefore
no evidence at all for that row, and the string went red on a unit test instead.
The shape is now read as: the code's own number, then a two-digit suffix, with or
without M and CR - and NOT followed by a dot or another digit, so a clause
reference such as "ACI 318-22.4" (section 22.4 of ACI 318) is still not a year.
Widening it moved the recorded count from 385 to 666 strings, which is the measure
of how much of the class the old shape could not see.

Two more families and one scanner gap were closed on 20 December, both measured before
and after:

  ASCE and ES print editions the way the four civil codes do. "ASCE 7-16" carries a
  two-digit edition on a standard whose own number is one digit, so the two-digit-number
  rule could not reach it; "ES 262-2/2021" carries a four-digit year after a slash and the
  family list did not name ES at all. Nine strings in four files were invisible because of
  this, and a patch on the fold printed four new AISC 360-16 strings while this guard was
  green over them.

  A raw string is a string. The line-by-line scanner read the three quotes that open one as
  an empty literal and moved on, so every triple-quoted body was misread or missed; eight in
  BeamNoteArabic.kt define regexes that carry the edition. The scanner now reads a file whole.

The count went from 598 strings in 101 files to 608 in 105 on that pass, and the baseline was
re-measured rather than carried: it had been left at 602 in 101, above the real count, so it
was passing a tree it no longer described. A ceiling above the real count is a rubber stamp.

Known pre-existing strings live in edition_year_baseline.json as a count per
file, and that baseline is a CEILING, not an equality:

  - a file not in the baseline that prints a year FAILS, and the string is named;
  - a file whose count rose above its baseline FAILS, and the new strings are named;
  - a file whose count fell, or a file whose strings are all gone, PASSES. Nothing
    has to be edited for a burn-down to land.

The old rule failed a fall too, and that made the baseline a file every branch had
to touch: four open branches rewriting it at once meant only one patch could be
taken as written and the rest had to be rebased and regenerated, every time anyone
removed a year. A ceiling cannot conflict that way, and the burn-down is printed on
every run instead of being enforced:

    Printed edition year guard: OK - 459 strings in 92 files, baseline allows 464;
    5 burned down. Ratchet the baseline when the batch lands.

Ratcheting is deliberate, never automatic: --write-baseline (also spelled
--ratchet) rewrites the file with the count as it stands now, so the recorded
number stays meaningful and can be pulled down when a batch lands. Until it is
run, the guard keeps allowing the old ceiling, which is the safe direction: it can
never stop noticing growth.
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BASELINE = Path(__file__).with_name("edition_year_baseline.json")

def scan_dirs():
    """The trees the guard reads. A function, not a constant, so a case test can
    point ROOT at a temporary tree and run the real scan."""
    return [
        ROOT / "app" / "src" / "main",
        ROOT / "core" / "calculations" / "src" / "main",
    ]

YEAR = r"(?:19|20)\d{2}"
ARABIC_YEAR = r"[\u0660-\u0669]{4}"

# A code family name, then a year within a short distance. The distance is bounded
# so that a copyright line at the other end of a long sentence is not swept in.
LATIN = re.compile(
    r"\b(?:ECP|SBC|ACI|AISC|ASCE|ES)\b[^\n]{0,24}?(?:" + YEAR + r")\b",
    re.IGNORECASE,
)
ARABIC = re.compile(
    r"(?:\u0627\u0644\u0643\u0648\u062f\s+\u0627\u0644\u0645\u0635\u0631\u064a|\u0643\u0648\u062f)"
    r"[^\n]{0,24}?(?:" + YEAR + r"|" + ARABIC_YEAR + r")",
)
# The Arabic two-digit edition. A recent revision is named "\u0662\u0665" on its cover as often as
# "\u0662\u0660\u0662\u0665", and the four-digit shape above could not see it. It is allowed only after the code's full
# name and only when the digits are not the number of a clause, a table or an equation inside the code - those are
# references to the code's contents, not the edition of it, and reading them as years would make the count a lie.
ARABIC_SHORT_EDITION = re.compile(
    r"\u0627\u0644\u0643\u0648\u062f\s+\u0627\u0644\u0645\u0635\u0631\u064a[^\n]{0,24}?"
    r"(?<!\u0627\u0644\u0628\u0646\u062f )(?<!\u062c\u062f\u0648\u0644 )(?<!\u0645\u0639\u0627\u062f\u0644\u0629 )"
    r"[\u0660-\u0669]{2}(?![\u0660-\u0669\d.])"
)
# The code's own number, then a two-digit edition suffix: ACI 318-14, ACI 318M-19, SBC 304-CR-18, AISC 360-16.
# The suffix must not be followed by a dot or a digit, which is what keeps "ACI 318-22.4" - section 22.4 of ACI
# 318 - out of the count while "ACI 318-14 22.5" stays in it.
EDITION_SUFFIX = re.compile(
    r"\b(?:ECP|SBC|ACI|AISC)\s*\d{2,3}[A-Z]?\s*(?:-|/)\s*(?:CR\s*-\s*)?\d{2}(?![\d.])",
    re.IGNORECASE,
)
# A standard whose own number is one digit carries its edition the same way: "ASCE 7-16".
# The number width is what keeps this from swallowing a clause: "ECP 4-29" is an equation, and
# the rule above already excludes it by requiring two digits before the dash.
SHORT_STANDARD_SUFFIX = re.compile(
    r"\bASCE\s*\d{1,3}[A-Z]?\s*(?:-|/)\s*\d{2}(?![\d.])",
    re.IGNORECASE,
)

KT_STRING = re.compile(r'"((?:[^"\\]|\\.)*)"')
XML_TEXT = re.compile(r">([^<]+)<")


def matches(text: str) -> bool:
    """True when this string content prints an edition year."""
    return bool(
        LATIN.search(text)
        or ARABIC.search(text)
        or EDITION_SUFFIX.search(text)
        or SHORT_STANDARD_SUFFIX.search(text)
        or ARABIC_SHORT_EDITION.search(text)
    )


def _skip_char(text, i):
    """Index just past the Kotlin char literal that opens at text[i].

    A char literal may hold a quote - s.contains('"') is ordinary Kotlin - and a scanner that reads that
    quote as the start of a string swallows everything after it on the line. Two guards were blind to real
    code because of this: a string after s.contains('"') was never read, and a constructor argument list
    holding one was never closed. The same helper exists in note_rule_coverage.py, which learned it first.
    """
    n = len(text)
    j = i + 1
    if j < n and text[j] == "\\":
        j += 2
    else:
        j += 1
    while j < n and text[j] != "'":
        j += 1
    return min(j + 1, n)


def _kt_strings_with_lines(lines):
    """(line number, literal) for every string literal outside a comment."""
    in_block = False
    for number, line in enumerate(lines, start=1):
        out = []
        i, n = 0, len(line)
        in_string = False
        while i < n:
            c = line[i]
            two = line[i:i + 2]
            if in_block:
                if two == "*/":
                    in_block = False
                    i += 2
                    continue
                i += 1
                continue
            if in_string:
                if c == "\\" and i + 1 < n:
                    out.append(line[i:i + 2])
                    i += 2
                    continue
                if c == '"':
                    in_string = False
                out.append(c)
                i += 1
                continue
            if two == "//":
                break
            if two == "/*":
                in_block = True
                i += 2
                continue
            if c == "'" and i + 1 < n and line[i + 1] != "'":
                i = _skip_char(line, i)
                continue
            if c == '"':
                in_string = True
            out.append(c)
            i += 1
        for m in KT_STRING.finditer("".join(out)):
            yield number, m.group(1)



def _kt_literals(text):
    """(line number, literal) for every Kotlin string literal in a file, raw strings included.

    The line-by-line scanner above could not see a raw string: it read the three quotes that open
    one as a string, closed it at the next quote and moved on, so every raw literal was misread or
    missed. Eight of them in BeamNoteArabic.kt carry an edition year inside the regex they define,
    and this guard was green over all eight. A raw string is a string: if it prints, it counts, and
    the fact that these particular ones are patterns is the burn-down's problem, not the scanner's.
    """
    out = []
    i, n, line = 0, len(text), 1
    while i < n:
        if text.startswith('"""', i):
            j = text.find('"""', i + 3)
            if j < 0:
                break
            lit = text[i + 3:j]
            out.append((line, lit))
            line += lit.count("\n")
            i = j + 3
            continue
        if text.startswith("//", i):
            j = text.find("\n", i)
            i = n if j < 0 else j
            continue
        if text.startswith("/*", i):
            j = text.find("*/", i + 2)
            seg = text[i:(j if j > 0 else n)]
            line += seg.count("\n")
            i = n if j < 0 else j + 2
            continue
        c = text[i]
        if c == '"':
            j = i + 1
            buf = []
            while j < n:
                if text[j] == "\\" and j + 1 < n:
                    buf.append(text[j:j + 2])
                    j += 2
                    continue
                if text[j] == '"':
                    break
                buf.append(text[j])
                j += 1
            out.append((line, "".join(buf)))
            i = j + 1
            continue
        if c == "'":
            j = i + 1
            while j < n and text[j] != "'":
                j += 2 if text[j] == "\\" else 1
            i = j + 1
            continue
        if c == "\n":
            line += 1
        i += 1
    return out

def strings_in_xml(text: str):
    """(offset, text) for every element body in an Android resource file."""
    for m in XML_TEXT.finditer(text):
        raw = m.group(1)
        body = raw.strip()
        if body:
            yield m.start(1) + (len(raw) - len(raw.lstrip())), body


def scan_file(path: Path):
    hits = []
    try:
        text = path.read_text(encoding="utf-8")
    except (UnicodeDecodeError, OSError):
        return hits
    if path.suffix == ".kt":
        for number, literal in _kt_literals(text):
            if matches(literal):
                hits.append((number, literal.strip()[:120]))
    elif path.suffix == ".xml":
        # XML comments are stripped before the text is read, so a commented-out
        # string is not counted. The whole file is read at once, so a resource
        # whose text wraps over several lines is counted, and two violating
        # strings on one line are two hits rather than one.
        body = re.sub(r"<!--.*?-->", "", text, flags=re.S)
        for offset, value in strings_in_xml(body):
            if matches(value):
                number = body.count("\n", 0, offset) + 1
                hits.append((number, value[:120]))
    return hits


def collect():
    found = {}
    for base in scan_dirs():
        if not base.exists():
            continue
        for path in sorted(base.rglob("*")):
            if path.suffix not in (".kt", ".xml"):
                continue
            if "build" in path.parts:
                continue
            hits = scan_file(path)
            if hits:
                found[str(path.relative_to(ROOT))] = hits
    return found


def load_baseline():
    if not BASELINE.exists():
        return {}
    return json.loads(BASELINE.read_text(encoding="utf-8"))


def main(argv):
    found = collect()
    counts = {path: len(hits) for path, hits in found.items()}
    total = sum(counts.values())
    baseline = load_baseline()
    allowed_total = sum(baseline.values())

    if "--write-baseline" in argv or "--ratchet" in argv:
        # A ratchet may only LOWER the record. It may not add a file and it may not raise
        # a file's count, because that is how a baseline stops describing the rule: a new
        # file with one year, written by a lane that ran --write-baseline to tidy up after
        # itself, enters the record as if it had always been allowed. The set of files is
        # the rule, not a total: adopting a file is a decision, so it needs its own word
        # and it shows up in the diff of this file as a new line someone can read.
        added = sorted(p for p in counts if p not in baseline)
        raised = sorted((p, baseline[p], counts[p]) for p in counts if p in baseline and counts[p] > baseline[p])
        if (added or raised) and "--adopt" not in argv:
            print("Printed edition year guard: REFUSED - a ratchet may only lower the baseline")
            for path in added:
                print(f"NEW  {path}: {counts[path]} string(s), not in the baseline")
                for number, text in found[path]:
                    print(f"       {path}:{number}: {text}")
            for path, was, now in raised:
                print(f"GREW {path}: {now} now, {was} in the baseline")
            print(f"\n{total} strings in {len(counts)} files, baseline allows {allowed_total} in {len(baseline)} files. "
                  "Fix the strings, or re-run with --adopt to record them deliberately.")
            return 1
        BASELINE.write_text(json.dumps(dict(sorted(counts.items())), indent=2) + "\n", encoding="utf-8")
        print(
            f"ratcheted {BASELINE.name}: {total} strings in {len(counts)} files "
            f"(was {allowed_total} in {len(baseline)} files)"
            + (f", adopting {len(added)} file(s)" if added else "")
        )
        return 0

    problems = []

    for path, count in sorted(counts.items()):
        allowed = baseline.get(path)
        if allowed is None:
            problems.append(f"NEW  {path}: {count} string(s) print an edition year and the file is not in the baseline")
            for number, text in found[path]:
                problems.append(f"       {path}:{number}: {text}")
        elif count > allowed:
            problems.append(f"GREW {path}: {count} now, {allowed} in the baseline")
            for number, text in found[path]:
                problems.append(f"       {path}:{number}: {text}")

    burned = allowed_total - total
    burn_down = (
        f"; {burned} burned down, ratchet the baseline when the batch lands"
        if burned > 0
        else ""
    )

    if problems:
        print("Printed edition year guard: FAILED")
        print("\n".join(problems))
        # The verdict is repeated on the LAST line on purpose. A publisher read `tail -1`
        # of a failed run, saw a count and no verdict, and reported a pass. A summary that
        # reads the same on both outcomes is not a summary.
        print(f"\nPrinted edition year guard: FAILED - {total} strings in {len(counts)} files, "
              f"baseline allows {allowed_total} in {len(baseline)} files{burn_down}.")
        return 1

    print(
        f"Printed edition year guard: OK - {total} strings in {len(counts)} files, "
        f"baseline allows {allowed_total} in {len(baseline)} files{burn_down}."
    )
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
