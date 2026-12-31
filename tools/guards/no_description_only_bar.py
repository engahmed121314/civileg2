#!/usr/bin/env python3
"""Guard: a bar row may not carry a description with no bar arrangement behind it.

Both bar-string implementations used to fall back to the row's description when the count and the spacing were zero:
ReinforcementBar.barString in CalculatorEngine, and ReinforcementResult.barString in the core entities. On the tank
rows that description is a bar string ("V: 5Ø12@200mm, H: ..."), so a row the engine never designed printed a
finished schedule; on the retaining wall and stair pages a spec of "None" printed the word None as a bar row.

The rule the two implementations now follow is that barString never reads description. This guard keeps the shape
that made the old fallback reachable from coming back: a construction may pass description only when it also passes
a count (numBars / numberOfBars), a spacing, or placeable = false with its reason in placementProblem.

Only named arguments are read. A row built entirely positionally is outside this guard, and no such construction
exists in main sources today - if one is added, the guard cannot see it and a reviewer has to.
"""
import re
import sys
from pathlib import Path

ROOTS = ("app/src/main", "core")
CTOR = re.compile(r"(?<!class )(?<![\w.])(ReinforcementBar|ReinforcementResult)\s*\(")
HAS_DESCRIPTION = re.compile(r"\bdescription\s*=")
HAS_COUNT = re.compile(r"\b(numBars|numberOfBars)\s*=")
HAS_SPACING = re.compile(r"\bspacing\s*=")
REFUSED = re.compile(r"\bplaceable\s*=\s*false")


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


def _body(text, start):
    """The argument list that opens at text[start] == '(', string-aware, or None when it never closes."""
    depth = 0
    i = start
    in_string = False
    while i < len(text):
        ch = text[i]
        if in_string:
            if ch == "\\":
                i += 2
                continue
            if ch == '"':
                in_string = False
        elif ch == '"':
            in_string = True
        elif ch == "'":
            # A char literal may hold a quote, and a parenthesis counter that reads it as a string never
            # closes the argument list - the construction then looks like it has no body at all.
            i = _skip_char(text, i)
            continue
        elif ch == "(":
            depth += 1
        elif ch == ")":
            depth -= 1
            if depth == 0:
                return text[start:i + 1]
        i += 1
    return None


def violations(text):
    """(line number, constructor) for every construction that passes a description and no arrangement."""
    found = []
    for m in CTOR.finditer(text):
        body = _body(text, m.end() - 1)
        if body is None:
            continue
        if not HAS_DESCRIPTION.search(body):
            continue
        if HAS_COUNT.search(body) or HAS_SPACING.search(body) or REFUSED.search(body):
            continue
        line = text.count("\n", 0, m.start()) + 1
        found.append((line, m.group(1)))
    return found


def main(argv=None):
    # --root points the scan at a tree that is not the repository this file lives in, which is the only way its own
    # zero-scan rule can be exercised: an import-only case test proves violations() and never the program CI starts.
    argv = list(sys.argv[1:] if argv is None else argv)
    root = Path(__file__).resolve().parents[2]
    if "--root" in argv:
        i = argv.index("--root")
        if i + 1 >= len(argv):
            print("usage: --root takes the path of the repository to read")
            return 2
        root = Path(argv[i + 1]).resolve()
        del argv[i:i + 2]
    problems = [f"ROOT {r}: no such directory - the scan would cover nothing there"
                for r in ROOTS if not (root / r).is_dir()]
    if problems:
        print("FAILED: the scan covers nothing, so a clean result would mean nothing")
        for b in problems:
            print("  " + b)
        return 1
    bad = {}
    read = 0
    for r in ROOTS:
        for p in sorted((root / r).rglob("*.kt")):
            read += 1
            hits = violations(p.read_text(encoding="utf-8", errors="ignore"))
            if hits:
                bad[str(p.relative_to(root))] = hits
    # A root that exists and holds no Kotlin file is the shape a misconfigured checkout takes, and it is
    # not exotic: the guard answered it with "no construction passes a description without a count" and
    # exited 0. The count is of files read, taken from the loop that reads them.
    #
    # This check was written before and never fired. It read
    #
    #     if not any((root / r).rglob("*.kt") for r in ROOTS):
    #
    # and rglob() returns a generator, which is always truthy, so any() was always True and the branch was
    # dead code with a passing test - a zero-scan check that could not scan. Counting what the loop read is
    # the version that can fail, and the case test's mutations are what prove it.
    if read == 0:
        print("FAILED: the scan covers nothing, so a clean result would mean nothing")
        print("  SCAN 0 Kotlin files under " + ", ".join(ROOTS)
              + " - a guard that read nothing is not a guard that found nothing")
        return 1
    if bad:
        print("Bar rows that pass a description with no count, no spacing and no refusal:")
        for f, hits in sorted(bad.items()):
            for line, ctor in hits:
                print("  %s:%d  %s(" % (f, line, ctor))
        print("\nA row with no bar arrangement must be built refused: placeable = false and placementProblem set.")
        return 1
    print("Bar rows: no construction passes a description without a count, a spacing or a refusal.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
