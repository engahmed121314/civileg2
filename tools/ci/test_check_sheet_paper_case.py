"""check-sheet-paper must fail a sheet whose border is not the paper its title block declares, and a sheet whose
text runs off that paper.

Two rules, one file, because they are two questions about the same border and a case set that covers one of them
leaves the other unguarded:

  declares A3, border A3        the paper check has to pass it
  declares A3, border A4        it has to fail - this is the case a constant would wave through, and it is the
                                shape of a sheet that changed paper on one side of the code and not the other
  declares nothing              it has to fail: a sheet that does not say what it prints on cannot be checked

  clean    notes well inside the border                    must pass, and pass every other check too
  full     a note exactly as wide as the paper's usable width   must pass: this is the case the wrap produces on
                                                          every sheet, and a margin rule would fail it
  wide     the same sheet with one note long enough to run past the right edge
                                                          must fail, naming the edge, the millimetres at the
                                                          sheet's own scale, the share and the line
  nts      the same overflow on a sheet that prints no scale  must fail the same way: the share of the border is
                                                          the measurement that survives a missing scale

The census gained a second question, and it gets its own three cases: which of the three frame paths drew a sheet,
because the same body height on paper means three different things depending on the answer.

  A  the border is a paper edge at the sheet's own scale - A3 at 1:100 is a 42000 x 29700 border - so the sheet is
     the paper multiplied by the denominator and its text is the paper's text height times that same number
  B  a model-space frame that states a scale which is not the sheet's: the seismic sheet is 470 x 580 model mm with
     a title block reading 1:100, so its "1:100" describes the drawing inside the frame, not the sheet
  C  no scale at all: the composer fitted no standard denominator, kept the model drawing and wrote NTS, so its text
     is sized from the drawing's short side and prints at no fixed height on any paper

The census is asked for the family, not told: it reads the border and the scale and decides, so these cases feed it
the three shapes and check the letter it prints. The declared paper name is not part of the decision - a sheet can be
on the paper path and carry no declaration, and one of these three is exactly that sheet.

The files are written as the smallest DXF the checker reads: a SHEET border, a scale string, the declaration line
and the text being measured. The checker is run as a subprocess, the way CI runs it, so the cases exercise the
same entry point the gate does.

Run: python3 tools/ci/test_check_sheet_paper_case.py
"""
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
CASE = HERE / "check-sheet-paper.py"

# 2.5 mm of paper at 1:100, the body height every fixture prints in.
BODY = 250
A4_W_MM, A4_H_MM = 297.0, 210.0
# The border's left edge, so a note drawn from x = 0 starts inside the paper.
LEFT = -1656


def dxf(border_w_mm, border_h_mm, declared, denominator=100, note=None, scale="SCALE: 1:%d"):
    """A sheet: a SHEET border, a scale string, the declaration line, a body line, and optionally one long note."""
    w, h = border_w_mm * denominator, border_h_mm * denominator
    parts = ["0", "SECTION", "2", "ENTITIES"]
    parts += ["0", "LWPOLYLINE", "8", "SHEET", "90", "4", "70", "1"]
    for x, y in ((LEFT, 0.0), (LEFT + w, 0.0), (LEFT + w, h), (LEFT, h)):
        parts += ["10", "%.3f" % x, "20", "%.3f" % y]
    texts = [(scale % denominator if "%d" in scale else scale, 600.0, 1200.0)]
    if declared:
        texts.append((declared, 600.0, 1200.0))
    texts.append(("REVIEW ONLY - NOT A FABRICATION DETAIL", 1200.0, 2400.0))
    if note:
        texts.append((note, 0.0, h - 5000.0))
    for text, x, y in texts:
        parts += ["0", "TEXT", "8", "TITLE", "10", "%.3f" % x, "20", "%.3f" % y,
                  "40", "%.3f" % BODY, "1", text]
    parts += ["0", "ENDSEC", "0", "EOF"]
    return "\n".join(parts) + "\n"


def note_of_width(model_mm):
    """A note whose measured width is about model_mm at the body height."""
    chars = max(1, int(round(model_mm / (0.68 * BODY))))
    return ("Landing bars: one-way solid slab under the code's clause, spanning the short side. " * 20)[:chars]


def run(label, body, want_ok, want_lines=(), forbid_lines=()):
    root = Path(tempfile.mkdtemp(prefix="paper-"))
    page = root / "page"
    page.mkdir()
    (page / "03-drawing.dxf").write_text(body, encoding="utf-8")
    got = subprocess.run([sys.executable, str(CASE), str(root)], capture_output=True, text=True)
    ok = (got.returncode == 0) == want_ok
    out = got.stdout
    for line in want_lines:
        if line not in out:
            ok = False
    for line in forbid_lines:
        if line in out:
            ok = False
    print(("ok   " if ok else "FAIL ") + label)
    if not ok:
        print("     exit %d\n%s" % (got.returncode, out.strip()[-700:]))
    return ok


