#!/usr/bin/env python3
"""Case test for check-sheet-glyphs.py: the shapes it must accept, and the ones it must still refuse.

The gate was red on a stair sheet that printed every callout correctly: a callout on a sheet is part of a line -
"Main reinforcement: 8 Ø12 @ 125 mm (905 mm²/m);" - and the checker required the whole line to be the callout.
Accepting a suffix is only half the change; the other half is that the count, diameter and spacing inside it are
still parsed and range-checked, so this test carries both directions:

  accepted   a labelled callout with a parenthetical behind it, a labelled bar mark, a schedule cell that is only a
             diameter, a stud ring in the sheet's own words, a pile's bars with their ties, a member's diameter and
             length (which is not bar steel), and a plain callout with nothing around it
  refused    a callout that lost its diameter sign, its spacing, its diameter or its count; a count outside 1..200;
             a diameter the app does not offer; a spacing outside 25..600 mm; a stud count outside 1..2000; a ties
             count, diameter or spacing out of range; a member diameter with no length behind it; a sheet that prints
             a diameter and no callout at all; an empty pair of parentheses; a raw DXF escape in the PDF text

Every fixture in the accepted half is a string the stair sheet at 4be9ace57 actually printed.

Run: python3 tools/ci/test_sheet_glyphs_case.py
"""
import importlib.util
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("glyphs", HERE / "check-sheet-glyphs.py")
glyphs = importlib.util.module_from_spec(spec)
spec.loader.exec_module(glyphs)

PDF = dict(callout=glyphs.CALL_OUT_PDF, bar_mark=glyphs.BAR_MARK_PDF, diameter_only=glyphs.DIAMETER_ONLY_PDF,
           stud=glyphs.STUD_PDF, ties=glyphs.TIES_PDF, section=glyphs.SECTION_PDF,
           spacing_form=glyphs.SPACING_PDF)
DXF = dict(callout=glyphs.CALL_OUT_DXF, bar_mark=glyphs.BAR_MARK_DXF, diameter_only=glyphs.DIAMETER_ONLY_DXF,
           stud=glyphs.STUD_DXF, ties=glyphs.TIES_DXF, section=glyphs.SECTION_DXF,
           spacing_form=glyphs.SPACING_DXF)

failures = []


def run(texts, dxf=False):
    patterns = DXF if dxf else PDF
    problems, callouts, notes, signs = glyphs.check("dxf" if dxf else "pdf", texts, patterns["callout"],
                                      forbid_escapes=not dxf, bar_mark=patterns["bar_mark"],
                                      diameter_only=patterns["diameter_only"], stud=patterns["stud"],
                                      ties=patterns["ties"], section=patterns["section"],
                                      spacing_form=patterns["spacing_form"],
                                      neighbour_citation=not dxf)
    return problems, callouts, notes, signs


def accept(label, texts, want_callouts=None, want_notes=None, dxf=False):
    global accepted
    accepted += 1
    problems, callouts, notes, _ = run(texts, dxf)
    if problems:
        failures.append("%s: expected no problems, got %r" % (label, problems))
    elif want_callouts is not None and callouts != want_callouts:
        failures.append("%s: %d callout(s), wanted %d" % (label, callouts, want_callouts))
    elif want_notes is not None and notes != want_notes:
        failures.append("%s: %d note(s), wanted %d" % (label, notes, want_notes))


def refuse(label, texts, want, dxf=False):
    global refused
    refused += 1
    problems, _, _, _ = run(texts, dxf)
    if not problems:
        failures.append("%s: expected a problem, got none" % label)
    elif not any(want in p for p in problems):
        failures.append("%s: no problem contains %r; got %r" % (label, want, problems))


accepted = 0
refused = 0


