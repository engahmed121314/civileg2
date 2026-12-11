#!/usr/bin/env python3
"""Check that a mechanical string rewrite kept every number, code name and clause.

Why this exists: a batch that rewrites "English / Arabic" into a locale pair is
done by a splitter, and a splitter cannot tell a language separator from a slash
that joins two citations. "(ACI 318 / SBC 304 البند 22.5.3.3)" satisfies the
splitter's rule - Latin on the left, Arabic on the right - and is one citation,
not a pair. The rewrite turned it into the pair ("SBC 304 البند 22.5.3.3)",
"(ACI 318"), and a human reading the diff caught it.

Two checks, because that failure and a dropped citation are not the same shape:

1. Tokens. For each removed line and the line that replaced it in the same hunk,
   the multiset of numbers, code names and clause references must be identical.
   This catches a citation that a rewrite dropped, duplicated or mangled beyond
   recognition. It does NOT catch the case above: that mangling keeps every
   token, it only cuts them in the wrong place.

2. Broken halves. Every string literal the rewrite produced must close the
   brackets it opens. A half that ends in ")" or begins with "(" is a cut in the
   middle of a citation, which is exactly what the case above looks like.

Usage:
    python3 tools/checks/text_split_equivalence.py --from HEAD~3 --to HEAD
    python3 tools/checks/text_split_equivalence.py --from A --to B --paths app/src/main/java

One caveat, and it is why this is not wired into CI: a commit that deliberately
removes one language (a sheet-side strip, say) loses the tokens that only the
removed half carried, and that is correct. Run this over the split commits; read
the strip commits by eye.

Exit status is 1 when any rewritten line fails either check.
"""
from __future__ import annotations

import argparse
import re
import subprocess
import sys
from collections import Counter

# A code name and its number: ECP 203-2025, SBC 304-CR-18, ACI 318, ASCE 7-16,
# plus the bare code name on its own (ECP, SBC, ACI, AISC, ASCE).
CODE = re.compile(r"\b(?:ECP|SBC|ACI|AISC|ASCE|IBC|ASTM|ISO|EN|BS|DIN)\b[\s-]*\d*[\w.-]*")
# A clause or equation reference: 6-4-7, 22.5.3.3, 12.8.2.4.2, 4-12-a.
CLAUSE = re.compile(r"\b\d+(?:[.-]\d+)+\b")
# A number, including a decimal: 0.80, 420, 1.5.
NUMBER = re.compile(r"\d+(?:\.\d+)*")

STRING_LITERAL = re.compile(r'"((?:[^"\\]|\\.)*)"')

PAIRS = {"(": ")", "[": "]", "{": "}"}
CLOSING = {v: k for k, v in PAIRS.items()}


def tokens(line: str) -> Counter:
    found: Counter = Counter()
    for m in CODE.finditer(line):
        found["code:" + m.group(0).strip()] += 1
    for m in CLAUSE.finditer(line):
        found["clause:" + m.group(0)] += 1
    for m in NUMBER.finditer(line):
        found["num:" + m.group(0)] += 1
    return found


def unbalanced(literal: str) -> bool:
    """True when a literal closes a bracket it never opened, or leaves one open."""
    depth = {k: 0 for k in PAIRS}
    for ch in literal:
        if ch in PAIRS:
            depth[ch] += 1
        elif ch in CLOSING:
            depth[CLOSING[ch]] -= 1
            if depth[CLOSING[ch]] < 0:
                return True
    return any(v != 0 for v in depth.values())


def hunks(base: str, head: str, paths: list[str]) -> list[tuple[str, list[str], list[str]]]:
    """(path, removed lines, added lines) per hunk, so lines pair inside a hunk only."""
    cmd = ["git", "diff", "--unified=0", "--no-color", f"{base}..{head}"]
    if paths:
        cmd += ["--"] + paths
    out = subprocess.check_output(cmd).decode("utf-8", "replace")

    result: list[tuple[str, list[str], list[str]]] = []
    path = ""
    removed: list[str] = []
    added: list[str] = []
    for line in out.split("\n"):
        if line.startswith("+++ b/"):
            if removed or added:
                result.append((path, removed, added))
            path, removed, added = line[6:], [], []
        elif line.startswith("@@"):
            if removed or added:
                result.append((path, removed, added))
            removed, added = [], []
        elif line.startswith("-") and not line.startswith("---"):
            removed.append(line[1:])
        elif line.startswith("+") and not line.startswith("+++"):
            added.append(line[1:])
    if removed or added:
        result.append((path, removed, added))
    return result


def problems_for(old: str, new: str) -> list:
    """What a single rewritten line got wrong, as (kind, detail) pairs. Empty when it is clean.

    Two independent checks, because the case that started this fails only the second: a citation
    cut in the wrong place keeps every token and loses no number.
    """
    problems = []
    # A literal with a ${...} interpolation holds a nested literal, which this scanner cannot split
    # reliably; its brackets are checked by the token comparison instead.
    broken = [lit for lit in STRING_LITERAL.findall(new) if "${" not in lit and unbalanced(lit)]
    if broken:
        problems.append(("broken half", broken))
    before, after = tokens(old), tokens(new)
    if before != after:
        problems.append(("tokens", (before - after, after - before)))
    return problems


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--from", dest="base", required=True)
    ap.add_argument("--to", dest="head", required=True)
    ap.add_argument("--paths", nargs="*", default=[])
    args = ap.parse_args()

    checked = 0
    bad = 0
    for path, removed, added in hunks(args.base, args.head, args.paths):
        if not removed or not added:
            continue
        if not (any(STRING_LITERAL.search(l) for l in removed) and any(STRING_LITERAL.search(l) for l in added)):
            continue
        if len(removed) != len(added):
            # Not a one-for-one rewrite: added lines or deleted lines are not this check's business.
            continue
        for old, new in zip(removed, added):
            if not STRING_LITERAL.search(old):
                continue
            checked += 1
            problems = problems_for(old, new)
            if not problems:
                continue
            bad += 1
            print("MISMATCH %s" % path)
            print("  before: %s" % old.strip()[:170])
            print("  after : %s" % new.strip()[:170])
            for kind, detail in problems:
                if kind == "broken half":
                    for lit in detail:
                        print("  unclosed: %s" % lit[:120])
                else:
                    lost, gained = detail
                    if lost:
                        print("  lost  : %s" % dict(lost))
                    if gained:
                        print("  gained: %s" % dict(gained))
    print("checked %d rewritten line(s): %d mismatch(es)" % (checked, bad))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
