#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""Case test for the cross-check between the drawing and the report.

The check has one legitimate claim: a bar detailed on the drawing is missing from the report. Run 51231264967 failed the
retaining wall on a comparison that measured the shape of the text instead. The drawing prints
"STEM MAIN 11%%c16, SPACING 250 mm, COVER 50 mm (EARTH FACE)." - a sentence naming a bar - and the report prints the same
bar in its own table and in "Result: 4%%c16 per m". The check counted the sentence as a callout of eleven 16 mm bars and
then demanded the report repeat it as a callout, which it never will: a per-metre statement is not an element's count.

So the comparison is on bars, not on callout shapes:

  every diameter the drawing states has to be stated by the report - that is the failure worth having;
  where both sides print a bar schedule, the counts for a diameter have to agree, which is the sharper claim;
  where a side has no readable schedule, the run says "counts not compared" rather than passing quietly;
  a drawing that states no bar at all stays exit 3, because a comparison over nothing is not a pass;
  and a bar whose diameter matches and whose count does not, with only one table to read, is reported as not compared
  and never as matched.

Run: python tools/ci/test_clause_shape_cross_case.py
"""
import importlib.util
import pathlib
import subprocess
import sys
import tempfile

CHECKER = pathlib.Path(__file__).with_name("check-clause-shape.py")

DRAWING_TABLE = ["MARK", "DIA", "CUT LEN", "SPACING", "COUNT", "KG",
                 "1", "%%c16", "2900", "250", "4", "18.3"]
REPORT_TABLE = ["Member  Bar  Dia  Shape  Qty  Length/bar  Weight  Total",
                "C1  01  16  00  4  2900  18.3  73.2"]
STATEMENT = "STEM MAIN 11%%c16, SPACING 250 mm, COVER 50 mm (EARTH FACE)."
PROSE_16 = ["Stem Reinforcement 4\u00D816", "Result: 4\u00D816 per m"]

failures = []


def load():
    spec = importlib.util.spec_from_file_location("check_clause_shape", CHECKER)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def dxf(texts):
    lines = ["0", "SECTION", "2", "ENTITIES"]
    for text in texts:
        lines += ["0", "TEXT", "1", text]
    lines += ["0", "ENDSEC", "0", "EOF"]
    return "\n".join(lines)


def pdf(path, lines):
    """The smallest PDF the checker will read through pdftotext, carrying `lines` as one page of text."""
    content = "BT /F1 10 Tf 40 780 Td 12 TL " + " ".join("(%s) Tj T*" % l.replace("(", "").replace(")", "") for l in lines) + " ET\n"
    objects = [
        b"<< /Type /Catalog /Pages 2 0 R >>",
        b"<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
        b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
        b"<< /Length " + str(len(content)).encode() + b" >>\nstream\n" + content.encode() + b"endstream",
        b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
    ]
    out = bytearray(b"%PDF-1.4\n")
    offsets = []
    for number, body in enumerate(objects, 1):
        offsets.append(len(out))
        out += str(number).encode() + b" 0 obj\n" + body + b"\nendobj\n"
    xref = len(out)
    out += b"xref\n0 " + str(len(objects) + 1).encode() + b"\n0000000000 65535 f \n"
    for offset in offsets:
        out += ("%010d 00000 n \n" % offset).encode()
    out += (b"trailer\n<< /Size " + str(len(objects) + 1).encode() + b" /Root 1 0 R >>\nstartxref\n"
            + str(xref).encode() + b"\n%%EOF\n")
    path.write_bytes(bytes(out))


def main():
    glyphs = load()
    drawing = dxf(DRAWING_TABLE)
    report_table = "\n".join(REPORT_TABLE)

    # 1. A diameter on the drawing that is in no report at all.
    problems, _, _, _ = glyphs.cross_check("\n".join(PROSE_16), dxf(DRAWING_TABLE + ["2", "%%c20", "1200", "200", "2", "9.5"]))
    if not any("diameter 20" in p for p in problems):
        failures.append("a diameter in no report reported %r, wanted the missing bar named" % (problems,))

    # 2. Both sides have a table and the counts disagree.
    drawing_counts = dxf(DRAWING_TABLE)
    report_counts = "\n".join(["Member  Bar  Dia  Shape  Qty  Length/bar  Weight  Total",
                               "C1  01  16  00  6  2900  18.3  109.8"])
    problems, notes, _, _ = glyphs.cross_check(report_counts, drawing_counts)
    if not any("disagree about how many bars" in p for p in problems):
        failures.append("a count that disagrees reported %r, wanted the disagreement named" % (problems,))

    # 3. One side has no readable schedule: the run says so, and the diameter check still ran.
    problems, notes, _, _ = glyphs.cross_check("\n".join(PROSE_16), drawing_counts)
    if problems:
        failures.append("a matching diameter with one table reported %r" % (problems,))
    if not any("counts not compared" in n for n in notes):
        failures.append("one readable table produced notes %r, wanted counts not compared" % (notes,))

    # 5. A bar whose count differs with only one table: not compared, and never reported as matched.
    problems, notes, _, _ = glyphs.cross_check("Result: 9\u00D816 per m", drawing_counts)
    if problems:
        failures.append("a count that could not be compared reported %r" % (problems,))
    if not any("not checked" in n or "counts not compared" in n for n in notes):
        failures.append("an uncomparable count produced notes %r, wanted the reader told it was not checked" % (notes,))

    # 6. The statement shape takes part: the drawing states the bar in a sentence, the report in prose.
    problems, _, _, _ = glyphs.cross_check("\n".join(PROSE_16), dxf([STATEMENT]))
    if problems:
        failures.append("a bar stated in a sentence reported %r, and the report states the same bar" % (problems,))

    # 4. Nothing on either side is exit 3, not a pass.
    with tempfile.TemporaryDirectory() as td:
        empty_dxf = pathlib.Path(td) / "sheet.dxf"
        empty_dxf.write_text(dxf(["PLAN - COLUMNS AND FOOTINGS", "ALL DIMENSIONS IN MILLIMETRES"]), encoding="utf-8")
        empty_pdf = pathlib.Path(td) / "report.pdf"
        pdf(empty_pdf, ["PLAN - COLUMNS AND FOOTINGS"])
        done = subprocess.run([sys.executable, str(CHECKER), "--require-callouts", "0", "--dxf", str(empty_dxf),
                               str(empty_pdf)], capture_output=True, text=True)
        if done.returncode != 3:
            failures.append("a drawing and a report with no bars exited %d, wanted 3\n%s" % (done.returncode, done.stdout))

    if failures:
        print("clause shape cross: FAILED")
        for f in failures:
            print("  " + f)
        return 1
    print("clause shape cross: OK - a diameter in no report fails, a count that disagrees fails, one readable table "
          "says counts not compared, a bar that could not be compared is never reported as matched, a bar stated in a "
          "sentence still takes part, and two files with no bars stay exit 3")
    return 0


if __name__ == "__main__":
    sys.exit(main())