def main():
    # ---- accepted: the strings the stair sheet printed, one per line, as the PDF text layer gives them
    accept("a labelled callout with an area behind it",
           ["Main reinforcement: 8 Ø12 @ 125 mm (905 mm²/m);"], want_callouts=1)
    accept("a labelled callout with a clause behind it",
           ["Distribution: 4 Ø8 @ 250 mm (201 mm²/m) — ≥ 20% of"], want_callouts=1)
    accept("a labelled callout with a reference behind it",
           ["at supports: 5 Ø10 @ 200 mm (393 mm²/m) per Eq. 6-2;"], want_callouts=1)
    accept("a table row with the callout in a column",
           ["Top steel at supports                    5 Ø10 @ 200 mm (provided 393 / required 376 mm²/m)"],
           want_callouts=1)
    accept("the plain shape, with nothing around it", ["8Ø12 @ 200 mm"], want_callouts=1)
    accept("a labelled bar mark with no spacing",
           ["Main Reinforcement                    8Ø12"], want_callouts=1)
    accept("a second labelled bar mark", ["Distribution                    4Ø8"], want_callouts=1)
    accept("the DXF spelling of a labelled callout",
           ["Main reinforcement: 8 %%c12 @ 125 mm (905 mm^2/m)"], want_callouts=1, dxf=True)
    accept("schedule cells beside a callout, as the stair sheet prints them",
           ["%%c12", "%%c10", "%%c8", "8 %%c12 @ 125 mm"], want_callouts=1, dxf=True)
    accept("two callouts in one line", ["8Ø12 @ 200 mm and 4Ø8 @ 250 mm"], want_callouts=2)
    # The flat slab's stud ring: a count that is a total over the ring, so it is read as studs and held to 1..2000.
    accept("a stud ring in the sheet's own words",
           ["Punching Studs                    240 studs φ8 @ 105 mm",
            "Col Top Rebar                     10Ø16 @ 150 mm"], want_callouts=1)
    accept("the stud ring's schedule note, which carries the same line in a sentence",
           ["STUD STEEL IS IN THE TOTAL: 240 studs φ8 @ 105 mm at length = slab thickness 250 mm",
            "Col Top Rebar                     10Ø16 @ 150 mm"], want_callouts=1)
    # The pile sheet: its steel is the longitudinal bars with their ties, and its own diameter is not bar steel.
    accept("a pile's bars with their ties", ["Pile Rebar                    16Ø18 ties Ø8 @288"], want_callouts=1)
    accept("the DXF spelling of a pile's bars with their ties",
           ["PILE REBAR: 16%%c18 ties %%c8 @288"], want_callouts=1, dxf=True)
    accept("a pile's diameter and length beside its steel",
           ["Bored Pile | Ø1000×15.0m | 1 piles", "Pile Rebar                    16Ø18 ties Ø8 @288"],
           want_callouts=1)
    # A sheet that names its spacing in words, and a sheet whose steel is a schedule of cells: both are the app's own
    # notation, and neither is a check over nothing as long as something on the sheet parsed.
    accept("a sheet that names its spacing in words, three sets in one line",
           ["MAIN 31%%c12, SPACING 125 mm | SECONDARY %%c8, SPACING 250 mm | TOP %%c10, SPACING 200 mm"],
           want_callouts=3, dxf=True)
    accept("a pile cap's bars with a named spacing",
           ["CAP BOTTOM 22%%c14, SPACING 100 mm", "8 %%c12 @ 125 mm"], want_callouts=2, dxf=True)
    accept("a schedule sheet whose steel is only cells, with the table's own headers",
           ["MARK", "DIA", "CUT LEN", "SPACING", "COUNT", "KG", "1", "%%c16", "5900", "100", "10", "2", "%%c20"],
           want_callouts=0, dxf=True)
    # A note: prose about a rule cites the rule, and its diameters are not judged - but it is counted, so the count
    # cannot rise without the page failing.
    accept("a note that cites its clause",
           ["Tie dia φ10: SBC 25.7.2.2(a) min φ10 up to φ32 bars OK; min 8 mm (the design)",
            "17φ10 @ 180"], want_callouts=1, want_notes=1)
    accept("a note that cites a clause on the DXF side",
           ["mm usable width, against the 30.0 mm minimum clear spacing (ECP 203-2025 7-3-3-1, 20 mm nominal "
            "maximum aggregate assumed); %%c32 would", "16%%c16 @ 150"], want_callouts=1, want_notes=1, dxf=True)
    accept("a callout that cites a clause is a callout, not a note",
           ["8 Ø12 @ 125 mm (ECP 6-2-5-5)"], want_callouts=1, want_notes=0)
    # The strength-reduction factor: Ø followed by a letter is not a diameter, and a report that prints "ØPn" is not
    # printing bar steel.
    accept("the strength-reduction factor is not a diameter",
           ["Result: ØPn = 1190 kN · Pu = 1059 kN", "8 Ø12 @ 125 mm"], want_callouts=1)
    # A stirrup or a distribution: no count to give, and the sheet says what it is.
    accept("stirrups named on the row",
           ["Stirrups                                             Ø8 @ 200 mm"], want_callouts=1)
    accept("stirrups named inside the sentence",
           ["Result: Strap stirrups: Ø8@200 mm; Vn = 254.2 kN"], want_callouts=1)
    accept("a bar at c/c spacing", ["Substitution: As,req = 291 mm²/m → Ø12 c/c 200 mm"], want_callouts=1)
    # A note that wraps: the citation is on the line before, and the line with the diameter is still prose.
    accept("a note whose citation is on the line before",
           ["mm usable width, against the 30.0 mm minimum clear spacing (ECP 203-2025 7-3-3-1, 20 mm",
            "nominal maximum aggregate assumed); Ø32 would", "16 Ø16 @ 150"], want_callouts=1, want_notes=1)
    accept("the DXF spelling of a stud ring",
           ["PUNCHING STUDS: 240 studs %%c8 @ 105 mm (SCHEMATIC)", "8 %%c12 @ 125 mm"],
           want_callouts=1, dxf=True)

    # ---- refused: every one of these is a sheet that lost something
    refuse("a callout that lost its diameter sign", ["3214 @ 250mm"], "does not parse")
    refuse("a callout that lost its spacing", ["8 Ø12 @ "], "does not parse")
    refuse("a callout that lost its diameter", ["8 @ 125 mm"], "does not parse")
    refuse("a callout that lost its count", ["Ø12 @ 125 mm"], "does not parse")
    refuse("a count outside 1..200", ["999Ø12 @ 200 mm"], "count 999 is outside 1..200")
    refuse("a diameter the app does not offer", ["8Ø13 @ 200 mm"], "diameter 13 is not a bar")
    refuse("a spacing outside 25..600 mm", ["8Ø12 @ 5000 mm"], "spacing 5000 is outside 25..600")
    refuse("a schedule cell whose diameter is not a bar", ["Ø13", "8Ø12 @ 200 mm"], "diameter 13 is not a bar")
    refuse("a sheet where nothing parses as steel", ["%%c1000"], "nothing on it parses", dxf=True)
    refuse("bare diameters with no schedule table around them",
           ["%%c12", "%%c10", "%%c8"], "no schedule header", dxf=True)
    refuse("a stud count outside 1..2000", ["5000 studs φ8 @ 105 mm", "8Ø12 @ 200 mm"], "count 5000 is outside 1..2000")
    refuse("a stud diameter the app does not offer",
           ["240 studs φ13 @ 105 mm", "8Ø12 @ 200 mm"], "diameter 13 is not a bar")
    refuse("a stud spacing outside 25..600 mm",
           ["240 studs φ8 @ 5000 mm", "8Ø12 @ 200 mm"], "spacing 5000 is outside 25..600")
    refuse("a ties count outside 1..200", ["999Ø18 ties Ø8 @288", "8Ø12 @ 200 mm"], "ties count 999 is outside 1..200")
    refuse("a tie diameter the app does not offer",
           ["16Ø18 ties Ø13 @288", "8Ø12 @ 200 mm"], "ties tie diameter 13 is not a bar")
    refuse("a tie spacing outside 25..600 mm",
           ["16Ø18 ties Ø8 @5000", "8Ø12 @ 200 mm"], "ties spacing 5000 is outside 25..600")
    refuse("a member diameter with no length behind it",
           ["Ø1000", "8Ø12 @ 200 mm"], "neither a bar mark nor a callout")
    refuse("a named spacing outside 25..600 mm",
           ["31%%c12, SPACING 5000 mm", "8 %%c12 @ 125 mm"], "spaced callout spacing 5000 is outside", dxf=True)
    refuse("a named-spacing diameter the app does not offer",
           ["TIES %%c13, SPACING 288 mm", "8 %%c12 @ 125 mm"], "spaced callout diameter 13 is not a bar", dxf=True)
    refuse("a count-less bar with nothing saying what it is",
           ["Ø8 @ 200 mm", "8Ø12 @ 200 mm"], "does not parse")
    refuse("a diameter sign with no shape and no citation",
           ["Tie dia φ13: the design says so", "8Ø12 @ 200 mm"], "cites no clause")
    refuse("an empty pair of parentheses", ["6-5-3-6 ()"], "empty parentheses")
    refuse("a raw DXF escape in the PDF text", ["8 %%c12 @ 200 mm"], "raw DXF escape")

    if failures:
        print("sheet glyph case test: FAILED")
        for f in failures:
            print("  " + f)
        return 1
    print("sheet glyph case test: OK - %d shapes accepted, %d refused" % (accepted, refused))
    return 0


if __name__ == "__main__":
    sys.exit(main())
