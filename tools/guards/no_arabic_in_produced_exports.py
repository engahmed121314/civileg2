#!/usr/bin/env python3
"""Fail when a PRODUCED export file carries Arabic that a reader would see as prose.

no_arabic_in_exports.py checks the writer's source. It cannot see Arabic that arrives as DATA - a
string that reaches the DXF from the engine rather than from a literal in the writer - and it cannot
see Arabic at all once the file exists. Both holes were live in one beam DXF export: a whole Arabic
heading printed inside an English sheet, and a clause cited as 4-2-1-2-<Arabic letter>. Neither was
noticed because both were written as \\U+XXXX escapes in TEXT records, which a terminal shows as an
escape and a render shows as a glyph.

So this guard reads the produced file:

  DXF  \\U+06xx and \\U+FBxx/FExx escapes in TEXT and MTEXT values, plus raw Arabic bytes.
  PDF  the text layer, via pdftotext when it is available; a PDF whose text cannot be extracted is
       reported as unread rather than clean.

Two outcomes, deliberately different:

  Arabic PROSE in an English export is a violation. The heading becomes English.

  An Arabic letter inside a CLAUSE NUMBER is not a violation. ECP numbers its items with Arabic
  letters (alef, beh, jeem, hah ...) and "4-2-1-2-<hah>" is how that clause is printed, so stripping
  it would make the citation wrong. What is broken there is that it is emitted as an escape rather
  than a glyph, which is a renderer question, not a language one. A guard that flags the code's own
  numbering gets switched off within a week, and then there is no guard.

The allowlist is therefore structural, never a file list: an Arabic character is allowed only when it
is the last segment of a hyphenated clause number, and only one of them.

Usage:
    python3 tools/guards/no_arabic_in_produced_exports.py DIR_OR_FILE [...]

Exit codes:
    0  every file read and clean
    1  violations found
    2  a file could not be read (a file nobody read is not a clean file)
"""
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

# Arabic block plus the presentation forms a DXF escape may carry.
ARABIC_CHARS = "\u0600-\u06FF\uFB50-\uFDFF\uFE70-\uFEFF"

DXF_ESCAPE_RE = re.compile(r"\\U\+(06[0-9A-Fa-f]{2}|F[BE][0-9A-Fa-f]{2})")
RAW_ARABIC_RE = re.compile(f"[{ARABIC_CHARS}]")

# A clause number whose last segment is an Arabic letter: 4-2-1-2-<letter>, 6-5-2-2-<letter>, and the
# same in escapes. One letter, attached to a number, and nothing else.
CLAUSE_LETTER_ESCAPE_RE = re.compile(r"\d+(?:-\d+)+-\\U\+(?:06[0-9A-Fa-f]{2}|F[BE][0-9A-Fa-f]{2})(?![\w\\])")
CLAUSE_LETTER_RAW_RE = re.compile(f"\\d+(?:-\\d+)+-[{ARABIC_CHARS}](?!\\S)")

# DXF records that carry text a reader sees. Other records hold names, handles and numbers.
TEXT_RECORD_GROUPS = ("1", "3")  # group code 1 = TEXT/MTEXT value, 3 = additional MTEXT text


def strip_allowed(text):
    """Remove the clause-number letters, which are correct, and keep everything else."""
    text = CLAUSE_LETTER_ESCAPE_RE.sub("", text)
    text = CLAUSE_LETTER_RAW_RE.sub("", text)
    return text


def dxf_violations(path):
    violations = []
    try:
        raw = path.read_bytes()
    except OSError as exc:
        return None, f"cannot read: {exc}"
    try:
        text = raw.decode("utf-8", errors="replace")
    except Exception as exc:  # pragma: no cover - decode with replace cannot normally raise
        return None, f"cannot decode: {exc}"

    lines = text.splitlines()
    # DXF is group-code pairs: a code line, then its value line.
    for idx in range(0, len(lines) - 1, 2):
        code = lines[idx].strip()
        value = lines[idx + 1]
        if code not in TEXT_RECORD_GROUPS:
            continue
        cleaned = strip_allowed(value)
        if DXF_ESCAPE_RE.search(cleaned) or RAW_ARABIC_RE.search(cleaned):
            violations.append((idx + 2, value.strip()[:160]))
    return violations, None


def pdf_violations(path):
    if shutil.which("pdftotext") is None:
        return None, "pdftotext is not installed, so the text layer cannot be read"
    try:
        out = subprocess.run(
            ["pdftotext", "-q", str(path), "-"],
            capture_output=True, timeout=120, check=False,
        )
    except (OSError, subprocess.SubprocessError) as exc:
        return None, f"pdftotext failed: {exc}"
    if out.returncode != 0:
        return None, f"pdftotext exited {out.returncode}: {out.stderr.decode('utf-8', 'replace').strip()[:200]}"
    text = out.stdout.decode("utf-8", "replace")
    violations = []
    for line_no, line in enumerate(text.splitlines(), 1):
        if RAW_ARABIC_RE.search(strip_allowed(line)):
            violations.append((line_no, line.strip()[:160]))
    return violations, None


def check_file(path):
    suffix = path.suffix.lower()
    if suffix == ".dxf":
        return dxf_violations(path)
    if suffix == ".pdf":
        return pdf_violations(path)
    return None, f"not a produced export this guard reads ({suffix or 'no suffix'})"


def collect(targets):
    files = []
    for target in targets:
        p = Path(target)
        if p.is_dir():
            files.extend(sorted(x for x in p.rglob("*") if x.suffix.lower() in (".dxf", ".pdf")))
        elif p.exists():
            files.append(p)
        else:
            print(f"UNREAD: {target} does not exist")
            return None
    return files


def main(argv):
    if not argv:
        print(__doc__.strip().splitlines()[0])
        print("usage: no_arabic_in_produced_exports.py DIR_OR_FILE [...]")
        return 2
    files = collect(argv)
    if files is None:
        return 2
    if not files:
        print("UNREAD: no .dxf or .pdf files found in the given paths - nothing was examined")
        return 2

    total = 0
    unread = 0
    for path in files:
        violations, error = check_file(path)
        if error is not None:
            print(f"UNREAD: {path}: {error}")
            unread += 1
            continue
        if violations:
            print(f"FAIL: {path} prints Arabic in {len(violations)} place(s) that a reader sees as prose:")
            for line_no, content in violations:
                print(f"  line {line_no}: {content}")
            total += len(violations)

    print(f"Examined {len(files)} produced export file(s).")
    if unread:
        print(f"UNREAD FILES: {unread} - a file nobody read is not a clean file")
        return 2
    if total:
        print(f"TOTAL VIOLATIONS: {total}")
        return 1
    print("SUCCESS: no Arabic prose in the produced exports examined.")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
