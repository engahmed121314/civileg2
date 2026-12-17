#!/usr/bin/env python3
"""The sheet-glyph check's own test: what a callout is, in each of the two files.

The check exists because two defects were invisible to "no non-ASCII text": a bar callout that lost its diameter
sign printed "3214 @ 250mm" where 32 of 14 was meant, and a clause label printed "6-5-3-6 ()" where the item
letter had been.

The rule is not the same in the two files, and this test is what keeps them apart:

  the PDF is a report   its text layer carries the reinforcement tables and the notes as well as the drawing's
                        annotations, so a callout there is normally part of a longer line -
                        "Main Reinforcement    25\\u00D812 @ 200 mm". The check searches within the line and still
                        requires count, diameter sign and spacing, so a callout that lost either one fails.

  the DXF is a drawing  one text entity is one annotation, so the whole entity must be the callout. A label
                        glued in front of the bars is a defect there, not a formatting accident.

Every case below is a real PDF and a real DXF written by this test, read back through pdftotext and the DXF group
codes, so it exercises the same path the page-artifact run does and not a re-implementation of it.

Usage: python tools/ci/test_sheet_glyphs_case.py
Exit: 0 every case behaves as stated, 1 a case did not.
"""
import os
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
CHECKER = os.path.join(HERE, "check-sheet-glyphs.py")
BAR = "\\330"  # the diameter sign in WinAnsiEncoding, which is what the app's PDF font writes


def build_pdf(path, runs):
    """One page, one text run per (x, text). Two runs at the same y become one line in pdftotext -layout.

    That is the whole point: the table row that failed on 17 Dec is a label at one x and a callout at another,
    and it reaches the checker as a single line with a run of spaces in the middle.
    """
    content = []
    for x, y, text in runs:
        content.append("BT /F1 10 Tf %d %d Td (%s) Tj ET" % (x, y, text))
    stream = "\n".join(content).encode("latin-1")
    objects = [
        b"<</Type/Catalog/Pages 2 0 R>>",
        b"<</Type/Pages/Kids[3 0 R]/Count 1>>",
        b"<</Type/Page/Parent 2 0 R/MediaBox[0 0 595 842]"
        b"/Resources<</Font<</F1 4 0 R>>>>/Contents 5 0 R>>",
        b"<</Type/Font/Subtype/Type1/BaseFont/Helvetica/Encoding/WinAnsiEncoding>>",
        b"<</Length %d>>\nstream\n" % len(stream) + stream + b"\nendstream",
    ]
    out = bytearray(b"%PDF-1.4\n")
    offsets = []
    for index, body in enumerate(objects, start=1):
        offsets.append(len(out))
        out += b"%d 0 obj" % index + body + b"endobj\n"
    xref = len(out)
    out += b"xref\n0 %d\n" % (len(objects) + 1)
    out += b"0000000000 65535 f \n"
    for offset in offsets:
        out += b"%010d 00000 n \n" % offset
    out += b"trailer<</Size %d/Root 1 0 R>>\nstartxref\n%d\n%%%%EOF\n" % (len(objects) + 1, xref)
    with open(path, "wb") as handle:
        handle.write(bytes(out))


def build_dxf(path, entities):
    """The group codes the checker reads: code 0 names the entity, code 1 carries its text."""
    lines = []
    for text in entities:
        lines.append("0")
        lines.append("TEXT")
        lines.append("1")
        lines.append(text)
    lines.append("0")
    lines.append("EOF")
    with open(path, "w", encoding="utf-8") as handle:
        handle.write("\n".join(lines) + "\n")


def run(pdf_runs, dxf_entities):
    work = tempfile.mkdtemp(prefix="glyphs-")
    pdf = os.path.join(work, "report.pdf")
    dxf = os.path.join(work, "drawing.dxf")
    build_pdf(pdf, pdf_runs)
    build_dxf(dxf, dxf_entities)
    done = subprocess.run([sys.executable, CHECKER, pdf, dxf], capture_output=True, text=True)
    return done.returncode, done.stdout + done.stderr


