#!/usr/bin/env python3
"""Cases for the paper check's text rule, so the rule has cases that both pass and fail it.

A check with no case that fails it is the shape of the seven sheets whose notes ran off the paper: the
geometry fitted, the border was right, and nothing asked whether the text stayed on the page. A check
that fails everything is the shape that blocks a merge queue with a lie, so this file pins both ends.

  clean   notes well inside the border                        must pass, and pass every other check too
  full    a note exactly as wide as the paper's usable width   must pass: this is the case the wrap
          produces on every sheet, and a margin rule would fail it
  wide    the same sheet with one note long enough to run past the right edge
                                                               must fail, naming the edge, the share and the line
  nts     the same overflow on a sheet that prints no scale     must fail the same way: the share of the
          border is the measurement that survives a missing scale

The sheets are written here, so the cases run without a device or a build:
    python tools/ci/test_check_sheet_paper_case.py
"""
import importlib.util
import os
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
# The checker is loaded by path, and a stale tools/ci/__pycache__ will serve the old bytecode when the file is
# edited twice inside one second: it made a correct checker look broken while the advance was being mutated to 0.30
# to prove this case can fail. A fresh checkout in CI is unaffected; anyone running that mutation by hand should
# delete tools/ci/__pycache__ first.
spec = importlib.util.spec_from_file_location("sheet_paper", os.path.join(HERE, "check-sheet-paper.py"))
sheet_paper = importlib.util.module_from_spec(spec)
spec.loader.exec_module(sheet_paper)

BODY = 250                    # 2.5 mm of paper at 1:100
PAPER_W, PAPER_H = 29700, 21000
LEFT = -1656                  # the border's left edge, so the notes at x = 0 start inside the paper
ADVANCE = sheet_paper.TEXT_ADVANCE


def note_of_width(model_mm):
    """A note whose measured width is about model_mm at the body height."""
    chars = max(1, int(round(model_mm / (ADVANCE * BODY))))
    return ("Landing bars: one-way solid slab under the code's clause, spanning the short side. " * 20)[:chars]


def write_sheet(path, note, scale=True):
    out = ["0", "SECTION", "2", "ENTITIES"]
    out += ["0", "LWPOLYLINE", "8", "SHEET", "90", "4"]
    for x, y in ((LEFT, 0), (LEFT + PAPER_W, 0), (LEFT + PAPER_W, PAPER_H), (LEFT, PAPER_H)):
        out += ["10", str(x), "20", str(y)]
    # The title block's scale, which is how the checker learns the denominator. An NTS sheet prints none, and the
    # check must still measure its text against the border.
    out += ["0", "TEXT", "8", "TITLE", "10", "15000", "20", "1200", "40", "250", "1",
            "SCALE: 1:100" if scale else "SCALE: NTS"]
    # A body line that fits, so the body-size rule is satisfied and the only question is the note.
    out += ["0", "TEXT", "8", "TEXT", "10", "1200", "20", "18000", "40", str(BODY), "1",
            "REVIEW ONLY - NOT A FABRICATION DETAIL"]
    out += ["0", "TEXT", "8", "TEXT", "10", "0", "20", "16000", "40", str(BODY), "1", note]
    out += ["0", "ENDSEC", "0", "EOF"]
    with open(path, "w", encoding="utf-8") as fh:
        fh.write("\n".join(out))


def main():
    cases = (
        # name,  note width in model mm,  should fail,  does the title block print a scale
        ("clean", 20000, False, True),
        ("full", 28000, False, True),   # to within 1.4 mm of the border: the widest a wrapped line can be
        ("wide", 34000, True, True),
        # An NTS sheet: no scale, so no millimetre figure exists - the overflow is reported as a share of the border,
        # and it must still be a failure. This is the branch that skips the paper rules and would otherwise be
        # untested, on exactly the sheets nobody has ever measured.
        ("nts", 34000, True, False),
    )
    ok = True
    with tempfile.TemporaryDirectory() as td:
        for name, width, want_fail, scaled in cases:
            d = os.path.join(td, name)
            os.makedirs(d)
            write_sheet(os.path.join(d, "03-drawing.dxf"), note_of_width(width), scale=scaled)
            _page, _denominator, _paper, _body, problems = sheet_paper.check(os.path.join(d, "03-drawing.dxf"))
            trimmed = [p for p in problems if p.startswith("a text line")]
            if not want_fail:
                # A sheet that should pass must pass for every reason, not only for this rule: a fixture that
                # fails on something else would pass this case while proving nothing.
                if problems:
                    print("case %s: FAIL (a sheet that should be clean reported %d problem(s): %s)"
                          % (name, len(problems), problems[0]))
                    ok = False
                else:
                    print("case %s: ok (clean for every check)" % name)
            else:
                # And the failing sheet must fail for the note being too long, and for nothing else. On an NTS sheet
                # the missing scale is expected as well - that is the state the sheet is in, not a second defect this
                # case is smuggling in.
                allowed = ["the title block prints no scale"] if not scaled else []
                extra = [p for p in problems if p not in trimmed and not any(a in p for a in allowed)]
                if not trimmed or extra:
                    print("case %s: FAIL (wanted a trim failure and nothing else, got: %s)" % (name, problems))
                    ok = False
                elif "right" not in trimmed[0] or "Landing bars" not in trimmed[0]:
                    print("case %s: FAIL (the failure does not name the edge and the line: %s)"
                          % (name, trimmed[0]))
                    ok = False
                elif "%" not in trimmed[0]:
                    print("case %s: FAIL (the overflow must be reported as a share of the border: %s)"
                          % (name, trimmed[0]))
                    ok = False
                else:
                    print("case %s: ok (%s)" % (name, trimmed[0]))
    print("cases: " + ("all as expected" if ok else "a case did not behave"))
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
