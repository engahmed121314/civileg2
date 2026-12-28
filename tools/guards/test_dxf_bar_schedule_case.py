#!/usr/bin/env python3
"""dxf_bar_schedule must fail a sheet whose schedule is wrong and pass one whose schedule is right.

The guard reads a produced DXF, so the cases here are DXF files written to a temporary directory: one sheet
that is correct in every respect, and four that each break exactly one thing - a row's weight, the total, a
mark's label, and a sheet with no schedule at all. The last one must exit 2, not 0: a run that checked
nothing is not a pass.

Run: python3 tools/guards/test_dxf_bar_schedule_case.py
"""
import importlib.util
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("g", HERE / "dxf_bar_schedule.py")
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)

HEADER_Y = 600.0
ROW_PITCH = 100.0


def text_entity(x, y, value):
    return "0\nTEXT\n8\nTEXT\n10\n%g\n20\n%g\n40\n2.5\n1\n%s\n" % (x, y, value)


# The headings every produced sheet prints: ElementDxfDrawings.scheduleRows abbreviates the compact panel's
# columns to MK / DIA / CUT / SPC / NO / KG so the row fits the panel. This fixture printed the long words
# instead, so it passed while the guard read no schedule on any real sheet at all.
APP_HEADERS = ("MK", "DIA", "CUT", "SPC", "NO", "KG")
BBS_HEADERS = ("MARK", "DIA", "CUT LEN", "SPACING", "COUNT", "KG")


def compact_sheet(rows, total, labels, total_printed=None, heads=APP_HEADERS):
    """A sheet with the compact schedule, in the headings the app prints by default."""
    body = []
    for x, name in zip((0, 600, 1200, 1800, 2400, 3000), heads):
        body.append(text_entity(x, HEADER_Y, name))
    for i, (mark, dia, cut, spacing, count, kg) in enumerate(rows):
        y = HEADER_Y - ROW_PITCH * (i + 1)
        for x, value in ((0, mark), (600, "%%c%d" % dia), (1200, "%g" % cut),
                         (1800, "%g" % spacing), (2400, "%g" % count), (3000, "%g" % kg)):
            body.append(text_entity(x, y, value))
    y = HEADER_Y - ROW_PITCH * (len(rows) + 1)
    body.append(text_entity(0, y, "TOTAL (PRELIMINARY)"))
    body.append(text_entity(3000, y, "%g" % (total if total_printed is None else total_printed)))
    for mark, (x, y) in labels.items():
        body.append(text_entity(x, y, mark))
    return "0\nSECTION\n2\nENTITIES\n" + "".join(body) + "0\nENDSEC\n0\nEOF\n"


def bbs_sheet(rows, total):
    """A sheet with the BBS table, which never labels its marks outside the table."""
    body = []
    for x, name in ((0, "Member"), (1200, "Bar Mark"), (2400, "Dia (mm)"), (3600, "Shape"),
                    (4800, "Qty"), (6000, "Length/bar (mm)"), (7200, "Total (kg)")):
        body.append(text_entity(x, HEADER_Y, name))
    for i, (member, mark, dia, shape, qty, length, kg) in enumerate(rows):
        y = HEADER_Y - ROW_PITCH * (i + 1)
        for x, value in ((0, member), (1200, mark), (2400, "%d" % dia), (3600, shape),
                         (4800, "%g" % qty), (6000, "%g" % length), (7200, "%g" % kg)):
            body.append(text_entity(x, y, value))
    y = HEADER_Y - ROW_PITCH * (len(rows) + 1)
    body.append(text_entity(0, y, "TOTAL STEEL WEIGHT = %g kg" % total))
    return "0\nSECTION\n2\nENTITIES\n" + "".join(body) + "0\nENDSEC\n0\nEOF\n"


def run(files):
    result = subprocess.run([sys.executable, str(HERE / "dxf_bar_schedule.py")] + [str(f) for f in files],
                            capture_output=True, text=True)
    return result.returncode, result.stdout + result.stderr


