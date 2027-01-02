#!/usr/bin/env python3
"""Fail when a CalculatorEngine.designColumn call site in main code does not state its cover.

The cover a column is designed on decides the capacity, the steel and every quantity that comes off it, and the engine
takes it as a parameter that defaults to null. A null is not a wrong answer by itself - the plan genuinely has no
exposure class to give - but an omitted argument and a stated null read the same at the call site, so a caller that
forgot is indistinguishable from a caller that decided. This guard makes the difference mechanical: every call site has
to name the parameter.

What counts as a call site: a `designColumn(` in app/src/main/java that is not a declaration and whose arguments carry a
`code =` argument. That is what separates CalculatorEngine.designColumn - which takes a DesignCode - from
SBCSteelDesignEngine.designColumn, which takes a steel section and a grade and has no cover to state.

This is a guard rather than a signature change on purpose: requiring the parameter would edit every test that calls
designColumn, which teaches that null is the normal answer and buries the one call site the change is about.

Usage: column_cover_call_sites.py [--root .]
Exit 0 when every call site states ecpCover; exit 1 naming each one that does not; exit 2 when no call site was found,
because a guard that measured nothing must not read as a pass.
"""
import os
import re
import sys

MAIN = os.path.join("app", "src", "main", "java")


def call_sites(path):
    """Yield (line_number, argument_text) for every designColumn call in one file."""
    text = open(path, encoding="utf-8", errors="replace").read()
    for m in re.finditer(r"designColumn\s*\(", text):
        # a declaration is `fun designColumn(` - not a call site
        head = text[max(0, m.start() - 8):m.start()]
        if head.rstrip().endswith("fun"):
            continue
        i = m.end() - 1
        depth = 0
        for j in range(i, len(text)):
            if text[j] == "(":
                depth += 1
            elif text[j] == ")":
                depth -= 1
                if depth == 0:
                    yield text[:m.start()].count("\n") + 1, text[i + 1:j]
                    break


def main(argv):
    root = "."
    if "--root" in argv:
        root = argv[argv.index("--root") + 1]
    checked = 0
    failures = []
    for base, _, files in os.walk(os.path.join(root, MAIN)):
        for name in files:
            if not name.endswith(".kt"):
                continue
            path = os.path.join(base, name)
            for line, args in call_sites(path):
                if not re.search(r"\bcode\s*=", args):
                    continue          # not CalculatorEngine.designColumn
                checked += 1
                if not re.search(r"\becpCover\s*=", args):
                    failures.append(f"{os.path.relpath(path, root)}:{line}")
    for f in failures:
        print(f"FAIL {f}: designColumn call does not state ecpCover")
    print(f"Column cover call sites: {checked} checked, {len(failures)} without a stated cover")
    if checked == 0:
        print("FAIL: no CalculatorEngine.designColumn call site found - the guard measured nothing")
        return 2
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
