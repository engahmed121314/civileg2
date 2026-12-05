#!/usr/bin/env python3
"""Guard: every stair export path obtains its result from one place.

The sheet, the DXF, the PDF and the saved record all read the design through
StairViewModel.exportableDesign(). That function is the single decision about
whether a result may leave the engine at all: a failed calculation, or a case
the lane has no model for, comes back null there and every path refuses.

While a path reads the raw state directly, the refusal has to be repeated at
every new path, and the path that forgets is the one nobody tested. This guard
fails the build if the raw state is read anywhere except:

  - inside exportableDesign(), which is the decision;
  - as the argument of refuseFailedCalculation(...), which says why;
  - on the left of an assignment, which is a write and not a read.

Adding a path is expected. Adding a second way to obtain a result is not.
"""
import re
import sys
from pathlib import Path

VIEW_MODEL = Path("app/src/main/java/com/civileg/app/viewmodel/StairViewModel.kt")
DECISION = "exportableDesign"
REFUSAL = "refuseFailedCalculation"
RAW = "_result.value"


def decision_lines(lines):
    """Line numbers inside the body of exportableDesign()."""
    inside = set()
    depth = None
    for i, line in enumerate(lines, start=1):
        if depth is None:
            if re.search(r"\bfun\s+%s\s*\(" % DECISION, line):
                depth = 0
                inside.add(i)
                depth += line.count("{") - line.count("}")
                if depth <= 0 and "{" in line:
                    return inside
            continue
        inside.add(i)
        depth += line.count("{") - line.count("}")
        if depth <= 0:
            return inside
    return inside


def main():
    if not VIEW_MODEL.exists():
        print("guard: %s not found (run from the repository root)" % VIEW_MODEL)
        return 2
    lines = VIEW_MODEL.read_text(encoding="utf-8").splitlines()
    allowed = decision_lines(lines)
    problems = []
    for i, line in enumerate(lines, start=1):
        if RAW not in line or i in allowed:
            continue
        code = line.split("//", 1)[0]
        if re.search(r"%s\s*=[^=]" % re.escape(RAW), code):
            continue  # a write
        if re.search(r"%s\(\s*%s\s*\)" % (REFUSAL, re.escape(RAW)), code):
            continue  # the refusal says why
        problems.append((i, line.strip()))
    if problems:
        print("guard: a stair path reads the raw result instead of exportableDesign():")
        for i, text in problems:
            print("  %s:%d  %s" % (VIEW_MODEL, i, text))
        print("Use exportableDesign(); it is the one refusal every export path goes through.")
        return 1
    print("guard: every stair export path obtains its result from exportableDesign()")
    return 0


if __name__ == "__main__":
    sys.exit(main())