# Two rows whose printed weights are the ES 262-2/2021 Table 2 values for their size: 10 bars of 4569.4 mm
# of d12 is 40.58 kg, 12 bars of 1182.3 mm of d10 is 8.75 kg. Total 49.3.
GOOD_ROWS = [
    ("1", 12, 4569.4, 125, 10, 40.6),
    ("2", 10, 1182.3, 200, 12, 8.7),
]
GOOD_LABELS = {"1": (1000, 4000), "2": (1400, 4000)}


def main():
    failed = 0
    cases = 0
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)

        def write(name, content):
            path = tmp / name
            path.write_text(content, encoding="utf-8")
            return path

        def expect(name, files, code, needle=None):
            nonlocal failed, cases
            cases += 1
            actual, output = run(files)
            if actual != code:
                print("WRONG EXIT: %s -> %d, wanted %d\n%s" % (name, actual, code, output))
                failed += 1
                return
            if needle and needle not in output:
                print("MISSING EVIDENCE: %s -> wanted %r in\n%s" % (name, needle, output))
                failed += 1
                return
            print("ok: %s" % name)

        good = write("good.dxf", compact_sheet(GOOD_ROWS, 49.3, GOOD_LABELS))
        expect("a correct sheet passes", [good], 0, "1 sheets, 2 rows, 2 marks, OK")

        # The same schedule in the long headings a BBS table prints: both vocabularies are read, so a sheet
        # written either way is checked rather than passed over as "nothing checked".
        expect("a sheet in the long headings is read too",
               [write("long-heads.dxf", compact_sheet(GOOD_ROWS, 49.3, GOOD_LABELS, heads=BBS_HEADERS))],
               0, "1 sheets, 2 rows, 2 marks, OK")

        # A row whose printed weight is not count x cut length x unit weight: 10 x 4569.4 mm of d12 is 40.58.
        bad_row = list(GOOD_ROWS)
        bad_row[0] = ("1", 12, 4569.4, 125, 10, 34.8)
        expect("a wrong row weight fails", [write("bad-row.dxf", compact_sheet(bad_row, 49.3, GOOD_LABELS))],
               1, "prints 34.8 kg")

        # Rows that do not add up to the printed total.
        expect("a wrong total fails", [write("bad-total.dxf", compact_sheet(GOOD_ROWS, 49.3, GOOD_LABELS,
                                                                          total_printed=57.5))],
               1, "TOTAL prints 57.5 kg")

        # A schedule row whose mark is labelled nowhere on the sheet.
        expect("an unlabelled mark fails",
               [write("bad-label.dxf", compact_sheet(GOOD_ROWS, 49.3, {"1": (1000, 4000)}))],
               1, "has a row for mark 2, but the mark is labelled nowhere")

        # The BBS table is table-only: its marks are never labelled outside it, and the label check is not
        # applied there, so a correct BBS sheet must pass.
        bbs = [("FS1", "01", 10, "Code 0", 22, 6150, 83.52), ("FS1", "02", 8, "Code 0", 35, 6150, 85.04)]
        expect("a BBS sheet without mark labels passes",
               [write("bbs.dxf", bbs_sheet(bbs, 168.56))], 0, "label check does not apply")

        # A file with no schedule at all: nothing was checked, which is not a pass. The code is 3 and not 2:
        # 2 means a path this guard could not open, and a sheet that opened and held no schedule is a different
        # finding, so a log can say which happened.
        expect("a sheet with no schedule is not a pass",
               [write("empty.dxf", "0\nSECTION\n2\nENTITIES\n0\nENDSEC\n0\nEOF\n")], 3, "NOTHING CHECKED")

        # The guard is given a file it cannot read a schedule from and a good sheet: the good one still checks.
        expect("one sheet without a schedule does not hide the others",
               [write("empty2.dxf", "0\nSECTION\n2\nENTITIES\n0\nENDSEC\n0\nEOF\n"), good], 0,
               "1 sheets, 2 rows, 2 marks, OK")

    if failed:
        print("\n%d of %d case(s) wrong." % (failed, cases))
        return 1
    print("%d cases, OK" % cases)
    return 0


if __name__ == "__main__":
    sys.exit(main())
