#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""The clause-shape checker's own test for the bar-schedule reading, and for the DXF reader under it.

Both directions, because a checker that only ever runs green proves nothing:
  a well-formed schedule is read, row by row, and the run is clean;
  a sheet with no schedule fails when a schedule was required, and says so in its own words;
  a row whose DIA cell is not a diameter fails, naming the mark;
  a row whose MARK is "1" is still read in the right cells - the DXF reader used to take a text
  value that looks like a group code for a code, which shifted every cell after it;
  a layout PDF's table (one line per row, columns by character offset) is read as well;
  and the callout path a drawing without a schedule uses is unchanged.

Run: python tools/ci/test_clause_shape_schedule_case.py
"""
import pathlib
import subprocess
import sys
import tempfile

CHECKER = pathlib.Path(__file__).with_name("check-clause-shape.py")
HEADER = ["MARK", "DIA", "CUT LEN", "SPACING", "COUNT", "KG"]
failures = []


def dxf(cells):
    """A minimal DXF whose ENTITIES section carries one text entity per cell."""
    lines = ["0", "SECTION", "2", "ENTITIES"]
    for cell in cells:
        lines += ["  1", cell]
    lines += ["0", "ENDSEC", "0", "EOF"]
    return "\n".join(lines)


def run(args):
    r = subprocess.run([sys.executable, str(CHECKER), *args], capture_output=True, text=True)
    return r.returncode, r.stdout + r.stderr


def expect(label, code, out, want_code, want_text):
    if code != want_code:
        failures.append(f"{label}: exit {code}, wanted {want_code}\n{out}")
        return
    if want_text not in out:
        failures.append(f"{label}: output does not contain {want_text!r}\n{out}")


def write(text):
    path = pathlib.Path(tempfile.mkdtemp(prefix="clause-shape-")) / "sheet.dxf"
    path.write_text(text, encoding="utf-8")
    return str(path)


def pdf_table(heading, rows):
    """A layout-PDF page: one line per row, columns held by character offset, exactly as pdftotext -layout writes it."""
    lines = ["6. Bar Bending Schedule", "", heading, ""]
    for row in rows:
        lines += [row, ""]
    lines += ["", "7. Bill of Quantities", ""]
    return "\n".join(lines)


def main():
    rows = ["1", "%%c16", "2100", "150", "24", "33.1",
            "2", "%%c12", "1900", "200", "12", "13.4"]

    path = write(dxf(HEADER + rows))
    code, out = run(["--require-callouts", "0", "--require-schedule", "1", path])
    expect("a schedule is read", code, out, 0, "schedule_rows=2")
    expect("a clean schedule has no problems", code, out, 0, "problems=0")

    # The report's own schedule table, which is a different shape from the DXF's: Member / Bar / Dia / Shape / Qty /
    # Length per bar / Weight / Total, one line per row, with the Dia heading wrapped onto a second line. The strap
    # footing page printed this table and the checker read zero rows from it, so the page was reported as having no
    # schedule while its report carried five.
    heading = ("    Member           Bar            Dia        Shape           Qty          Length/bar (mm)"
               "             Weight (kg)          Total (kg)")
    wrapped = "                                   (mm)"
    report_rows = [
        "SF1-F1         11                    16            0           20                  1350"
        "                      2.13              42.67",
        "SF1            01                    16            0            3                  4000"
        "                      6.32              18.96",
    ]
    path = write(pdf_table(heading, [wrapped] + report_rows))
    code, out = run(["--require-callouts", "0", "--require-schedule", "1", path])
    expect("the report's own schedule table is read", code, out, 0, "schedule_rows=2")
    expect("the report's schedule table has no problems", code, out, 0, "problems=0")

    # A row whose Dia cell is empty is the lost diameter in the report's table, and is reported as such.
    broken = ["SF1-F1         11                    -            0           20                  1350"
              "                      2.13              42.67"]
    path = write(pdf_table(heading, [wrapped] + broken))
    code, out = run(["--require-callouts", "0", "--require-schedule", "1", path])
    # Two problems, and both are right: the row is reported for the missing diameter, and because a broken row is
    # not counted it also leaves the page with no readable schedule. The exit code is the schedule one.
    expect("a report row with no diameter fails", code, out, 4, "has no bar diameter in its DIA cell")
    expect("and the page is also read as having no schedule", code, out, 4, "0 schedule row(s) read, 1 required")

    path = write(dxf(["STRAP FOOTING", "MAIN 4\u00d820"]))
    code, out = run(["--require-callouts", "0", "--require-schedule", "1", path])
    expect("no schedule when one is required", code, out, 4, "0 schedule row(s) read, 1 required")

    bad = list(rows)
    bad[1] = "16"  # DIA cell without a diameter sign
    path = write(dxf(HEADER + bad))
    code, out = run(["--require-callouts", "0", "--require-schedule", "1", path])
    expect("a DIA cell with no diameter", code, out, 4, "has no bar diameter in its DIA cell: '16'")

    # The MARK column is 1, 2, 3 on a real schedule, so the reader must not mistake a value for a code.
    path = write(dxf(HEADER + rows))
    code, out = run(["--require-callouts", "0", "--require-schedule", "2", path])
    expect("two rows, marks 1 and 2", code, out, 0, "schedule_rows=2")

    # The same table as a layout PDF puts it: one line per row, columns separated by runs of spaces.
    layout = "\n".join([
        "STRAP FOOTING",
        "MARK      DIA      CUT LEN   SPACING   COUNT   KG",
        "1         \u00d816     2100      150       24      33.1",
        "2         \u00d812     1900      200       12      13.4",
    ])
    path = write(layout)
    code, out = run(["--require-callouts", "0", "--require-schedule", "1", path])
    expect("a layout table is read", code, out, 0, "schedule_rows=2")

    # A beam's stirrups are spaced 117.6 mm in the end zones and 200 mm between them, and the schedule states
    # both in the one SPACING cell. That is a spacing, not a malformed number: read the row, do not report it.
    two_zone = ["1", "%%c20", "4900", "-", "3", "36.3",
                "2", "%%c16", "4900", "-", "2", "15.5",
                "3", "%%c10", "1490", "117.6/200", "38", "34.9"]
    path = write(dxf(HEADER + two_zone))
    code, out = run(["--require-callouts", "0", "--require-schedule", "3", path])
    expect("a two-zone spacing cell is a spacing", code, out, 0, "schedule_rows=3")

    # The app's check-row format is a demand against its limit, "0.393 / 0.250 %", printed on every page and
    # every sheet. Cells in that shape are a check row, never a row of the bar schedule, so they are skipped
    # rather than read as a mark with a broken spacing.
    with_check_row = rows + ["0.393 / 0.250 %", "0.393", "/ 0.250", "%"]
    path = write(dxf(HEADER + with_check_row))
    code, out = run(["--require-callouts", "0", "--require-schedule", "2", path])
    expect("a check row is not a schedule row", code, out, 0, "problems=0")

    # A drawing with callouts and no schedule is unaffected when no schedule is required.
    path = write(dxf(["MAIN 4\u00d820", "24\u00d816 @ 150"]))
    code, out = run(["--require-callouts", "1", path])
    expect("the callout path is unchanged", code, out, 0, "callouts=2")

    # A sheet with neither callouts nor a schedule still fails the callout requirement it was given.
    path = write(dxf(["STRAP FOOTING"]))
    code, out = run(["--require-callouts", "1", path])
    expect("neither callouts nor a schedule", code, out, 4, "no bar schedule was read")

    if failures:
        print("clause-shape schedule: FAILED")
        for f in failures:
            print("  " + f.replace("\n", "\n  "))
        return 1
    print("clause-shape schedule: OK - reads a DXF schedule and a layout table, fails on no rows and on a bad DIA cell, keeps a MARK of 1 in its own cell, reads a two-zone spacing as a spacing, does not read a check row as a schedule row, and leaves the callout path alone")
    return 0


if __name__ == "__main__":
    sys.exit(main())
