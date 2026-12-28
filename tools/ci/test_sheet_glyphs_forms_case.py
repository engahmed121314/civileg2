#!/usr/bin/env python3
"""The glyph checker's case test for the seven forms a sheet writes a bar in.

The retaining wall page reported thirteen findings, all of one kind: "a diameter sign in a text that is neither a bar
mark nor a callout". The sheet was right. It schedules its bars in the office's table - MARK | DIA | CUT LEN | SPACING |
COUNT | KG - so its diameters are printed as bare cells, its bars are stated in words in the notes ("STEM MAIN
11%%c16, SPACING 250 mm, COVER 50 mm"), and one diameter sign is a symbol in a formula ("ka = tan(45 - %%c/2)").
None of those is a malformed callout, and none of them parsed.

So a bar is one of five things and each is checked as itself: a callout (count, diameter, spacing), a mark (count and
diameter alone), a schedule cell (diameter alone, count in its own column), a statement (count and diameter inside a
line of words), and a symbol (a diameter sign with no number after it, which is prose or a formula, not a bar). A
diameter sign with a number after it that fits none of those is still a bar that lost its count, and is reported.

What this test pins:

  the retaining wall's own texts read clean, and the bars are counted rather than excused;
  the four findings the row says must keep firing still fire - a callout with "@" and no token, a diameter that is
  not a bar the app offers, a line with a mark and numbers and no count, and "WALL MAIN %%c12 @ 140" with no count;
  a sheet that prints bar text and no bar reads still fails, and a sheet whose only sign is a symbol does not;
  and the thirty-four texts the corpus still reports are named here, one by one, so a widening that silences any of
  them has to say which and why rather than moving a count.

Run: python tools/ci/test_sheet_glyphs_forms_case.py
"""
import ast
import importlib.util
import pathlib
import sys
import tempfile

CHECKER = pathlib.Path(__file__).with_name("check-sheet-glyphs.py")

# The retaining wall's own strings, from its artifact's text dump: the schedule cells, the notes line, the formula.
RETAINING_WALL = [
    "MARK", "DIA", "CUT LEN", "SPACING", "COUNT", "KG",
    "%%c16", "%%c25", "%%c28",
    "BASE t=350, TOTAL H=3000 mm",
    "STEM MAIN 11%%c16, SPACING 250 mm, COVER 50 mm (EARTH FACE).",
    "Equation: ka = tan\\U+00B2(45\\U+00B0 - %%c/2)",
]

# The findings the row keeps, in the spellings the sheets print them.
LOST_SIGN = "bars at 200 @ 150 mm"
DIAMETER_OFF_LIST = "PUNCHING 12%%c17 @ 200"
NO_COUNT_CALLOUT = "WALL MAIN %%c12 @ 140, COVER 35 mm."
BAR_TEXT_NO_READ = "TIES @ 180"
NO_COUNT_STATEMENT = "ANCHORAGE: main %%c12 Ld = 575 mm"
FORMULA = "Equation: ka = tan\\U+00B2(45\\U+00B0 - %%c/2)"

