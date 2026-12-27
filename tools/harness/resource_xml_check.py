#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""Static check of every values strings.xml, before anything is compiled.

Why this exists: nothing in this harness parsed resource XML, so an unescaped apostrophe in a
string reached mergeFreeDebugResources and cost a whole CI dispatch, reporting nothing about
the code behind it. This is the cheap half of that check and it needs no Android tooling:
it flags the three mistakes that break resource compilation in practice, and names the
resource and the file. tools/guards/resource_strings_compile.py is the authoritative check
with the real aapt2; this one is here so a slice run catches the typo without it.

Flagged, in the body of a <string> or an <item> only: an unescaped apostrophe, a \\u escape that
is not four hex digits, and a bare backslash that is not one of the escapes Android accepts.

Two places an apostrophe is legal, and neither is a defect:

  - an XML comment. AAPT2 resolves no resource from a comment, so a commented-out sentence with an
    apostrophe compiles. This check used to scan every line as text and fail the file for one, and
    it failed current master at app/src/main/res/values/strings.xml:4268-4269 while the resource
    merge compiled that same file green - a false failure, which teaches whoever hits it to edit
    the comment to satisfy the check.
  - a body wrapped in double quotes. AAPT2 reads that form literally, apostrophes and all.

XML comments are stripped before the bodies are read, with their newlines kept so a line number is
still the line it names. The file is read once rather than line by line, so a body that wraps over
several lines is read whole.

  ./resource_xml_check.py <repo>
  ./resource_xml_check.py --self-test      the six shapes above, in a temporary tree
"""

from __future__ import annotations

import glob
import os
import re
import sys
import tempfile

OK_ESCAPES = set("nt'\"\\@?u")
TAG = re.compile(r"<[^>]*>")
COMMENT = re.compile(r"<!--.*?-->", re.S)
ELEMENT = re.compile(r"<(string|item)\b([^>]*)>(.*?)</\1>", re.S)
NAME = re.compile(r"name=\"([^\"]+)\"")


def _blank(match: "re.Match[str]") -> str:
    """The comment's own newlines, so a line number after it still counts the same lines."""
    return "\n" * match.group(0).count("\n")


def check_file(path: str) -> list[str]:
    problems: list[str] = []
    with open(path, encoding="utf-8") as fh:
        raw = fh.read()
    text = COMMENT.sub(_blank, raw)

    def line_of(offset: int) -> int:
        return text.count("\n", 0, offset) + 1

    for element in ELEMENT.finditer(text):
        found = NAME.search(element.group(2))
        name = found.group(1) if found else "?"
        body = element.group(3)
        start = element.start(3)
        stripped = body.strip()
        # AAPT2 reads a double-quoted body literally, apostrophes and all.
        wrapped = len(stripped) >= 2 and stripped.startswith('"') and stripped.endswith('"')
        # Inner markup (<b>, <xliff:g>, ...) is not text; blanked at the same length so an index in `value`
        # is an index in `body`, and the line a problem is reported on is the line it is on.
        value = TAG.sub(lambda m: " " * len(m.group(0)), body)
        for i, ch in enumerate(value):
            if ch == "'":
                if i > 0 and value[i - 1] == "\\":
                    continue
                if wrapped:
                    continue
                problems.append("%s:%d: %s: unescaped apostrophe" % (path, line_of(start + i), name))
            elif ch == "\\":
                nxt = value[i + 1] if i + 1 < len(value) else ""
                if nxt == "u":
                    if not re.match(r"[0-9a-fA-F]{4}", value[i + 2:i + 6]):
                        problems.append("%s:%d: %s: bad \\u escape" % (path, line_of(start + i), name))
                elif nxt not in OK_ESCAPES:
                    problems.append("%s:%d: %s: bare backslash" % (path, line_of(start + i), name))
    return problems


def check_repo(repo: str) -> tuple[int, list[str]]:
    files = sorted(glob.glob(os.path.join(repo, "app", "src", "main", "res", "values*", "strings.xml")))
    problems: list[str] = []
    for f in files:
        problems.extend(check_file(f))
    return len(files), problems


def main() -> int:
    args = sys.argv[1:]
    if args and args[0] == "--self-test":
        return self_test()
    repo = args[0] if args else "."
    count, problems = check_repo(repo)
    if not count:
        print("resource check: no strings.xml found under %s" % repo, file=sys.stderr)
        return 1
    print("resource check: %d file(s), %d problem(s)" % (count, len(problems)))
    for p in problems:
        print("  " + p)
    return 1 if problems else 0


def _tree(root: str, body: str) -> str:
    """A repo shaped like this one, holding one strings.xml with `body` in it."""
    values = os.path.join(root, "app", "src", "main", "res", "values")
    os.makedirs(values, exist_ok=True)
    path = os.path.join(values, "strings.xml")
    with open(path, "w", encoding="utf-8") as fh:
        fh.write('<?xml version="1.0" encoding="utf-8"?>\n<resources>\n' + body + "</resources>\n")
    return path


def self_test() -> int:
    """The shapes this check has to get right, including the one that failed master.

    A check that cannot fail is worth nothing, and a check that fails a file the build accepts is
    worse than nothing: both directions are cases here, so neither can be lost in a later edit.
    """
    cases = [
        # (name, strings.xml body, problems expected)
        ("comment with an apostrophe", '    <!-- Scope of the isolated footing\'s punching check. -->\n', 0),
        ("comment over two lines", '    <!-- A sentence with an apostrophe\n         and the footing\'s other half. -->\n', 0),
        ("quoted body with an apostrophe", '    <string name="a">"Don\'t"</string>\n', 0),
        ("escaped apostrophe", '    <string name="a">Don\\\'t</string>\n', 0),
        ("apostrophe outside any element", "    <!-- x -->\n    it's not in a value\n", 0),
        ("unescaped apostrophe in a value", '    <string name="a">Don\'t</string>\n', 1),
        ("bare backslash in a value", '    <string name="a">50\\d</string>\n', 1),
        ("bad \\u escape in a value", '    <string name="a">\\u12 mm</string>\n', 1),
        ("apostrophe in an item", '    <plurals name="p">\n        <item quantity="one">Don\'t</item>\n    </plurals>\n', 1),
    ]
    ok = True
    with tempfile.TemporaryDirectory() as td:
        for i, (name, body, want) in enumerate(cases):
            root = os.path.join(td, "case%d" % i)
            path = _tree(root, body)
            got = len(check_file(path))
            status = "ok" if got == want else "FAIL"
            if got != want:
                ok = False
            print("self-test %s: %s (%d problem(s), wanted %d)" % (name, status, got, want))
        # The line number has to survive a stripped comment: the failing value sits on line 5 here, below a
        # two-line comment, and a check that reported line 2 would send a reader to the wrong line.
        root = os.path.join(td, "lines")
        path = _tree(root, '    <!-- one\n         two -->\n    <string name="a">Don\'t</string>\n')
        reported = [p.split(":")[1] for p in check_file(path)]
        wanted = ["5"]
        status = "ok" if reported == wanted else "FAIL"
        if reported != wanted:
            ok = False
        print("self-test line number past a comment: %s (reported %s, wanted %s)"
              % (status, reported, wanted))
    print("self-test: " + ("all cases as expected" if ok else "a case did not behave"))
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
