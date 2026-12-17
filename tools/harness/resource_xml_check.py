#!/usr/bin/env python3
"""Static check of every values strings.xml, before anything is compiled.

Why this exists: nothing in this harness parsed resource XML, so an unescaped apostrophe in a
string reached mergeFreeDebugResources and cost a whole CI dispatch, reporting nothing about
the code behind it. This is the cheap half of that check and it needs no Android tooling:
it flags the three mistakes that break resource compilation in practice, and names the
resource and the file. tools/guards/resource_strings_compile.py is the authoritative check
with the real aapt2; this one is here so a slice run catches the typo without it.

Flagged: an unescaped apostrophe, a \\u escape that is not four hex digits, and a bare
backslash that is not one of the escapes Android accepts.

XML comments are blanked before anything is read, and their line breaks are kept so a line number still
points at the line. A comment is not resource content: an apostrophe in one cannot break the merge, and a
<string> name written inside one is not the element the next line belongs to. Both of those were wrong
here - the comment above footing_punching_interior_only carries "footing's" and "engine's", and the check
reported it against frame_model_summary, the last name it had seen, failing the slice run before it
compiled anything.

  ./resource_xml_check.py <repo>
"""

from __future__ import annotations

import glob
import os
import re
import sys

OK_ESCAPES = set("nt'\"\\@?u")
TAG = re.compile(r"<[^>]*>")
NAME = re.compile(r"<(?:string|item)[^>]*name=\"([^\"]+)\"")
COMMENT = re.compile(r"<!--.*?-->", re.S)


def blank_comments(text: str) -> str:
    """Replace every XML comment with spaces, keeping the newlines so line numbers still line up."""
    return COMMENT.sub(lambda m: "".join("\n" if ch == "\n" else " " for ch in m.group(0)), text)


def check_file(path: str) -> list[str]:
    problems: list[str] = []
    name = ""
    with open(path, encoding="utf-8") as fh:
        text = blank_comments(fh.read())
        for lineno, line in enumerate(text.splitlines(), 1):
            found = NAME.search(line)
            if found:
                name = found.group(1)
            text = TAG.sub("", line)
            for i, ch in enumerate(text):
                if ch == "'" and (i == 0 or text[i - 1] != "\\"):
                    problems.append("%s:%d: %s: unescaped apostrophe" % (path, lineno, name or "?"))
                elif ch == "\\":
                    nxt = text[i + 1] if i + 1 < len(text) else ""
                    if nxt == "u":
                        if not re.match(r"[0-9a-fA-F]{4}", text[i + 2:i + 6]):
                            problems.append("%s:%d: %s: bad \\u escape" % (path, lineno, name or "?"))
                    elif nxt not in OK_ESCAPES:
                        problems.append("%s:%d: %s: bare backslash" % (path, lineno, name or "?"))
    return problems


def main() -> int:
    repo = sys.argv[1] if len(sys.argv) > 1 else "."
    files = sorted(glob.glob(os.path.join(repo, "app", "src", "main", "res", "values*", "strings.xml")))
    if not files:
        print("resource check: no strings.xml found under %s" % repo, file=sys.stderr)
        return 1
    problems: list[str] = []
    for f in files:
        problems.extend(check_file(f))
    print("resource check: %d file(s), %d problem(s)" % (len(files), len(problems)))
    for p in problems:
        print("  " + p)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
