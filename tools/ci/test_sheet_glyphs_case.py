#!/usr/bin/env python3
"""Case test for check-sheet-glyphs.py: the shapes the app prints, and the shapes it must still refuse.

The checker reported 14 problems on #1759's stairs sheet, none of them a defect in the sheet: the app prints its
labels as "8Ø12, SPACING 125 mm" and its summary line as three of those joined by "|", and the checker accepted only
"8Ø12 @ 125 mm" as a whole text. Widening it is the easy half. The half that matters is that a callout that lost its
number, a callout behind a word the app never prints, and a diameter sign in text that claims no bar at all are all
still reported - a checker widened until it passes everything is worse than one that is wrong.

Each case calls the checker's own parse and check functions with the text a sheet would carry, so the rules are
tested where they are written rather than through a PDF.

Run: python3 tools/ci/test_sheet_glyphs_case.py
"""
from pathlib import Path
import importlib.util
import sys

HERE = Path(__file__).resolve().parent


def load():
    spec = importlib.util.spec_from_file_location("glyphs", HERE / "check-sheet-glyphs.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def run(g, texts, dxf=False):
    bar_mark = g.BAR_MARK_DXF if dxf else g.BAR_MARK_PDF
    items = [{"text": x, "x": None} if dxf else x for x in texts]
    problems, callouts = g.check("dxf" if dxf else "pdf", items, forbid_escapes=not dxf,
                                 bar_mark=bar_mark, dxf=dxf)
    return problems, callouts


def dxf_column(g, texts, x):
    """A run of DXF texts all at one x, which is what a schedule's diameter column looks like."""
    items = [{"text": t, "x": x} for t in texts]
    problems, callouts = g.check("dxf", items, forbid_escapes=False, bar_mark=g.BAR_MARK_DXF, dxf=True)
    return problems, callouts


def main() -> int:
    g = load()
    failures = []

    def passes(name, texts, callouts=None, dxf=False):
        problems, found = run(g, texts, dxf=dxf)
        if problems:
            failures.append("%s should pass and did not: %s" % (name, problems))
        elif callouts is not None and found != callouts:
            failures.append("%s should count %d callout(s) and counted %d" % (name, callouts, found))

    def fails(name, texts, needle=None, dxf=False):
        problems, _ = run(g, texts, dxf=dxf)
        if not problems:
            failures.append("%s should fail and passed" % name)
        elif needle and not any(needle in p for p in problems):
            failures.append("%s failed without saying %r: %s" % (name, needle, problems))

    # The two shapes the app prints, and the forms around them.
    passes("the @ form", ["8Ø12 @ 125 mm"], callouts=1)
    passes("the SPACING form", ["8Ø12, SPACING 125 mm"], callouts=1)
    passes("the SPACING form on the DXF escape", ["8%%c12, SPACING 125 mm"], callouts=1, dxf=True)
    passes("a stirrup row with no count", ["Ø8, SPACING 125 mm"], callouts=1)
    passes("the app's labels", [
        "STIRRUPS Ø8, SPACING 125 mm",
        "3 STIRRUP Ø8, SPACING 125 mm (4 LEGS)",
        "2  TIE Ø10, SPACING 150 mm, 135 deg hooks",
        "MAIN 8Ø12, SPACING 125 mm",
        "STEM MAIN 8Ø12, SPACING 125 mm, COVER 40 mm (EARTH FACE).",
        "TIES: Ø10, SPACING 150 mm THROUGH THE FOOTING DEPTH",
        "VERT 8Ø12, SPACING 125 mm",
        "HORZ 6Ø10, SPACING 200 mm",
    ], callouts=8)
    # The summary line: three callouts in one text entity.
    passes("a compound summary line",
           ["MAIN 10Ø12, SPACING 125 mm | SECONDARY 18Ø8, SPACING 250 mm | TOP 12Ø10, SPACING 200 mm"],
           callouts=3)
    # A report sentence, where the label and the unit are the prose's own.
    passes("a callout inside a report sentence",
           ["Main reinforcement: 8 Ø12 @ 125 mm (905 mm²/m);"], callouts=1)

    # The three widenings, each in the place the app prints that shape, and each with its negative case.
    # 1. A callout quoted in a report sentence, behind one of the report's labels, with a separator after it.
    passes("a report sentence with a unit after the callout",
           ["Distribution: 4 Ø8 @ 250 mm (201 mm²/m) — ≥ 20% of main and ≥ 4 bars/m"], callouts=1)
    passes("a report sentence with a clause after the callout",
           ["Top steel at supports: 5 Ø10 @ 200 mm (393 mm²/m) per Eq. 6-2; extension into the span not computed"],
           callouts=1)
    passes("the same sentence as pdftotext wraps it",
           ["at supports: 5 Ø10 @ 200 mm (393 mm²/m) per Eq. 6-2;"], callouts=1)
    fails("a report sentence whose tail is a word and not a separator",
          ["Distribution: 4 Ø8 @ 250 mm BAR"], needle="does not parse")
    # 2. A report table row: the label in one column, the mark in the next.
    passes("a table row", ["Main Reinforcement                                             8Ø12"], callouts=1)
    passes("a table row with a count", ["Distribution                                                   4Ø8"],
           callouts=1)
    fails("a table row whose label the report never prints",
          ["Some Other Label                                              8Ø12"], needle="neither a bar mark nor a callout")
    # 3. A bare diameter is a schedule cell only in a column of them, and only in the DXF.
    problems, callouts = dxf_column(g, ["%%c12", "%%c10", "%%c8"], 6672.5)
    if problems:
        failures.append("a schedule column of bare diameters should pass: %s" % problems)
    elif callouts != 3:
        failures.append("a schedule column of bare diameters should count 3, counted %d" % callouts)
    problems, _ = dxf_column(g, ["%%c12"], 6672.5)
    if not any("bare diameter outside a schedule column" in p for p in problems):
        failures.append("a lone bare diameter in the DXF should fail as a callout that lost its count: %s" % problems)
    fails("a bare diameter in the PDF", ["Ø12"], needle="bare diameter outside a schedule column")
    # And the corrupt shapes this checker exists for, still caught after all three widenings.
    fails("a corrupted diameter in the table row", ["Main Reinforcement                      8Ø99"],
          needle="not a bar the app offers")
    fails("a corrupted diameter in the SPACING form", ["8Ø99, SPACING 125 mm"],
          needle="not a bar the app offers")

    # And the refusals. Each of these is a sheet that is wrong, and none of them may pass.
    fails("a callout that lost its number", ["8Ø12, SPACING"], needle="does not parse")
    fails("one bad part of a summary line",
          ["MAIN 10Ø12, SPACING 125 mm | SECONDARY 18Ø8, SPACING"], needle="does not parse")
    fails("a callout behind a word the app never prints", ["FOO 8Ø12, SPACING 125 mm"],
          needle="does not parse as count, diameter, spacing")
    fails("a diameter sign claiming no bar at all", ["8Ø12 BAR"], needle="neither a bar mark nor a callout")
    fails("a spacing outside the range", ["8Ø12, SPACING 900 mm"], needle="outside 25..600")
    fails("a diameter the app does not offer", ["8Ø50, SPACING 125 mm"], needle="not a bar the app offers")
    fails("a count outside the range", ["900Ø12, SPACING 125 mm"], needle="outside 1..200")
    fails("a bare diameter sign and nothing else", ["Ø"], needle="neither a bar mark nor a callout")
    fails("an empty pair", ["TIES: ()"], needle="empty parentheses")
    fails("a raw DXF escape in the printed text", ["8Ø12 @ 125 mm %%c"], needle="raw DXF escape")

    for f in failures:
        print("FAIL " + f)
    print("sheet glyphs case test: " + ("OK" if not failures else "%d failed" % len(failures)))
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
