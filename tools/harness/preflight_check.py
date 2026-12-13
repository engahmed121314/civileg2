#!/usr/bin/env python3
"""Pre-flight over the files a patch touches, for the two mistakes a Kotlin slice cannot catch.

Why this exists, twice over:

  - @Parcelize. The slice harness stubs the annotation (see stubs() in beam-harness.sh), so a
    class annotated @Parcelize with no ": Parcelable" supertype compiles green in a slice and
    fails compileDebugKotlin in CI with "No 'Parcelable' supertype". That happened on the beam
    lane's six-commit branch and cost a whole CI dispatch.
  - A numeric character reference such as &#39; in a values string. aapt reports it as an invalid
    unicode escape sequence and refuses to flatten the file, and no Kotlin gate sees it. A bare
    apostrophe is the same class of mistake; resource_xml_check.py owns those rules across every
    values file, and this applies the same three to the lines a patch adds.

Usage:
  ./preflight_check.py <repo> [base]     # files changed base..working tree (base defaults to HEAD)
  ./preflight_check.py <repo> --all      # every tracked Kotlin file and values strings.xml

Exit 0 clean, 1 on any finding. One line per finding with file:line and what to write instead.
"""

from __future__ import annotations

import os
import re
import subprocess
import sys

PARCELIZE = re.compile(r"@Parcelize\b")
CLASS = re.compile(r"\b(?:data )?class (\w+)")
OK_ESCAPES = set("nt'\"\\@?u")
TAG = re.compile(r"<[^>]*>")


def _constructor_tail(text: str, start: int) -> str:
    """The text after the class name and its primary constructor, if it has one."""
    cm = CLASS.search(text, start)
    if not cm:
        return ""
    rest = text[cm.end():].lstrip()
    if not rest.startswith("("):
        return rest
    depth = 0
    for i, ch in enumerate(rest):
        if ch == "(":
            depth += 1
        elif ch == ")":
            depth -= 1
            if depth == 0:
                return rest[i + 1:].lstrip()
    return ""


def check_kotlin(path: str) -> list[str]:
    problems: list[str] = []
    with open(path, encoding="utf-8") as fh:
        text = fh.read()
    for m in PARCELIZE.finditer(text):
        line = text.count("\n", 0, m.start()) + 1
        cm = CLASS.search(text, m.end())
        name = cm.group(1) if cm else "?"
        tail = _constructor_tail(text, m.end())
        if not tail.startswith(": Parcelable"):
            problems.append(
                "%s:%d: %s is @Parcelize but its declaration does not start \": Parcelable\". "
                "@Parcelize generates the members; it does not add the supertype, and a slice "
                "stubbing the annotation will not tell you." % (path, line, name)
            )
    return problems


def string_line_problems(path: str, lineno: int, line: str) -> list[str]:
    """The three rules resource_xml_check.py applies to a values string, for one line."""
    problems: list[str] = []
    if "&#" in line:
        problems.append(
            "%s:%d: numeric character reference '&#...' - aapt rejects it as an invalid unicode "
            "escape. Write the character, escaping an apostrophe as \\'." % (path, lineno)
        )
    text = TAG.sub("", line)
    for i, ch in enumerate(text):
        if ch == "'" and (i == 0 or text[i - 1] != "\\"):
            problems.append("%s:%d: unescaped apostrophe - write \\' or quote the string" % (path, lineno))
            break
    for i, ch in enumerate(text):
        if ch != "\\":
            continue
        nxt = text[i + 1] if i + 1 < len(text) else ""
        if nxt == "u":
            if not re.match(r"u[0-9a-fA-F]{4}", text[i + 1:i + 6]):
                problems.append("%s:%d: \\u escape is not four hex digits" % (path, lineno))
        elif nxt not in OK_ESCAPES:
            problems.append("%s:%d: bare backslash is not an escape Android accepts" % (path, lineno))
    return problems


def added_lines(repo: str, rel: str, base: str | None) -> set[int]:
    """The line numbers this patch adds to rel, from a zero-context diff."""
    out = subprocess.run(
        ["git", "-C", repo, "diff", "-U0", base or "HEAD", "--", rel], capture_output=True, text=True
    ).stdout
    added: set[int] = set()
    for m in re.finditer(r"^@@ -\d+(?:,\d+)? \+(\d+)(?:,(\d+))? @@", out, re.M):
        start = int(m.group(1))
        count = int(m.group(2)) if m.group(2) is not None else 1
        added.update(range(start, start + count))
    return added


def check_strings(path: str, only_lines: set[int] | None) -> list[str]:
    problems: list[str] = []
    with open(path, encoding="utf-8") as fh:
        lines = fh.readlines()
    for lineno, line in enumerate(lines, 1):
        if only_lines is not None and lineno not in only_lines:
            continue
        problems.extend(string_line_problems(path, lineno, line))
    return problems


def changed_files(repo: str, base: str | None, all_files: bool) -> list[str]:
    if all_files:
        names = subprocess.run(["git", "-C", repo, "ls-files"], capture_output=True, text=True, check=True).stdout.split()
    else:
        names = subprocess.run(
            ["git", "-C", repo, "diff", "--name-only", base or "HEAD"], capture_output=True, text=True, check=True
        ).stdout.split()
        names += subprocess.run(
            ["git", "-C", repo, "ls-files", "--others", "--exclude-standard"], capture_output=True, text=True, check=True
        ).stdout.split()
    picked = []
    for n in names:
        if n.endswith(".kt"):
            picked.append(n)
        elif n.endswith("strings.xml") and (os.sep + "values") in (os.sep + n):
            picked.append(n)
    return picked


def main(argv: list[str]) -> int:
    if len(argv) < 2:
        print(__doc__.strip())
        return 2
    repo = argv[1]
    all_files = "--all" in argv[2:]
    base = next((a for a in argv[2:] if not a.startswith("--")), None)
    problems: list[str] = []
    files = changed_files(repo, base, all_files)
    for rel in files:
        path = os.path.join(repo, rel)
        if not os.path.exists(path):
            continue
        if rel.endswith(".kt"):
            problems.extend(check_kotlin(path))
        else:
            problems.extend(check_strings(path, None if all_files else added_lines(repo, rel, base)))
    if problems:
        print("pre-flight: %d problem(s) in %d changed file(s)" % (len(problems), len(files)))
        for p in problems:
            print("  " + p)
        return 1
    print("pre-flight: clean over %d changed file(s)" % len(files))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
