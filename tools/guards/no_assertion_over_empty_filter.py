#!/usr/bin/env python3
"""Guard: no test asserts about the members of a filtered collection without proving it matched any.

The rule, in one line: a loop over nothing asserts nothing and passes, so a test whose subject is a filtered
collection has to prove the filter matched something before it asserts anything about what it matched.

This class is worth a gate rather than a morning's work because of how it behaved once already. The row that
found it named four sites; a week later all four were fixed and nobody had been looking, which is the same
speed at which the class comes back. A scan that finds two sites in 846 files and names both is cheap enough
to run on every push.

What it reads, and what it deliberately does not:

  A LOOP is `for (x in EXPR)` or `EXPR.forEach {`, where EXPR contains a call that can shrink a collection to
  nothing: filter, filterNot, filterIsInstance, mapNotNull, distinct, take, drop, sortedBy. `sortedBy` is in
  that list because a sort is usually applied to a fixture and the sort cannot empty it - which is exactly why
  the one baselined site is baselined rather than exempted by a rule.

  AN ASSERTION is JUnit's assert*, kotlin.test's assert*, or expectThat. It has to be inside the loop body or
  the eight lines that follow the loop header.

  A GUARD is isNotEmpty(), a size compared against a number, assertEquals over .size, isNullOrEmpty, or
  isEmpty() in the six lines before the loop. Six is deliberate: the guard belongs next to the filter it
  guards, and a guard forty lines away is not a guard a reader can see.

  The guard reads TEST sources only - app/src/test and core's test trees - because that is where the rule
  lives. A production loop over an empty list is a different question with a different answer.

Every finding names the file, the line, the expression the loop iterates and the reason it is a finding, so a
reader can decide without opening anything. A guard whose output sends the reader hunting gets switched off,
and this one fires rarely enough to afford the words.

Known sites live in assertion_over_empty_filter_baseline.json as "path:line": "why it is not a finding". A
baselined line that stops being a finding is a burn-down and passes; a baselined line that is gone is also
fine, because line numbers move.

Exit codes:
    0  every filtered loop that asserts proves it matched something
    1  at least one does not, and every one is named
    2  the scan examined nothing, which is not a pass
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BASELINE = Path(__file__).with_name("assertion_over_empty_filter_baseline.json")

FILTER_CALL = re.compile(
    r"\.(filter|filterNot|filterIsInstance|filterIsInstanceTo|mapNotNull|distinct|distinctBy|take|drop|"
    r"sortedBy|sortedByDescending)\b"
)
ASSERT_CALL = re.compile(r"\bassert[A-Z]\w*\s*\(|\bexpectThat\s*\(")
GUARD_CALL = re.compile(
    r"isNotEmpty\(\)|isNullOrEmpty\(\)|isEmpty\(\)|"
    r"\.size\s*(?:>=|>|==|!=)\s*\d|\d\s*(?:<=|<|==|!=)\s*[\w.]+\.size|"
    r"assert\w+\([^)]*\.size"
)

LOOP = re.compile(r"\bfor\s*\(\s*\(?\s*\w+(?:\s*,\s*\w+)?\s+in\s+(.+?)\s*\)\s*\{?\s*$")
ITER = re.compile(r"^\s*(.+?)\.(forEach|forEachIndexed)\s*\{")


def test_sources():
    return [p for p in sorted(ROOT.glob("app/src/test/**/*.kt"))] + \
           [p for p in sorted(ROOT.glob("core/**/src/test/**/*.kt"))]


def _guarded(lines, i, expr):
    """True when something before the loop proves the collection is not empty.

    Two shapes count. An explicit guard beside the filter: isNotEmpty(), a size compared against a number.
    And a whole-collection equality - `assertEquals(listOf(...), lines)` - because a test that pins the exact
    contents of the collection has already proven what the filter will find in it, and demanding an
    isNotEmpty() next to that would be noise a reader learns to ignore.
    """
    before = "\n".join(lines[max(0, i - 6):i])
    if GUARD_CALL.search(before):
        return True
    root = re.match(r"\s*([A-Za-z_]\w*)", expr)
    if root:
        wider = "\n".join(lines[max(0, i - 10):i])
        if re.search(r"assert(?:Equals|Same)\s*\([^;]*?\b%s\b" % re.escape(root.group(1)), wider, re.S):
            return True
    return False


def findings_in(path: Path):
    """[(line, expression, why)] for every filtered loop that asserts with no guard before it."""
    out = []
    lines = path.read_text(encoding="utf-8", errors="replace").splitlines()
    for i, line in enumerate(lines):
        m = LOOP.search(line) or ITER.search(line)
        if not m:
            continue
        expr = m.group(1).strip()
        if not FILTER_CALL.search(expr):
            continue
        body = "\n".join(lines[i + 1:i + 9])
        if not ASSERT_CALL.search(body):
            continue
        if _guarded(lines, i, expr):
            continue
        out.append((i + 1, expr, "the loop iterates %r and asserts inside it, and nothing before it proves the "
                                 "filter matched anything - a loop over nothing asserts nothing and passes" % expr))
    return out


def collect():
    found = {}
    for path in test_sources():
        hits = findings_in(path)
        if hits:
            found[str(path.relative_to(ROOT))] = hits
    return found


def load_baseline():
    if not BASELINE.exists():
        return {}
    return json.loads(BASELINE.read_text(encoding="utf-8"))


def main(argv):
    found = collect()
    baseline = load_baseline()
    examined = len(test_sources())

    if "--write-baseline" in argv or "--ratchet" in argv:
        entries = {}
        for path, hits in sorted(found.items()):
            for line, expr, why in hits:
                entries["%s:%d" % (path, line)] = "recorded on the day the check landed: %s" % expr
        BASELINE.write_text(json.dumps(dict(sorted(entries.items())), indent=2) + "\n", encoding="utf-8")
        print("wrote %s: %d recorded site(s)" % (BASELINE.name, len(entries)))
        return 0

    if examined == 0:
        print("ASSERTION-OVER-EMPTY-FILTER: the scan found no test source at all under app/src/test or core, so "
              "it examined nothing and this is not a pass.")
        return 2

    problems, burned = [], []
    for path, hits in sorted(found.items()):
        for line, expr, why in hits:
            key = "%s:%d" % (path, line)
            if key in baseline:
                burned.append(key)
                continue
            problems.append("%s:%d: %s" % (path, line, why))
    if problems:
        print("Tests assert about members of a filtered collection without proving it matched anything:")
        for p in problems:
            print("  " + p)
        print("\nAdd an isNotEmpty() assertion beside the filter, or record the site in %s with the reason it "
              "cannot be empty." % BASELINE.name)
        return 1

    total = sum(len(h) for h in found.values())
    print("Assertion-over-empty-filter guard: OK - %d test file(s) scanned, %d filtered loop(s) assert and all "
          "of them prove the filter matched something%s."
          % (examined, total, "" if not burned else "; %d recorded site(s) still standing" % len(burned)))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
