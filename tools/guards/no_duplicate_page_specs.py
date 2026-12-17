#!/usr/bin/env python3
"""Guard: every page id appears once in the artifact test's two `when` tables.

A Kotlin `when` takes the first branch that matches. A second branch carrying the same literal
key compiles, reads as live, and never runs - so every edit made to it is silently discarded, and
the file looks like it says something it does not.

That is not hypothetical. steel, wind_load and concrete_mix were each listed twice in specFor().
The hub the two tools pages needed was added to the second copy, the run failed exactly as it had
before the fix, and the file read as though the fix was in place. A guard costs less than that run.

Two tables are checked, because both are keyed by the same page ids and both would fail the same way:

  specFor(id)        the page id to its PageSpec
  page()'s when      the page id to the case that runs

Usage:
    python tools/guards/no_duplicate_page_specs.py [FILE]

Exit codes:
    0  no duplicate keys
    1  a duplicate key was found
    2  the file could not be read, or a table was not found (a table nobody read is not a clean table)
"""
import re
import sys
from pathlib import Path

DEFAULT_FILE = "app/src/androidTest/java/com/civileg/app/PageArtifactTest.kt"
KEY_RE = re.compile(r'^\s*"([a-z0-9_]+)"\s*->')


def table_keys(lines, start_re):
    """The literal keys of the `when` block that begins at the first line matching start_re."""
    for i, line in enumerate(lines):
        if start_re.search(line):
            depth = line.count("{") - line.count("}")
            keys = []
            for j in range(i + 1, len(lines)):
                inner = lines[j]
                depth += inner.count("{") - inner.count("}")
                m = KEY_RE.match(inner)
                if m:
                    keys.append((m.group(1), j + 1))
                if depth <= 0:
                    return keys, i + 1
            return keys, i + 1
    return None, None


def duplicates(keys):
    seen, out = {}, []
    for key, line in keys:
        if key in seen:
            out.append((key, seen[key], line))
        else:
            seen[key] = line
    return out


def main(argv):
    path = Path(argv[1] if len(argv) > 1 else DEFAULT_FILE)
    if not path.exists():
        print("UNREAD: %s does not exist" % path)
        return 2
    lines = path.read_text(encoding="utf-8").split("\n")

    problems = 0
    for label, pattern in (
        ("specFor", re.compile(r"private fun specFor\(id: String\): PageSpec = when \(id\)")),
        ("page()", re.compile(r"when \(page\) \{")),
    ):
        keys, at = table_keys(lines, pattern)
        if keys is None:
            print("UNREAD: no %s table found in %s" % (label, path))
            return 2
        dups = duplicates(keys)
        for key, first, second in dups:
            print("%s: page id '%s' is listed twice - line %d and line %d" % (label, key, first, second))
        problems += len(dups)

    if problems:
        print("\nA duplicate key is dead code: the first branch wins and the second never runs.")
        return 1
    print("Page spec tables: OK - every page id appears once in specFor and once in page()")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
