#!/usr/bin/env python3
"""The sheet-glyph checker's own test for what counts as a diameter sign.

A checker that reddens a page which is fine is as expensive as one that passes a page which is not: the seismic
sheet failed this check every night, and its DXF prints no diameter sign and no "@" anywhere. What it prints is an
escaped zone label, because the page's label is bilingual and DxfExporter writes every character outside 0x20..0x7E
as \\U+XXXX - legal DXF, asked for by ADR-009, and called out in DxfExporter's own doc as not a marker.

So both directions are pinned here:
  a callout that parses is read as a callout, whatever else the sheet carries;
  a text whose only escape is a unicode one is not a diameter sign and raises nothing;
  a bare diameter sign with no count beside it still fails, which is the rule the counter exists for;
  and the PDF rule is untouched: a raw DXF escape in printed text is still a problem there.

Run: python tools/ci/test_sheet_glyph_escape_case.py
"""
import importlib.util
import pathlib
import sys

CHECKER = pathlib.Path(__file__).with_name("check-sheet-glyphs.py")
failures = []


def load():
    spec = importlib.util.spec_from_file_location("sheet_glyphs", CHECKER)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def expect(label, got, want):
    if got != want:
        failures.append("%s: expected %r, got %r" % (label, want, got))


def main():
    g = load()

    def dxf(texts):
        problems, callouts = g.check("dxf", texts, g.CALL_OUT_DXF, forbid_escapes=False, bar_mark=g.BAR_MARK_DXF)
        return problems, callouts

    def pdf(texts):
        problems, callouts = g.check("pdf", texts, g.CALL_OUT_PDF, forbid_escapes=True, bar_mark=g.BAR_MARK_PDF)
        return problems, callouts

    # 1. A callout that parses is a callout, and the sheet is clean.
    problems, callouts = dxf(["32%%c14 @ 250"])
    expect("a parsing callout raises nothing", problems, [])
    expect("a parsing callout counts once", callouts, 1)

    # 2. The seismic case: an escaped label is not a diameter sign, and a sheet with no reinforcement to call out
    #    raises nothing at all.
    escaped = "\\U+0627\\U+0644\\U+0637\\U+0648\\U+0644 \\U+0627\\U+0644\\U+0643\\U+0644\\U+064A"
    problems, callouts = dxf([escaped])
    expect("an escaped label is not a diameter sign", problems, [])
    expect("an escaped label is not a callout", callouts, 0)

    # 3. A degree or plus-minus escape is not a diameter either.
    problems, callouts = dxf(["SLOPE 5%%d", "TOLERANCE %%p0.5"])
    expect("a degree and a plus-minus escape are not diameter signs", problems, [])

    # 4. The rule the counter exists for still bites: a bare diameter sign with no count is a callout that lost
    #    something, and it is named as such.
    problems, callouts = dxf(["\u00d814"])
    expect("a bare diameter sign still fails", len(problems), 1)
    expect("and it is named as a lost callout", "diameter sign in a text that is neither a bar mark nor a callout"
           in problems[0] if problems else False, True)

    # 5. A bar mark with a count and a diameter but no spacing is allowed on the DXF, which is what a column's
    #    longitudinal bars are.
    problems, callouts = dxf(["8%%c12"])
    expect("a bar mark with no spacing is allowed", problems, [])
    expect("and counts as a callout", callouts, 1)

    # 6. The PDF rule is untouched: printed text must not carry a raw DXF escape.
    problems, _ = pdf(["\\U+0627"])
    expect("a raw escape in printed text is still a problem", len(problems), 1)
    expect("and it is named as a raw escape", "raw DXF escape" in problems[0] if problems else False, True)

    # 7. A clean PDF callout still passes.
    problems, callouts = pdf(["32\u00d814 @ 250"])
    expect("a clean PDF callout passes", problems, [])
    expect("and counts", callouts, 1)

    if failures:
        print("sheet glyph escape case: %d failure(s)" % len(failures))
        for f in failures:
            print("  " + f)
        return 1
    print("sheet glyph escape case: all checks passed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