def case(name, pdf_runs, dxf_entities, want_exit, want_in_output):
    code, output = run(pdf_runs, dxf_entities)
    if code != want_exit:
        print("FAIL %s: exit %d, wanted %d\n%s" % (name, code, want_exit, output))
        return False
    for fragment in want_in_output:
        if fragment not in output:
            print("FAIL %s: %r is not in the output\n%s" % (name, fragment, output))
            return False
    print("ok   %s" % name)
    return True


def main():
    ok = True
    good_dxf = ["25%%c12 @ 200 mm"]

    # The callout inside a table row: a label at one x, the callout at another, which is how the report prints
    # almost every callout it has. This is the case that failed on master and passes here.
    ok &= case(
        "a callout inside a table row is a callout",
        [(50, 800, "Main Reinforcement"), (200, 800, "25" + BAR + "12 @ 200 mm")],
        good_dxf,
        0,
        ["pdf_callouts=1", "dxf_callouts=1", "problems=0"],
    )

    # A note sentence about a bar. Same rule: the callout is in there, whole.
    ok &= case(
        "a note sentence carrying a callout is a callout",
        [(50, 800, "Main reinforcement: 8 " + BAR + "12 @ 125 mm (905 mm\\262/m);")],
        good_dxf,
        0,
        ["pdf_callouts=1", "problems=0"],
    )

    # The 12 Dec string: the diameter sign is gone, so 32 of 14 reads as 3214. It must still fail, and the
    # problem must name the line.
    ok &= case(
        "a callout that lost its diameter sign still fails",
        [(50, 800, "3214 @ 250 mm")],
        ["32%%c14 @ 250 mm"],
        1,
        ["pdf: a callout that does not parse as count, diameter, spacing", "3214 @ 250 mm"],
    )

    # A callout with no count. Searching within the line must not turn "no count" into "a callout".
    ok &= case(
        "a callout that lost its count still fails",
        [(50, 800, "Stirrups"), (200, 800, BAR + "8 @ 200 mm")],
        good_dxf,
        1,
        ["pdf: a callout that does not parse as count, diameter, spacing"],
    )

    # The DXF side did not loosen: one entity is one annotation, so a label in front of the bars is a defect.
    ok &= case(
        "the DXF entity must be the callout alone",
        [(50, 800, "25" + BAR + "12 @ 200 mm")],
        ["Main Reinforcement 25%%c12 @ 200 mm"],
        1,
        ["dxf: a callout that does not parse as count, diameter, spacing", "dxf_callouts=0"],
    )

    # Two callouts on one line are both counted, so a second one cannot hide behind the first.
    ok &= case(
        "two callouts on one line are both counted",
        [(50, 800, "Top 12" + BAR + "16 @ 150 mm, bottom 8" + BAR + "12 @ 200 mm")],
        ["12%%c16 @ 150 mm", "8%%c12 @ 200 mm"],
        0,
        ["pdf_callouts=2", "dxf_callouts=2", "problems=0"],
    )

    # The range checks still fire on a callout the search found.
    ok &= case(
        "a bar the app does not offer still fails",
        [(50, 800, "Main 25" + BAR + "13 @ 200 mm")],
        good_dxf,
        1,
        ["callout diameter 13 is not a bar the app offers"],
    )

    # A sheet that prints a diameter sign and no callout at all is not a clean sheet.
    ok &= case(
        "a diameter sign with no callout is not a clean sheet",
        [(50, 800, "Reinforcement as shown")],
        [BAR.replace("\\330", "%%c") + "12 @ 200"],
        1,
        ["the sheet prints a diameter sign but no callout parses"],
    )

    print("sheet-glyph check case test: %s" % ("OK" if ok else "FAILED"))
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
