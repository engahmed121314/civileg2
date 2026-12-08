#!/usr/bin/env python3
"""Guard: the wall-opening sheet and report are fed from the design, never from parsed screen fields.

WallOpeningScreen used to pass `field.toDoubleOrNull() ?: <literal>` into both
ProfessionalWallOpeningDrawing( and viewModel.exportToPdf( - twelve arguments in the drawing call
and twelve in the export call. A field cleared or unparsable at export time was therefore replaced
by a default (wall 3000 x 250, opening 1000 x 2000 at 800, length 5000, fcu 25, fy 360, cover 25),
and the sheet printed a wall the user never designed. The result now carries the inputs the engine
ran on, and both surfaces read them.

What this checks: inside each call to ProfessionalWallOpeningDrawing( and each export call in the
wall-opening screen and view model, no argument passes a parsed field with a numeric fallback.
What it does not check: that the values reaching the sheet are the design's own. The unit tests do
that; this guard only keeps the re-parse from coming back.

Exit codes: 0 clean, 1 for an offending argument, and 1 when it found no call site to examine - a
guard that examined nothing has not checked the code and must not report OK.
"""
import re
import sys
from pathlib import Path

TARGETS = (
    "app/src/main/java/com/civileg/app/ui/compose/screens/WallOpeningScreen.kt",
    "app/src/main/java/com/civileg/app/viewmodel/WallOpeningViewModel.kt",
)
MARKERS = ("ProfessionalWallOpeningDrawing(", "exportToPdf(")
FALLBACK = re.compile(r"toDoubleOrNull\(\)\s*\?:\s*-?\d[\d.]*")


def call_spans(text, marker):
    """Every (start, end) of a call to [marker], paren-balanced and string-aware."""
    spans = []
    start = 0
    while True:
        i = text.find(marker, start)
        if i < 0:
            return spans
        # A definition (fun exportToPdf() is not a call site and has no arguments to check.
        if text[max(0, i - 4):i] == "fun ":
            start = i + len(marker)
            continue
        k = i + len(marker) - 1
        depth = 0
        in_str = False
        while k < len(text):
            c = text[k]
            if in_str:
                if c == "\\":
                    k += 2
                    continue
                if c == '"':
                    in_str = False
            elif c == '"':
                in_str = True
            elif c == "(":
                depth += 1
            elif c == ")":
                depth -= 1
                if depth == 0:
                    spans.append((i, k + 1))
                    start = k + 1
                    break
            k += 1
        else:
            return spans


def main():
    examined = 0
    offenders = []
    for target in TARGETS:
        path = Path(target)
        if not path.exists():
            print(f"FAIL: {target} is missing, so this guard examined nothing")
            return 1
        text = path.read_text(encoding="utf-8", errors="replace")
        for marker in MARKERS:
            for a, b in call_spans(text, marker):
                examined += 1
                for m in FALLBACK.finditer(text[a:b]):
                    line = text.count("\n", 0, a + m.start()) + 1
                    offenders.append(f"{target}:{line}: {marker} takes a parsed field with a numeric fallback ({m.group(0)})")
    if examined == 0:
        print("FAIL: no call site was found to examine, so this guard checked nothing")
        return 1
    for line in offenders:
        print(line)
    print(f"examined {examined} call site(s); {len(offenders)} argument(s) substitute a default for a design value")
    return 1 if offenders else 0


if __name__ == "__main__":
    sys.exit(main())