# Every text the 55-drawing corpus still reports, by the finding it earns. Named, not counted: a number alone lets
# the next widening pass silently, a name list makes it justify itself.
PINNED = [
    ('a bar with a diameter and no count', 'ANCHORAGE: main %%c12 Ld = 575 mm; top %%c10 Ld = 479 mm, extension into the span 1129 mm (ECP 203 4-2-5-1, Eq. 4-66)'),
    ('a bar with a diameter and no count', 'Tie dia %%c10: SBC 25.7.2.2(a) min %%c10 up to %%c32 bars OK; min 8 mm'),
    ('a bar with a diameter and no count', 'Tie dia %%c10: SBC 25.7.2.2(a) min %%c10 up to %%c32 bars OK; min 8 mm (the design reference, ECP 6-4-7 g) OK'),
    ('a bar with a diameter and no count', 'main %%c12 Ld = 575 mm; top %%c10 Ld = 479 mm, extension into the span 1129 mm'),
    ('a bar with a diameter and no count', 'mm usable width, against the 30.0 mm minimum clear spacing (ECP 203-2025 7-3-3-1, 20 mm nominal maximum aggregate assumed); %%c32 would'),
    ('a bar with a diameter and no count', 'the 30.0 mm minimum clear spacing (ECP 203-2025 7-3-3-1, 20 mm nominal maximum aggregate assumed); %%c32 would place 4 bars in this width'),
    ('a bar with a diameter and no count', 'usable width, against the 30.0 mm minimum clear spacing (ECP 203-2025 7-3-3-1, 20 mm nominal maximum aggregate assumed); %%c32 would place'),
    ('a callout that does not parse as count, diameter, spacing', '3 STIRRUP %%c10 @ 117.6 (15 OFF, 0-1745.1 mm), @ 200 MIN (8 OFF, 1745.1-3254.9 mm), @ 117.6 (15 OFF, 3254.9-5000 mm)'),
    ('a callout that does not parse as count, diameter, spacing', '3 STIRRUP %%c10 @ 117.6 / 200'),
    ('a callout that does not parse as count, diameter, spacing', '3 STIRRUP %%c10 @ 600 (NOMINAL MINIMUM DETAILING, NOT A DESIGNED SPACING)'),
    ('a callout that does not parse as count, diameter, spacing', '@ 100'),
    ('a callout that does not parse as count, diameter, spacing', '@ 117.6 (15 OFF, 0-1745.1 mm)'),
    ('a callout that does not parse as count, diameter, spacing', '@ 117.6 (15 OFF, 3254.9-5000 mm)'),
    ('a callout that does not parse as count, diameter, spacing', '@ 150'),
    ('a callout that does not parse as count, diameter, spacing', '@ 200'),
    ('a callout that does not parse as count, diameter, spacing', '@ 200 MIN (8 OFF, 1745.1-3254.9 mm)'),
    ('a callout that does not parse as count, diameter, spacing', '@ 600'),
    ('a callout that does not parse as count, diameter, spacing', 'Distribution: %%c8 @ 250 mm c/c (201 mm\\U+00B2/m) \\U+2014 \\U+2265 20% of main and \\U+2265 4 bars/m (\\U+00A76-2-1-3-2 item 7)'),
    ('a callout that does not parse as count, diameter, spacing', 'HORZ %%c10 @ 200'),
    ('a callout that does not parse as count, diameter, spacing', 'HORZ %%c12 @ 200'),
    ('a callout that does not parse as count, diameter, spacing', 'MAIN %%c12 @ 125 | SECONDARY %%c8 @ 250 | TOP %%c10 @ 166'),
    ('a callout that does not parse as count, diameter, spacing', 'Main reinforcement: %%c12 @ 125 mm c/c (905 mm\\U+00B2/m)'),
    ('a callout that does not parse as count, diameter, spacing', 'STEM MAIN %%c16 @ 200, COVER 50 mm (EARTH FACE).'),
    ('a callout that does not parse as count, diameter, spacing', 'STEM MAIN %%c16 @ 250, COVER 50 mm (EARTH FACE).'),
    ('a callout that does not parse as count, diameter, spacing', 'Stirrup spacing %%c10 @ 600 mm is nominal minimum detailing: the shear demand does not exceed the concrete capacity the code allows without'),
    ('a callout that does not parse as count, diameter, spacing', 'TIES @ 180'),
    ('a callout that does not parse as count, diameter, spacing', 'Top steel at supports: %%c10 @ 166 mm c/c (473 mm\\U+00B2/m) per Eq. 6-2; extension into the span not computed (no clause located)'),
    ('a callout that does not parse as count, diameter, spacing', 'VERT %%c10 @ 200'),
    ('a callout that does not parse as count, diameter, spacing', 'VERT %%c14 @ 250'),
    ('a callout that does not parse as count, diameter, spacing', 'WALL HORIZONTAL %%c10 @ 100 EACH FACE (SHOWN AS DOTS).'),
    ('a callout that does not parse as count, diameter, spacing', 'WALL MAIN %%c12 @ 140, COVER 35 mm.'),
    ('a callout that does not parse as count, diameter, spacing', 'ZONE 0-1745.1 mm @ 117.6 (15 OFF)'),
    ('a callout that does not parse as count, diameter, spacing', 'ZONE 1745.1-3254.9 mm @ 200 MIN (8 OFF)'),
    ('a callout that does not parse as count, diameter, spacing', 'ZONE 3254.9-5000 mm @ 117.6 (15 OFF)'),
]


