#!/usr/bin/env python3
"""Guard: a results page renders a safety-check row, it does not build one or format its numbers.

The rule the safety card exists to enforce is that a check which did not run prints its reason and no numbers, and a
check that ran prints its numbers and no "did not run". That rule lives in one type,
`ui/compose/components/SafetyCheckRowModel.kt`: `CheckCardRow` is sealed, `cardRow()` and `verdictRow()` are the only
ways a check becomes a row, and the value/limit pair is formatted there.

A page that builds a row itself, or formats a check's numbers itself, can break the rule without touching the model -
which is exactly what the flat-slab, waffle-slab and column pages did: they printed `0.08 / 0.13` beside a check the
engine had marked as not assessed, and the third state never reached the screen.

So this guard fails when a file under ui/compose/screens:

  1. formats a check's numbers itself (calls `checkNumbers(` or the removed `checkRowText(`), or
  2. constructs a `CheckCardRow` case itself instead of calling the model's constructor, or
  3. formats a `value / limit` pair on a line that is also reading check fields.

The renderer obeys the same rule. `SharedComponents.SafetyCheckRow` used to take `(label, isSafe, detail)`, which is
the two-state shape: a page holding a check that did not run had nowhere to put that fact, so it passed a detail
string and the row read as a pass. The row now takes the model's row and renders all three states, and this guard
holds that shape in place:

  4. exactly one composable named `SafetyCheckRow` exists in the app, it lives in the shared components, and it takes
     a `CheckCardRow` parameter - a page that writes its own check-row renderer is flagged, whichever package it sits
     in, because that is how the third state got lost the first time;
  5. no call site passes the old two-state arguments (`label =`, `detail =`) to it.

What it does NOT catch: a page that builds a row through `verdictRow()` and then formats its own text around it, a row
whose numbers were already formatted somewhere else and arrive as a string, or a renderer with a different name. A
green run means no file in the app has the shapes above; it is not proof that every row on every page comes from the
model.
"""
import re
import sys
from pathlib import Path

ROOTS = ["app/src/main/java/com/civileg/app/ui/compose/screens"]
# Rules 4 and 5 cover the whole app: the shared renderer lives outside the screens package, and a second renderer is
# just as able to lose the third state from a package the screens scan does not reach.
APP_ROOT = "app/src/main/java"
SHARED_ROW_FILE = "app/src/main/java/com/civileg/app/ui/compose/components/SharedComponents.kt"
ROW_RENDERER = "fun SafetyCheckRow("
OLD_ROW_ARGUMENTS = ("label =", "detail =")
EXTS = {".kt"}
SKIP_DIRS = {"build", ".gradle", ".git"}

# 1. The formatter belongs to the row model.
FORMATTERS = ("checkNumbers(", "checkRowText(")

# 2. The row type's cases are built by the model, never by a page.
ROW_CONSTRUCTORS = ("CheckCardRow.Ran(", "CheckCardRow.DidNotRun(", "CheckCardRow.RanVerdict(")

# 3. A value/limit pair written out by hand, on a line that is also reading a check.
PAIR_FORMAT = re.compile(r"%\.[0-9]f\s*/\s*%[.0-9]*[fd]")
CHECK_TOKENS = ("safetyChecks", ".notAssessed", ".calculated", "it.passed", ".isSafe", ".limit")


def comment_line(text):
    stripped = text.strip()
    return stripped.startswith("//") or stripped.startswith("*") or stripped.startswith("/*")


def kotlin_files():
    for root in ROOTS:
        base = Path(root)
        if not base.exists():
            continue
        for path in base.rglob("*.kt"):
            if any(part in SKIP_DIRS for part in path.parts):
                continue
            yield path


def renderer_problems():
    """Rules 4 and 5: one check-row renderer, in the shared components, taking the model's row."""
    problems = []
    declarations = []
    for path in sorted(Path(APP_ROOT).rglob("*.kt")):
        if any(part in SKIP_DIRS for part in path.parts):
            continue
        text = path.read_text(encoding="utf-8", errors="replace")
        for lineno, line in enumerate(text.split("\n"), 1):
            if comment_line(line):
                continue
            if ROW_RENDERER in line:
                # Read the parameter list, which may run over the following lines.
                tail = text.split("\n")[lineno - 1:]
                params = "\n".join(tail)[:2000]
                params = params[: params.find(")") + 1] if ")" in params else params
                declarations.append((path, lineno, params))
            if "SafetyCheckRow(" in line and ROW_RENDERER not in line:
                if any(arg in line for arg in OLD_ROW_ARGUMENTS):
                    problems.append(
                        f"{path}:{lineno}: passes the old two-state arguments to SafetyCheckRow; "
                        f"pass a CheckCardRow from cardRow()/ranRow()/verdictRow()"
                    )
    if len(declarations) != 1:
        for path, lineno, _ in declarations:
            problems.append(
                f"{path}:{lineno}: declares a check-row renderer; there is exactly one, "
                f"{SHARED_ROW_FILE}, and it takes a CheckCardRow"
            )
        if not declarations:
            problems.append(f"no check-row renderer found in {APP_ROOT}; expected {SHARED_ROW_FILE}")
        return problems
    path, lineno, params = declarations[0]
    if str(path) != SHARED_ROW_FILE:
        problems.append(f"{path}:{lineno}: check-row renderer outside {SHARED_ROW_FILE}")
    if "CheckCardRow" not in params:
        problems.append(
            f"{path}:{lineno}: check-row renderer does not take a CheckCardRow, so a check that did not run "
            f"cannot reach it as one"
        )
    return problems


def main():
    problems = []
    scanned = 0
    for path in kotlin_files():
        scanned += 1
        for lineno, text in enumerate(path.read_text(encoding="utf-8", errors="replace").split("\n"), 1):
            if comment_line(text):
                continue
            for token in FORMATTERS:
                if token in text:
                    problems.append(
                        f"{path}:{lineno}: formats a check's numbers itself ({token}); "
                        f"render the row and use numbersText()"
                    )
            for token in ROW_CONSTRUCTORS:
                if token in text:
                    problems.append(
                        f"{path}:{lineno}: builds a safety-check row itself ({token}); "
                        f"use cardRow() or verdictRow() in SafetyCheckRowModel.kt"
                    )
            if PAIR_FORMAT.search(text) and any(token in text for token in CHECK_TOKENS):
                problems.append(
                    f"{path}:{lineno}: formats a check's value/limit pair itself; "
                    f"the pair is formatted once, in SafetyCheckRowModel.kt"
                )

    problems.extend(renderer_problems())

    if problems:
        print("A page builds or formats a safety-check row instead of rendering the shared model:")
        for problem in problems:
            print("  " + problem)
        print(f"\n{len(problems)} problem(s) in {scanned} file(s).")
        return 1

    print(f"OK: {scanned} screen file(s), no page builds or formats a safety-check row itself.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
