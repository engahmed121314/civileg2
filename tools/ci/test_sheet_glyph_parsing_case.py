#!/usr/bin/env python3
"""The two sheet-text readers must not report their own blind spot as a defect on the sheet.

Run 50076330753 on the stair page failed both of them on a sheet whose PDF carries every bar it should:

  - check-sheet-glyphs.py required a line to BE a callout, so "Main reinforcement: 8 Ø12 @ 125 mm
    (905 mm²/m);" was read as a callout that had lost its shape, and a sheet with four correct
    callouts was reported as printing none.
  - check-clause-shape.py compared (count, size) pairs between the drawing and the report, so a
    drawing that states 31 bars in total and a report that states the same steel as 8 per metre
    was reported as "the diameter sign was lost between the two files". It was not: both files
    print the sign.

This runs both readers over those exact strings and requires the outcomes above, then requires the
real defect to still be caught: a callout with no diameter sign at all, and a bar size the report
never prints.

Run: python3 tools/ci/test_sheet_glyph_parsing_case.py
"""
import importlib.util
import sys
from pathlib import Path

HERE = Path(__file__).parent


def load(name):
    spec = importlib.util.spec_from_file_location(name.replace("-", "_"), HERE / (name + ".py"))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


glyphs = load("check-sheet-glyphs")
shape = load("check-clause-shape")

# The stair sheet's own strings, verbatim from the two files run 50076330753 produced.
LABELLED_PDF = [
    "Main reinforcement: 8 Ø12 @ 125 mm (905 mm²/m);",
    "Distribution: 4 Ø8 @ 250 mm (201 mm²/m) — ≥ 20% of",
    "at supports: 5 Ø10 @ 200 mm (393 mm²/m) per Eq. 6-2;",
    "Top steel at supports                    5 Ø10 @ 200 mm (provided 393 / required 376 mm²/m)",
]
LABELLED_DXF = [
    "Main reinforcement: 8 %%c12 @ 125 mm (905 mm\\U+00B2/m)",
    "Distribution: 4 %%c8 @ 250 mm (201 mm\\U+00B2/m) \\U+2014 \\U+2265 20% of main and \\U+2265 4 bars/m",
    "Top steel at supports: 5 %%c10 @ 200 mm (393 mm\\U+00B2/m) per Eq. 6-2; extension into",
]
DRAWING_TOTAL = "MAIN 31%%c12, SPACING 125 mm"
# The reader takes a DXF stream of code/value pairs, so the drawing text is carried the way a file carries it.
DRAWING_DXF = "0\nTEXT\n1\n" + DRAWING_TOTAL + "\n"

failures = []


def expect(condition, message):
    if not condition:
        failures.append(message)


# 1. A labelled sentence is a callout, and the sheet is not reported as having none.
problems, count = glyphs.check("pdf", LABELLED_PDF, glyphs.CALL_OUT_PDF, forbid_escapes=True)
expect(problems == [], "a labelled callout sentence must parse, got: " + repr(problems))
expect(count == 4, "the four labelled PDF callouts must count as four, got %d" % count)
problems, count = glyphs.check("dxf", LABELLED_DXF, glyphs.CALL_OUT_DXF, forbid_escapes=False)
expect(problems == [], "a labelled DXF callout sentence must parse, got: " + repr(problems))
expect(count == 3, "the three labelled DXF callouts must count as three, got %d" % count)

# 2. A callout that really lost its diameter sign is still caught, and is reported as unparsed.
problems, count = glyphs.check("pdf", ["3214 @ 250mm"], glyphs.CALL_OUT_PDF, forbid_escapes=True)
expect(count == 0, "a callout with no diameter sign must not count as a callout")
expect(any("unparsed" in p for p in problems), "a callout with no diameter sign must be reported as unparsed, got: " + repr(problems))

# 3. The same steel counted two ways is not a lost diameter sign.
pdf_text = "\n".join(LABELLED_PDF)
problems, printed, found = shape.cross_check(pdf_text, DRAWING_DXF)
expect(problems == [], "31 bars in the drawing against 8 per metre in the report must not be a problem, got: " + repr(problems))

# 4. A bar size the report never prints is still a lost diameter sign, and it is named.
problems, printed, found = shape.cross_check("Distribution: 4 Ø8 @ 250 mm", DRAWING_DXF)
expect(any("diameter 12" in p and "lost" in p for p in problems), "a bar size the report never prints must be reported as a lost sign, got: " + repr(problems))

# 5. Text the reader cannot parse is reported as unparsed, not as a callout missing from the drawing.
problems, printed, found = shape.cross_check("Main steel: 8 x 12 @ 125 mm", DRAWING_DXF)
expect(any("unparsed" in p for p in problems), "unreadable PDF text must be reported as unparsed, got: " + repr(problems))

if failures:
    print("FAILED")
    for failure in failures:
        print("  " + failure)
    sys.exit(1)
print("ok: labelled callouts parse, a lost sign is unparsed, a count stated two ways is not a defect")