def load():
    spec = importlib.util.spec_from_file_location("check_sheet_glyphs", CHECKER)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def dxf(texts):
    lines = ["0", "SECTION", "2", "ENTITIES"]
    for text in texts:
        lines += ["0", "TEXT", "1", text]
    lines += ["0", "ENDSEC", "0", "EOF"]
    return "\n".join(lines)


def run_dxf(glyphs, texts):
    path = pathlib.Path(tempfile.mkdtemp(prefix="glyph-forms-")) / "sheet.dxf"
    path.write_text(dxf(texts), encoding="utf-8")
    return glyphs.check("dxf", glyphs.dxf_texts(str(path)), glyphs.CALL_OUT_DXF, forbid_escapes=False,
                        bar_mark=glyphs.BAR_MARK_DXF, cell=glyphs.CELL_DXF, token=glyphs.TOKEN_DXF,
                        sign=glyphs.SIGN_WITH_NUMBER_DXF, spacing=glyphs.SPACING_DXF)


def run_pdf(glyphs, texts):
    """The PDF side, which is the only side that reads a member section today."""
    return glyphs.check("pdf", texts, glyphs.CALL_OUT_PDF, forbid_escapes=True,
                        bar_mark=glyphs.BAR_MARK_PDF, cell=glyphs.CELL_PDF, token=glyphs.TOKEN_PDF,
                        sign=glyphs.SIGN_WITH_NUMBER_PDF, spacing=glyphs.SPACING_PDF,
                        section=glyphs.DIAMETER_SECTION_PDF)


