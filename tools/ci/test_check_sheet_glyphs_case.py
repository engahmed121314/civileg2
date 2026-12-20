#!/usr/bin/env python3
"""check-sheet-glyphs must read the app's own callout form, and must still fail a callout that lost something.

The checker was written against "32Ø14 @ 250mm" and the app prints "8Ø12, SPACING 125 mm". A sheet carrying the
app's form fell through to the bar-mark branch and was reported as a diameter sign that is neither a bar mark nor a
callout: fourteen findings on the stairs sheet, every one of them the checker's.

So the cases below are in two groups, and the second is the one that matters: a checker widened until it passes
everything is worse than one that is wrong.

  reads    the app's comma-and-word form, the "@" form, a compound line of three callouts, a diameter with no count
           (distribution bars are given per metre), a formula that uses the diameter sign as a symbol, a sentence
           that reports a substitution, and a stud callout with a count above a bar mark's range
  fails    a callout with no diameter sign, a spacing clause with no number, a diameter the app does not offer, and
           an empty pair of parentheses

Run: python3 tools/ci/test_check_sheet_glyphs_case.py
"""
import importlib.util
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("g", HERE / "check-sheet-glyphs.py")
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)

READS = {
    "the app's own form, comma and the word SPACING": ("dxf", "8%%c12, SPACING 125 mm", 1),
    "the @ form the checker was written for": ("dxf", "8%%c12 @ 125 mm", 1),
    "a compound line carrying three callouts": (
        "dxf", "MAIN 10%%c12, SPACING 125 mm | SECONDARY 18%%c8, SPACING 250 mm | TOP 12%%c10, SPACING 200 mm", 3),
    "a diameter with no count, which is how distribution bars print": ("dxf", "%%c8, SPACING 250 mm", 0),
    "a spacing mentioned in prose": ("dxf", "stirrup cage: diameter and spacing are user inputs", 0),
    "a limit mentioned in prose": ("dxf", "max main-bar spacing in moment zones 200 mm", 0),
    "a formula that uses the diameter sign as a symbol": ("pdf", "ka = tan\u00b2(45\u00b0 - \u00d8/2)", 0),
    "a sentence reporting a substitution": ("pdf", "provided 4\u00d816 per m = 804 mm\u00b2/m", 1),
    "a stud callout whose count is above a bar mark's range": ("pdf", "240\u00d88@105 (SCHEMATIC)", 1),
    "a bar mark with no spacing at all": ("pdf", "8\u00d812", 1),
}

FAILS = {
    "a count and an @ with no diameter sign": ("dxf", "3214 @ 250mm", "no diameter sign"),
    "a spacing clause with no number": ("dxf", "8%%c12 @ mm", "spacing clause with no number"),
    "a diameter the app does not offer": ("dxf", "8%%c99 @ 125 mm", "is not a bar the app offers"),
    "an empty pair of parentheses": ("dxf", "6-5-3-6 ()", "empty parentheses"),
    "a spacing outside 25..600 mm": ("dxf", "8%%c12, SPACING 900 mm", "outside 25..600"),
}


def run(label, text, sign):
    return g.check(label, [text], g.SIGN_DXF if sign == "dxf" else g.SIGN_PDF, forbid_escapes=(sign == "pdf"))


def main():
    failed = 0
    cases = 0
    for name, (sign, text, want_callouts) in READS.items():
        cases += 1
        problems, callouts = run(sign, text, sign)
        if problems or callouts != want_callouts:
            print("FALSE POSITIVE: %s -> %d problem(s) %s, %d callout(s) where %d were expected"
                  % (name, len(problems), problems[:1], callouts, want_callouts))
            failed += 1
    for name, (sign, text, needle) in FAILS.items():
        cases += 1
        problems, _ = run(sign, text, sign)
        if not problems:
            print("MISSED: %s -> no problem reported for %r" % (name, text))
            failed += 1
        elif not any(needle in p for p in problems):
            print("MISSED: %s -> reported, but not as %r: %s" % (name, needle, problems))
            failed += 1
    if failed:
        print("\n%d of %d case(s) wrong." % (failed, cases))
        return 1
    print("%d cases, OK" % cases)
    return 0


if __name__ == "__main__":
    sys.exit(main())