def run_census(label, body, want_lines=(), forbid_lines=()):
    """The census mode: a table of numbers, no verdict, and never a non-zero exit."""
    root = Path(tempfile.mkdtemp(prefix="census-"))
    page = root / "page"
    page.mkdir()
    (page / "03-drawing.dxf").write_text(body, encoding="utf-8")
    got = subprocess.run([sys.executable, str(CASE), "--census", str(root)], capture_output=True, text=True)
    ok = got.returncode == 0
    out = got.stdout
    for line in want_lines:
        if line not in out:
            ok = False
    for line in forbid_lines:
        if line in out:
            ok = False
    print(("ok   " if ok else "FAIL ") + label)
    if not ok:
        print("     exit %d\n%s" % (got.returncode, out.strip()[-700:]))
    return ok


bad = []

bad += [] if run("pass    a sheet that declares A3 and draws A3", dxf(420.0, 297.0, "A3 LANDSCAPE"), True) else ["a3"]
# The census is the report-only mode the workflow runs before the paper check can fail a build: it has to exit 0 on
# a sheet the verdict fails, and it has to keep the two defects apart - text that is too small and text that runs off
# the border are different fixes and must not be one number.
bad += [] if run_census("census  a sheet the verdict fails still exits 0 and gets a row",
                        dxf(A4_W_MM, A4_H_MM, "A3 LANDSCAPE"), want_lines=["paper census", "page"]) else ["census-exit"]
bad += [] if run_census("census  a border crossing is counted separately from the text height",
                        dxf(420.0, 297.0, "A3 LANDSCAPE", note=note_of_width(46000)),
                        want_lines=["1 run text past their border", "0 print body text under"]) else ["census-columns"]
# The frame family. One page per fixture, so the summary line says which family it was filed under without any
# column arithmetic: exactly one of the three counts is 1 and the other two are 0.
bad += [] if run_census("frame   a border that is the paper at its own scale is A",
                        dxf(420.0, 297.0, "A3 LANDSCAPE"),
                        want_lines=["scale  frame", "frames: A (paper x scale) 1, B (model frame with a scale) 0, C (no scale) 0"]) else ["frame-a"]
bad += [] if run_census("frame   a model-space frame that states a scale is B",
                        dxf(470.0, 580.0, "A3 LANDSCAPE"),
                        want_lines=["frames: A (paper x scale) 0, B (model frame with a scale) 1, C (no scale) 0"]) else ["frame-b"]
bad += [] if run_census("frame   a sheet with no scale is C, and says no scale rather than no border",
                        dxf(A4_W_MM, A4_H_MM, "A4 LANDSCAPE", scale="SCALE: NTS"),
                        want_lines=["frames: A (paper x scale) 0, B (model frame with a scale) 0, C (no scale) 1",
                                    "no scale"],
                        forbid_lines=["no border"]) else ["frame-c"]
bad += [] if run("fail    a sheet that declares A3 and draws A4", dxf(A4_W_MM, A4_H_MM, "A3 LANDSCAPE"), False,
                 want_lines=["declares A3 LANDSCAPE but its border is"]) else ["mismatch"]
bad += [] if run("fail    a sheet that declares nothing", dxf(420.0, 297.0, None), False,
                 want_lines=["does not state its paper size"]) else ["undeclared"]

# The text rule. Every one of these sheets declares A4 and draws A4, so the paper rule is satisfied and the only
# question is whether the note stayed on the paper.
clean = dxf(A4_W_MM, A4_H_MM, "A4 LANDSCAPE", note=note_of_width(20000))
full = dxf(A4_W_MM, A4_H_MM, "A4 LANDSCAPE", note=note_of_width(28000))
wide = dxf(A4_W_MM, A4_H_MM, "A4 LANDSCAPE", note=note_of_width(34000))
nts = dxf(A4_W_MM, A4_H_MM, "A4 LANDSCAPE", note=note_of_width(34000), scale="SCALE: NTS")

bad += [] if run("pass    a sheet whose notes are well inside the border", clean, True,
                 forbid_lines=["a text line"]) else ["clean"]
bad += [] if run("pass    a note as wide as the usable paper", full, True,
                 forbid_lines=["a text line"]) else ["full"]
bad += [] if run("fail    a note that runs past the right edge", wide, False,
                 want_lines=["a text line's box crosses the border's right edge", "%",
                             "mm of paper at 1:100"]) else ["wide"]
bad += [] if run("fail    the same overflow on a sheet with no scale", nts, False,
                 want_lines=["a text line's box crosses the border"]) else ["nts"]

print("cases: " + ("all as expected" if not bad else "failed: " + ", ".join(bad)))
sys.exit(1 if bad else 0)