def main():
    glyphs = load()
    failures = []

    problems, wall_bars = run_dxf(glyphs, RETAINING_WALL)
    if problems:
        failures.append(f"the retaining wall's own texts reported {problems!r}")
    if wall_bars != 4:
        failures.append(f"the retaining wall's texts read {wall_bars} bar(s), wanted 4 (three schedule cells and "
                        "the statement line)")

    for label, body, wanted in [
        ("a callout whose token does not parse", LOST_SIGN, "a callout that does not parse"),
        ("a diameter the app does not offer", DIAMETER_OFF_LIST, "is not a bar the app offers"),
        ("a callout with no count", NO_COUNT_CALLOUT, "a callout that does not parse"),
        ("a bar with a diameter and no count", NO_COUNT_STATEMENT, "a bar with a diameter and no count"),
    ]:
        problems, _ = run_dxf(glyphs, [body])
        if not any(wanted in p for p in problems):
            failures.append(f"{label}: {body!r} reported {problems!r}, wanted {wanted!r}")

    # The sixth form: a per-metre schedule row states a diameter and a spacing and no count, because the row is a
    # rate rather than a set of bars. The flat slab's two column rows are written exactly like this, and holding them
    # to the callout form reported them as callouts that lost their number.
    for label, body in [
        ("a per-metre row, the flat slab's shape", "Col Top Rebar - T1 - 300 x 600 mm %%c12@105 mm"),
        ("a per-metre row on another member", "Col Bot Rebar - T2 - 400 x 800 mm %%c10@135"),
    ]:
        problems, bars = run_dxf(glyphs, [body])
        if problems:
            failures.append(f"{label}: {body!r} reported {problems!r}, wanted none")
        if bars != 1:
            failures.append(f"{label}: {body!r} read {bars} bar(s), wanted 1")

    # And the form is not a tolerance: a spacing with no diameter is still a finding, and so is a callout that lost
    # its sign. If either of these ever passes, the sixth form has been widened into "any line with an @".
    for label, body in [
        ("a spacing with no diameter", "%%c@105"),
        ("a callout that lost its sign", "3214 @ 250mm"),
        # A diameter and a spacing with no member section is a callout whose count went missing, not a schedule row.
        # This is the boundary that keeps the form from silencing sixteen recorded findings on the real sheets.
        ("a reinforcement line with no section", "HORZ %%c10 @ 200"),
        ("a reinforcement line behind a label", "Main reinforcement: %%c12 @ 125 mm c/c"),
    ]:
        problems, _ = run_dxf(glyphs, [body])
        if not problems:
            failures.append(f"{label}: {body!r} passed, wanted a finding")

    # The seventh form: a member's own section, a diameter and a length in metres, which is how the pile sheet states
    # its pile. Read as a bar it was "a bar with a diameter and no count" on a sheet that was right.
    for label, body in [
        ("the pile sheet's own subtitle, one pile", "Bored Pile | \u00D81000\u00D715.0m | 1 pile"),
        ("the pile sheet's own subtitle, many piles", "Bored Pile | \u00D81000\u00D715.0m | 12 piles"),
        ("a driven pile, section and count", "Driven Pile | \u00D8600\u00D712.5m | 3 piles"),
        ("a whole-metre length", "Bored Pile | \u00D8800\u00D79m | 2 piles"),
    ]:
        problems, bars = run_pdf(glyphs, [body])
        if problems:
            failures.append(f"{label}: {body!r} reported {problems!r}, wanted none")
        if bars != 1:
            failures.append(f"{label}: {body!r} read {bars} bar(s), wanted 1")

    # And it is a form, not a tolerance. The exemption is exactly a diameter, then "\u00D7", then metres: take any of
    # those away and the text is a bar that lost its count again, and a callout that lost its count on the same line
    # is still a callout that lost its count.
    for label, body in [
        ("a diameter and a length with no section sign", "PILE \u00D81000 15.0m"),
        ("a diameter and a section sign with no metres", "PILE \u00D81000\u00D715.0"),
        ("a section sign with no length", "PILE \u00D81000\u00D7m"),
        ("a bar callout with a missing count behind a pile section", "\u00D81000\u00D715.0m | HORZ \u00D810 @ 200"),
        ("a bar callout with a missing count", "MAIN \u00D812 @ 125"),
    ]:
        problems, _ = run_pdf(glyphs, [body])
        if not problems:
            failures.append(f"{label}: {body!r} passed, wanted a finding")

    # The rule itself: bar text with nothing that reads as a bar fails, and a symbol alone is not bar text.
    problems, _ = run_dxf(glyphs, [BAR_TEXT_NO_READ])
    if not any("no bar reads" in p for p in problems):
        failures.append(f"a sheet with bar text and no bar read reported {problems!r}")
    problems, _ = run_dxf(glyphs, [FORMULA])
    if problems:
        failures.append(f"a formula with a diameter symbol reported {problems!r}")

    problems, _ = run_dxf(glyphs, [text for _, text in PINNED])
    reported = set()
    for problem in problems:
        body = problem.split(": ", 1)[1]
        if body.startswith("the sheet prints"):
            continue
        kind, text = body.split(": ", 1)
        # The checker prints the text with %r, so the finding carries a repr, not the string.
        reported.add((kind, ast.literal_eval(text)))
    pinned = set((kind, text) for kind, text in PINNED)
    for kind, text in sorted(pinned - reported):
        failures.append(f"no longer reported: {kind} {text!r}")
    for kind, text in sorted(reported - pinned):
        failures.append(f"newly reported: {kind} {text!r}")

    if failures:
        print("sheet glyphs forms: FAILED")
        for f in failures:
            print("  " + f)
        return 1
    print(f"sheet glyphs forms: OK - the retaining wall's own texts read clean with {wall_bars} bars, the four "
          f"findings still fire, bar text with no bar read fails while a formula symbol does not, and all "
          f"{len(pinned)} corpus findings are reported by name")
    return 0


if __name__ == "__main__":
    sys.exit(main())
