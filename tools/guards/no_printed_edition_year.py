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
    "الكود المصري ٢٠٢٥"          "... 2025 ..." beside a code family name

A bare clause number such as 24.2, a table number such as 7.3.1.1, a two-digit
edition suffix such as ACI 318-19, and a copyright year with no code family in
front of it are outside this guard. Widening it later is fine; the baseline is
what keeps a widening from being mistaken for a regression.

Known pre-existing strings live in edition_year_baseline.json as a count per
file, and the baseline can only shrink: the guard fails on (a) a file not in the
baseline that prints a year, (b) a file whose count rose above its baseline, and
(c) a file whose count fell below its baseline, because that is a burn-down that
was not recorded. Run with --write-baseline to regenerate the count after a fix.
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
    r"\b(?:ECP|SBC|ACI|AISC)\b[^\n]{0,24}?(?:" + YEAR + r")\b",
    re.IGNORECASE,
)
ARABIC = re.compile(
    r"(?:\u0627\u0644\u0643\u0648\u062f\s+\u0627\u0644\u0645\u0635\u0631\u064a|\u0643\u0648\u062f)"
    r"[^\n]{0,24}?(?:" + YEAR + r"|" + ARABIC_YEAR + r")",
)

KT_STRING = re.compile(r'"((?:[^"\\]|\\.)*)"')
XML_TEXT = re.compile(r">([^<]+)<")


def matches(text: str) -> bool:
    """True when this string content prints an edition year."""
    return bool(LATIN.search(text) or ARABIC.search(text))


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
            if c == '"':
                in_string = True
            out.append(c)
            i += 1
        for m in KT_STRING.finditer("".join(out)):
            yield number, m.group(1)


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

    if "--write-baseline" in argv:
        BASELINE.write_text(json.dumps(dict(sorted(counts.items())), indent=2) + "\n", encoding="utf-8")
        print(f"wrote {BASELINE.name}: {len(counts)} files, {total} strings")
        return 0

    baseline = load_baseline()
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

    for path, allowed in sorted(baseline.items()):
        count = counts.get(path, 0)
        if count < allowed:
            problems.append(
                f"FELL {path}: {count} now, {allowed} in the baseline - record the burn-down with --write-baseline"
            )

    if problems:
        print("Printed edition year guard: FAILED")
        print("\n".join(problems))
        print(
            f"\n{total} strings in {len(counts)} files print an edition year; the baseline allows "
            f"{sum(baseline.values())} in {len(baseline)} files. The baseline may only shrink."
        )
        return 1

    print(
        f"Printed edition year guard: OK - {total} strings in {len(counts)} files, all inside the baseline "
        f"({sum(baseline.values())} in {len(baseline)} files). The baseline may only shrink."
    )
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
