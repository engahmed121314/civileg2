#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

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

Every printed string that carries a code designation and an edition year must be listed in
edition_year_allowlist.json, one entry per (file, printed fragment), and each entry names the
document on disk that supports the year:

    {"file": "...", "fragment": "ECP 203-2025", "count": 1, "document": null}

A count is there because one file can print the same fragment more than once. The fragment is the
matched text with its whitespace collapsed, not the whole literal: an entry keyed to a long sentence
orphans on the first comma anybody edits, and the entry would then have to be rewritten for a reason
that has nothing to do with the year.

What fails:

  - a printed fragment that is not listed at all, named with its file and line;
  - a listed fragment that now appears more often in that file than its count;
  - an uncovered entry, one whose document is still null, when the uncovered total is above the
    ceiling the file records;
  - an entry whose document is named but is not in the tree, because a path that resolves to nothing
    supports nothing.

The ceiling is the ratchet. It may only fall: a new string cannot be added uncovered, because that
raises the uncovered total over the ceiling and fails; it is added with the document that supports it,
which is the only way a citation earns its year. A disclosure is legitimate and is listed the same
way - "ACI 318-14 evaluated from SBC 304-CR-18 text" names the edition the equations target and says
where the text came from, so it is an entry with its document, not an exemption from the rule. A rule
that special-cased the word "evaluated" would be a rule the next author words around.

--write-allowlist (also spelled --ratchet) regenerates the file from the tree: entries are kept with
their documents, new ones are added uncovered, entries whose strings are gone are dropped, and the
ceiling is set to the uncovered total as it stands. That is a deliberate act, run when a batch lands,
never automatic - until it is run, the guard keeps allowing the old ceiling, which is the safe
direction, since it can never stop noticing growth.
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ALLOWLIST = Path(__file__).with_name("edition_year_allowlist.json")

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
    r"\b(?:ECP|SBC|ACI|AISC)\b[^\n]{0,24}?(?:" + YEAR + r")\b",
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

KT_STRING = re.compile(r'"((?:[^"\\]|\\.)*)"')
XML_TEXT = re.compile(r">([^<]+)<")


def matches(text: str) -> bool:
    """True when this string content prints an edition year."""
    return bool(
        LATIN.search(text)
        or ARABIC.search(text)
        or EDITION_SUFFIX.search(text)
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


def printed_fragment(text: str):
    """The fragment this string prints, or None.

    One per string, and the longest one, so the count stays the number of STRINGS that print a year - the number
    the burn-down row and this guard have to agree on. Two patterns can read the same string (the four-digit shape
    and the two-digit edition suffix), and counting both would make this guard's denominator a different number
    from the one it replaced.
    """
    best = None
    for pattern in (LATIN, ARABIC, ARABIC_SHORT_EDITION, EDITION_SUFFIX):
        for m in pattern.finditer(text):
            fragment = re.sub(r"\s+", " ", m.group(0)).strip()
            if fragment and (best is None or len(fragment) > len(best)):
                best = fragment
    return best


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
        lines = text.splitlines()
        by_line = {}
        # strings_in_kt yields in file order; map each literal back to its line by
        # rescanning line by line with the same state machine.
        for number, literal in _kt_strings_with_lines(lines):
            fragment = printed_fragment(literal)
            if fragment:
                hits.append((number, fragment))
    elif path.suffix == ".xml":
        # XML comments are stripped before the text is read, so a commented-out
        # string is not counted. The whole file is read at once, so a resource
        # whose text wraps over several lines is counted, and two violating
        # strings on one line are two hits rather than one.
        body = re.sub(r"<!--.*?-->", "", text, flags=re.S)
        for offset, value in strings_in_xml(body):
            fragment = printed_fragment(value)
            if fragment:
                number = body.count("\n", 0, offset) + 1
                hits.append((number, fragment))
    return hits


def collect():
    """{file: [(line, fragment)]} for every printed string that carries a code and an edition year."""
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


def load_allowlist():
    if not ALLOWLIST.exists():
        return {"uncovered_ceiling": 0, "entries": []}
    return json.loads(ALLOWLIST.read_text(encoding="utf-8"))


def keyed(entries):
    return {(e["file"], e["fragment"]): e for e in entries}


def main(argv):
    found = collect()
    printed = {}
    for path, hits in found.items():
        for _, fragment in hits:
            printed[(path, fragment)] = printed.get((path, fragment), 0) + 1

    allow = load_allowlist()
    entries = allow.get("entries", [])
    ceiling = allow.get("uncovered_ceiling", 0)
    listed = keyed(entries)
    total = sum(printed.values())
    uncovered = sum(1 for e in entries if not e.get("document"))

    if "--write-allowlist" in argv or "--ratchet" in argv:
        merged = []
        for (path, fragment), count in sorted(printed.items()):
            old = listed.get((path, fragment))
            merged.append({
                "file": path,
                "fragment": fragment,
                "count": count,
                "document": (old or {}).get("document"),
            })
        uncovered = sum(1 for e in merged if not e.get("document"))
        ALLOWLIST.write_text(
            json.dumps({"uncovered_ceiling": uncovered, "entries": merged}, indent=2, ensure_ascii=False) + "\n",
            encoding="utf-8")
        print(f"wrote {ALLOWLIST.name}: {total} strings in {len(found)} files, {len(merged)} entries, "
              f"{uncovered} uncovered; the ceiling is now {uncovered}")
        return 0

    problems = []
    for (path, fragment), count in sorted(printed.items()):
        entry = listed.get((path, fragment))
        where = [f"{path}:{line}: {fragment}" for line, f in found[path] if f == fragment]
        if entry is None:
            problems.append(f"UNLISTED {path}: '{fragment}' prints a code and an edition year and is not on the allowlist")
            problems.extend(f"       {w}" for w in where)
        elif count > entry.get("count", 0):
            problems.append(f"GREW     {path}: '{fragment}' prints {count} time(s), the allowlist says "
                            f"{entry.get('count', 0)}")
            problems.extend(f"       {w}" for w in where)

    # A document an entry names has to be in the tree. The field exists so that a citation earns its year by
    # pointing at the print it was read from; a path that resolves to nothing is the same failure as a string
    # written down, and it would let an entry read as covered while nothing supports it. The guard is the only
    # thing that can check this: the entry looks identical either way.
    for entry in entries:
        document = entry.get("document")
        if document and not (ROOT / document).is_file():
            problems.append(
                f"DOCUMENT {entry.get('file')}: '{entry.get('fragment')}' names {document}, which is not in the "
                f"tree: an entry earns its year by showing the print it was read from")

    if uncovered > ceiling:
        problems.append(
            f"UNCOVERED {uncovered} entries have no document, the ceiling is {ceiling}: a new citation earns its year "
            f"by showing the print, and only a deliberate ratchet may raise this number")

    # Every run, pass or fail: the uncovered count and its ceiling, so the ratchet is visible to whoever reads the
    # CI log rather than only to whoever opens the allowlist. A number nobody sees is a number nobody tightens.
    uncovered_line = (f"uncovered citations: {uncovered} of a ceiling {ceiling} "
                      f"({len(entries)} entries, {total} strings in {len(found)} files)")

    if problems:
        print("Printed edition year guard: FAILED")
        print("\n".join(problems))
        print(uncovered_line)
        return 1

    burned = ceiling - uncovered
    note = f"; {burned} covered since the last ratchet, ratchet the ceiling when the batch lands" if burned > 0 else ""
    print(f"Printed edition year guard: OK - {total} strings in {len(found)} files, all on the allowlist{note}.")
    print(uncovered_line)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
