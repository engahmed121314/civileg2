#!/usr/bin/env python3
"""check-sheet-paper must fail a sheet whose border is not the paper its title block declares.

The two cases that matter, and neither can be seen from the source that drew the sheet:

  declares A3, border A3     the paper check has to pass it
  declares A3, border A4     it has to fail - this is the case a constant would wave through, and it is the shape of
                             a sheet that changed paper on one side of the code and not the other

The files are written as the smallest DXF the checker reads: a SHEET border, a scale string and the declaration line.

Run: python3 tools/ci/test_check_sheet_paper_case.py
"""
import importlib.util, subprocess, sys, tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
CASE = HERE / "check-sheet-paper.py"


def dxf(border_w_mm, border_h_mm, declared, denominator=50):
    w, h = border_w_mm * denominator, border_h_mm * denominator
    parts = ["0", "SECTION", "2", "ENTITIES"]
    parts += ["0", "LWPOLYLINE", "8", "SHEET", "90", "4", "70", "1"]
    for x, y in ((0.0, 0.0), (w, 0.0), (w, h), (0.0, h)):
        parts += ["10", "%.3f" % x, "20", "%.3f" % y]
    for text, x, y, height in (("SCALE: 1:%d" % denominator, 600.0, 600.0, 2.5 * denominator),
                               (declared, 600.0, 900.0, 2.5 * denominator)):
        parts += ["0", "TEXT", "8", "TITLE", "10", "%.3f" % x, "20", "%.3f" % y,
                  "40", "%.3f" % height, "1", text]
    parts += ["0", "ENDSEC", "0", "EOF"]
    return "\n".join(parts) + "\n"


def run(label, body, want_ok):
    root = Path(tempfile.mkdtemp(prefix="paper-"))
    page = root / "page"
    page.mkdir()
    (page / "03-drawing.dxf").write_text(body, encoding="utf-8")
    got = subprocess.run([sys.executable, str(CASE), str(root)], capture_output=True, text=True)
    ok = (got.returncode == 0) == want_ok
    print(("ok   " if ok else "FAIL ") + label)
    if not ok:
        print("     exit %d\n%s" % (got.returncode, got.stdout.strip()[-600:]))
    return ok


bad = []
bad += [] if run("pass    a sheet that declares A3 and draws A3", dxf(420.0, 297.0, "A3 LANDSCAPE"), True) else ["a3"]
bad += [] if run("fail    a sheet that declares A3 and draws A4", dxf(297.0, 210.0, "A3 LANDSCAPE"), False) else ["mismatch"]
bad += [] if run("fail    a sheet that declares nothing", dxf(420.0, 297.0, "DRAWING"), False) else ["undeclared"]
sys.exit(1 if bad else 0)
