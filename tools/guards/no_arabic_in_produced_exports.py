#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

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

The second allowlist is the harness's, and it is a different thing: DATA A PERSON TYPED. A member the
user named in Arabic must print its name, and the frame report now does exactly that - so this guard
was failing every frame run on lines that were correct. The guard is right about text the app writes
and wrong about data that reaches the page because somebody typed it.

So the harness passes the strings it supplied for this run:

    --user-data FILE   one string per line, # starts a comment

Those strings are removed before the scan, and any Arabic left over is the app's. The list is an
argument for that reason and is never read from the export directory or from the app: a list the app
could write would let the app whitelist its own output, and there would be no guard. A line carrying
only user data is reported as such and is not a violation; a line carrying Arabic the harness did not
supply is a violation and says so, because a message that does not name which of the two it found
sends the reader looking for an app string that does not exist.

Usage:
    python3 tools/guards/no_arabic_in_produced_exports.py [--user-data FILE] DIR_OR_FILE [...]

Exit codes:
    0  every file read and clean
    1  violations found
    2  a file could not be read, or a declared user-data list could not be (a file nobody read is not
       a clean file)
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

# A \U+XXXX escape, decoded so a user-supplied string can be matched against the text a reader sees:
# the frame report writes an Arabic member name as escapes in a DXF, and comparing the escapes against
# the raw name would never match, which would report a correct name as an app string.
DXF_ESCAPE_DECODE = re.compile(r"\\[Uu]\+([0-9A-Fa-f]{4})")


def decode_escapes(text):
    """The text a reader sees, with DXF \\U+XXXX escapes turned back into characters."""
    return DXF_ESCAPE_DECODE.sub(lambda m: chr(int(m.group(1), 16)), text)


def read_user_data(path):
    """The strings this run supplied as data. Returns (strings, error).

    This is the harness's statement about what it typed, and it is read from a path the harness names.
    It is never read from the export directory: the app writes there, and an app that can supply the
    list of strings it is allowed to print has no guard over it.
    """
    try:
        raw = Path(path).read_text(encoding="utf-8")
    except OSError as exc:
        return None, f"cannot read the user-data list {path}: {exc}"
    strings = [line.strip() for line in raw.splitlines()
               if line.strip() and not line.lstrip().startswith("#")]
    if not strings:
        return None, f"the user-data list {path} is empty: a declared list with nothing in it is not a clean run"
    return strings, None


def strip_user_data(text, user_strings):
    """The text with every string the run supplied removed, so what is left is the app's."""
    for supplied in user_strings:
        if supplied:
            text = text.replace(supplied, " ")
    return text


def strip_allowed(text):
    """Remove the clause-number letters, which are correct, and keep everything else."""
    text = CLAUSE_LETTER_ESCAPE_RE.sub("", text)
    text = CLAUSE_LETTER_RAW_RE.sub("", text)
    return text


def dxf_violations(path, user_strings=()):
    violations = []
    data_lines = []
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
        # Read the line the way a reader sees it, then take out what the run supplied. Whatever Arabic
        # is left after that is the app's, and that is the only Arabic this guard may call a violation.
        decoded = decode_escapes(value)
        cleaned = strip_allowed(decoded)
        if not (DXF_ESCAPE_RE.search(strip_allowed(value)) or RAW_ARABIC_RE.search(cleaned)):
            continue
        residual = strip_allowed(strip_user_data(decoded, user_strings))
        if RAW_ARABIC_RE.search(residual):
            violations.append((idx + 2, decoded.strip()[:160]))
        else:
            data_lines.append(idx + 2)
    return violations, data_lines, None


def pdf_violations(path, user_strings=()):
    if shutil.which("pdftotext") is None:
        return None, None, "pdftotext is not installed, so the text layer cannot be read"
    try:
        out = subprocess.run(
            ["pdftotext", "-q", str(path), "-"],
            capture_output=True, timeout=120, check=False,
        )
    except (OSError, subprocess.SubprocessError) as exc:
        return None, None, f"pdftotext failed: {exc}"
    if out.returncode != 0:
        return None, None, f"pdftotext exited {out.returncode}: {out.stderr.decode('utf-8', 'replace').strip()[:200]}"
    text = out.stdout.decode("utf-8", "replace")
    violations = []
    data_lines = []
    for line_no, line in enumerate(text.splitlines(), 1):
        cleaned = strip_allowed(line)
        if not RAW_ARABIC_RE.search(cleaned):
            continue
        if RAW_ARABIC_RE.search(strip_allowed(strip_user_data(line, user_strings))):
            violations.append((line_no, line.strip()[:160]))
        else:
            data_lines.append(line_no)
    return violations, data_lines, None


def check_file(path, user_strings=()):
    suffix = path.suffix.lower()
    if suffix == ".dxf":
        return dxf_violations(path, user_strings)
    if suffix == ".pdf":
        return pdf_violations(path, user_strings)
    return None, None, f"not a produced export this guard reads ({suffix or 'no suffix'})"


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
    args = list(argv)
    user_data_path = None
    if "--user-data" in args:
        i = args.index("--user-data")
        if i + 1 >= len(args):
            print("usage: --user-data takes the path of the list the harness wrote")
            return 2
        user_data_path = args[i + 1]
        del args[i:i + 2]
    if not args:
        print(__doc__.strip().splitlines()[0])
        print("usage: no_arabic_in_produced_exports.py [--user-data FILE] DIR_OR_FILE [...]")
        return 2

    user_strings = ()
    if user_data_path is not None:
        user_strings, error = read_user_data(user_data_path)
        if error is not None:
            print(f"UNREAD: {error}")
            return 2

    files = collect(args)
    if files is None:
        return 2
    if not files:
        print("UNREAD: no .dxf or .pdf files found in the given paths - nothing was examined")
        return 2

    total = 0
    data_total = 0
    unread = 0
    for path in files:
        violations, data_lines, error = check_file(path, user_strings)
        if error is not None:
            print(f"UNREAD: {path}: {error}")
            unread += 1
            continue
        if violations:
            print(f"FAIL: {path} prints Arabic in {len(violations)} place(s) that the app wrote:")
            for line_no, content in violations:
                print(f"  line {line_no}: {content}")
                print("            [app text: this Arabic is not a string the harness supplied as user data "
                      "for this run]")
            total += len(violations)
        if data_lines:
            # Not a violation, and said out loud rather than passed over: a reader who sees Arabic in the
            # log must be able to tell whether it came from a person's typing or from a string the app chose.
            print(f"  {path}: {len(data_lines)} line(s) printed Arabic the harness supplied as user data "
                  f"(line {', '.join(str(n) for n in data_lines)}) - printed as typed, not a violation")
            data_total += len(data_lines)

    print(f"Examined {len(files)} produced export file(s).")
    if unread:
        print(f"UNREAD FILES: {unread} - a file nobody read is not a clean file")
        return 2
    if total:
        print(f"TOTAL VIOLATIONS: {total} - all app text; "
              f"{data_total} line(s) of user data were read and allowed")
        return 1
    print("SUCCESS: no Arabic prose in the produced exports examined"
          + (f"; {data_total} line(s) printed Arabic the harness supplied as user data." if data_total else "."))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
