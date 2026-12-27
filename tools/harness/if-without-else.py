#!/usr/bin/env python3
"""Point at an `if` that has no `else` where Kotlin may need one, on a box with no classpath.

Kotlin requires both branches when an `if` is used as an expression, and the error only
appears once the surrounding types resolve:

    fun f(x: Int) = listOfNotNull(
        if (x > 0)
            "positive",        // error: 'if' must have both main and 'else' branches
        "done"
    )

On a machine without the Android SDK, kotlinc reports the project's own types as unresolved
and stops before it reaches that check, so a single-file parse of a ViewModel reports the
same errors whether the fault is there or not. Measured, not assumed: a patch with the fault
and the same file without it parse identically. This tool looks for the shape instead of
compiling it, which needs no classpath and takes about forty milliseconds.

TWO THINGS TO KNOW BEFORE TRUSTING IT.

  - It flags correct code. `if (x == null) return` is an `if` with no `else`, and a tree has
    hundreds of them. The output is a pointer to a line a person then reads, never a verdict,
    and it is deliberately not wired into any gate: a check that cries wolf on every
    early-return guard would be excused on its first run, and an excused gate protects nothing.
  - A clean run is not a compile. It says this one shape is absent from the files it read. It
    says nothing about names, arities, members or types. Where the dependency closure is pure
    Kotlin, compile it with tools/harness/beam-harness.sh; where it is not, say in the patch
    message that no compiler covered the file.

Usage:
  python3 tools/harness/if-without-else.py <file.kt> [file.kt ...]

Exit: 0 the files were read and the findings are printed, 2 a file could not be read. There is
no exit code for "found something", on purpose: the finding is the output, not a status.
"""
import re
import sys

# How many lines after the `if (...)` a companion `else` may sit on. Kotlin allows the else on
# the line of the closing branch, so the window is deliberately short: a wider one starts
# matching the next statement's else and quietly stops reporting the fault it exists for.
WINDOW = 4

IF_LINE = re.compile(r"^if\s*\(.*\)\s*$")


def scan(path):
    try:
        with open(path, encoding="utf-8", errors="replace") as fh:
            lines = fh.read().split("\n")
    except OSError as e:
        print("%s: cannot read: %s" % (path, e), file=sys.stderr)
        return None
    findings = []
    for i, line in enumerate(lines):
        if not IF_LINE.match(line.strip()):
            continue
        window = " ".join(lines[i:i + WINDOW])
        if "else" not in window:
            findings.append((i + 1, line.strip()))
    return findings


def main(argv):
    if not argv:
        print(__doc__.strip().split("\n\n")[0], file=sys.stderr)
        print("usage: if-without-else.py <file.kt> [...]", file=sys.stderr)
        return 2
    total = 0
    unreadable = 0
    for path in argv:
        findings = scan(path)
        if findings is None:
            unreadable += 1
            continue
        for line_no, text in findings:
            total += 1
            print("%s:%d: if with no else within %d lines - read it, and if it is used as an "
                  "expression Kotlin will not compile it: %s" % (path, line_no, WINDOW, text))
        print("%s: %d suspect line(s)" % (path, len(findings)))
    print("total: %d suspect line(s). This is a pointer, not a verdict: correct early-return "
          "guards are flagged too. A clean run is not a compile." % total)
    return 2 if unreadable else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
