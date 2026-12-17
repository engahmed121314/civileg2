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

It reads element text and attribute values, and it does not read comment bodies: an apostrophe
in prose between <!-- and --> is not a resource, and flagging it made this check exit 3 on a
strings file that compiles - a scanner standing in for the thing it claimed to check. A string
wrapped whole in double quotes is accepted, because aapt accepts an apostrophe there, and a
problem names the resource that encloses it rather than a name carried over from an earlier
match.

  ./resource_xml_check.py <repo>
"""

from __future__ import annotations

import glob
import os
import re
import sys

OK_ESCAPES = set("nt'\"\\@?u")
COMMENT = re.compile(r"<!--.*?-->", re.S)
START_TAG = re.compile(r"<([A-Za-z_][\w.:-]*)((?:\s+[\w.:-]+\s*=\s*\"[^\"]*\")*)\s*/?>")
ATTR = re.compile(r"([\w.:-]+)\s*=\s*\"([^\"]*)\"")
NAMED = ("string", "item")


def blank_comments(text: str) -> str:
    """Replace comment bodies with spaces, keeping newlines so line numbers do not move."""
    def blank(m: re.Match) -> str:
        return "".join(ch if ch == "\n" else " " for ch in m.group(0))
    return COMMENT.sub(blank, text)


def scan(text: str, quoted: bool) -> list[tuple[int, str]]:
    """(offset, message) for each problem in a run of resource text or an attribute value."""
    found: list[tuple[int, str]] = []
    if quoted:
        stripped = text.strip()
        if len(stripped) > 1 and stripped.startswith('"') and stripped.endswith('"'):
            return found
    for i, ch in enumerate(text):
        if ch == "'" and (i == 0 or text[i - 1] != "\\"):
            found.append((i, "unescaped apostrophe"))
        elif ch == "\\":
            nxt = text[i + 1] if i + 1 < len(text) else ""
            if nxt == "u":
                if not re.match(r"[0-9a-fA-F]{4}", text[i + 2:i + 6]):
                    found.append((i, "bad \\u escape"))
            elif nxt not in OK_ESCAPES:
                found.append((i, "bare backslash"))
    return found


def check_file(path: str) -> list[str]:
    problems: list[str] = []
    with open(path, encoding="utf-8") as fh:
        raw = fh.read()
    text = blank_comments(raw)
    line_starts = [0] + [m.end() for m in re.finditer("\n", text)]

    def line_of(offset: int) -> int:
        lo, hi = 0, len(line_starts) - 1
        while lo < hi:
            mid = (lo + hi + 1) // 2
            if line_starts[mid] <= offset:
                lo = mid
            else:
                hi = mid - 1
        return lo + 1

    stack: list[tuple[str, str]] = []  # (element, resource name or "")

    def current_name() -> str:
        for _element, resource in reversed(stack):
            if resource:
                return resource
        return "?"

    pos = 0
    while True:
        lt = text.find("<", pos)
        if lt == -1:
            break
        body = text[pos:lt]
        for off, message in scan(body, quoted=True):
            problems.append("%s:%d: %s: %s" % (path, line_of(pos + off), current_name(), message))
        if text.startswith("</", lt):
            close = text.find(">", lt)
            if close == -1:
                break
            if stack:
                stack.pop()
            pos = close + 1
            continue
        if text.startswith("<?", lt) or text.startswith("<!", lt):
            close = text.find(">", lt)
            pos = len(text) if close == -1 else close + 1
            continue
        tag = START_TAG.match(text, lt)
        if not tag:
            pos = lt + 1
            continue
        attrs = dict(ATTR.findall(tag.group(2) or ""))
        for key, value in attrs.items():
            if key == "name":
                continue
            for off, message in scan(value, quoted=False):
                problems.append("%s:%d: %s: %s (in attribute %s)"
                                % (path, line_of(tag.start() + off),
                                   attrs.get("name") or current_name(), message, key))
        if not tag.group(0).rstrip().endswith("/>"):
            stack.append((tag.group(1), attrs.get("name", "")))
        pos = tag.end()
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
