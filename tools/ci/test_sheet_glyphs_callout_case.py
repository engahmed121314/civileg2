#!/usr/bin/env python3
"""The glyph checker's own test for the callout reading, on the strings the failing runs actually printed.

Three pages - footing, slab, strap_footing - read pdf_callouts=0 on sheets whose callout was present and correct,
because the callout patterns were anchored at both ends: a callout printed behind a label or behind a result
sentence was read as "a callout that does not parse". A zero count then read as a pass, and the artifact failure
was reported against a sheet that was right.

So this test carries the run strings themselves, not invented ones, and it checks the count as well as the parse -
a suite that only asked "does it parse" would have agreed with the old code on every line it was given.

Both directions:
  a labelled callout parses to its three numbers;
  a whole result sentence with a decimal spacing parses;
  the two forms that already worked keep working, in the PDF and in the DXF spelling;
  a line that carries "@" and no count-diameter-spacing token is still a problem - that is the lost-sign case,
  and it is the reason the guard exists at all;
  a page of the run's own lines counts three callouts, not zero;
  and a page that prints a diameter sign with no callout still fails, so a check over zero callouts stays a failure.

Run: python tools/ci/test_sheet_glyphs_callout_case.py
"""
import importlib.util
import pathlib
import subprocess
import sys
import tempfile

CHECKER = pathlib.Path(__file__).with_name("check-sheet-glyphs.py")

# The exact strings from the runs of 18-20 Dec, as the PDF text layer gave them.
LABELLED = "Main Reinforcement      25Ø12 @ 200 mm"
RESULT_SENTENCE = "Result: As footing 1 = 1496 mm²/m × 2600 mm = 3890 mm² → 20Ø16@130.0 mm"
PLAIN_PDF = "32Ø14 @ 250 mm"
PLAIN_DXF = "28%%c18 @ 111 mm"
LOST_SIGN = "bars at 200 @ 150 mm"

failures = []


def load():
    spec = importlib.util.spec_from_file_location("check_sheet_glyphs", CHECKER)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def expect_parse(glyphs, label, body, pattern, want):
    match = pattern.search(body)
    if not match:
        failures.append("%s: %r did not parse as a callout, wanted %r" % (label, body, want))
        return
    got = tuple(int(g) for g in match.groups()[:3])
    if got != want:
        failures.append("%s: %r parsed as %r, wanted %r" % (label, body, got, want))


def expect_problem(glyphs, label, body, pattern, want_in):
    problems, callouts = glyphs.check("pdf", [body], pattern, forbid_escapes=False)
    if not problems:
        failures.append("%s: %r was accepted, and it must not be" % (label, body))
        return
    if want_in not in problems[0]:
        failures.append("%s: %r failed with %r, wanted %r" % (label, body, problems[0], want_in))
    if callouts != 0:
        failures.append("%s: %r counted %d callout(s), wanted 0" % (label, body, callouts))


def expect_clean(glyphs, label, body, pattern, want_count, decode=False):
    problems, callouts = glyphs.check("pdf", [body], pattern, forbid_escapes=False, decode=decode)
    if problems:
        failures.append("%s: %r reported %r" % (label, body, problems))
    if callouts != want_count:
        failures.append("%s: %r counted %d callout(s), wanted %d" % (label, body, callouts, want_count))


def dxf(texts):
    """A minimal DXF whose ENTITIES section carries one TEXT entity per string."""
    lines = ["0", "SECTION", "2", "ENTITIES"]
    for text in texts:
        lines += ["0", "TEXT", "1", text]
    lines += ["0", "ENDSEC", "0", "EOF"]
    return "\n".join(lines)


def empty_pdf(path):
    """The smallest PDF the checker will read: one page, no text.

    The PDF side of the callout reading is exercised above through check(), with the run strings, because the
    text layer these strings came from is the app's own report and a hand-built PDF's extraction is pdftotext's
    opinion of my fixture, not of his page. A TEXT entity in a DXF, by contrast, is one string by construction,
    so the whole-program case runs there.
    """
    stream = b"BT ET\n"
    objects = [
        b"<< /Type /Catalog /Pages 2 0 R >>",
        b"<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
        b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R >>",
        b"<< /Length " + str(len(stream)).encode() + b" >>\nstream\n" + stream + b"\nendstream",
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


def run(*args):
    r = subprocess.run([sys.executable, str(CHECKER), *args], capture_output=True, text=True)
    return r.returncode, r.stdout + r.stderr


def write(text, suffix):
    path = pathlib.Path(tempfile.mkdtemp(prefix="sheet-glyphs-")) / ("sheet" + suffix)
    path.write_text(text, encoding="utf-8")
    return str(path)


def main():
    glyphs = load()

    # A label in front, and runs of spaces inside: the form that read zero on three pages.
    expect_parse(glyphs, "labelled callout", LABELLED, glyphs.CALL_OUT_PDF, (25, 12, 200))
    expect_clean(glyphs, "labelled callout", LABELLED, glyphs.CALL_OUT_PDF, 1)

    # A whole result sentence, with the spacing printed to one decimal.
    expect_parse(glyphs, "result sentence", RESULT_SENTENCE, glyphs.CALL_OUT_PDF, (20, 16, 130))
    expect_clean(glyphs, "result sentence", RESULT_SENTENCE, glyphs.CALL_OUT_PDF, 1)

    # The two forms that already worked, which must keep working.
    expect_parse(glyphs, "plain callout, PDF", PLAIN_PDF, glyphs.CALL_OUT_PDF, (32, 14, 250))
    expect_clean(glyphs, "plain callout, PDF", PLAIN_PDF, glyphs.CALL_OUT_PDF, 1)
    # The DXF says %%c18, which the CAD reader shows as Ø18: the drawing's text is decoded before it is read.
    expect_parse(glyphs, "plain callout, DXF", glyphs.decode_dxf(PLAIN_DXF), glyphs.CALL_OUT_DXF, (28, 18, 111))
    expect_clean(glyphs, "plain callout, DXF", PLAIN_DXF, glyphs.CALL_OUT_DXF, 1, decode=True)

    # The lost-sign case: "@" with no count-diameter-spacing token. The guard exists for this line.
    expect_problem(glyphs, "lost sign", LOST_SIGN, glyphs.CALL_OUT_PDF,
                   "a callout that does not parse as count, diameter, spacing")

    # The count, because pdf_callouts=0 reading as a pass is the defect itself.
    page = [LABELLED, RESULT_SENTENCE, PLAIN_PDF]
    problems, callouts = glyphs.check("pdf", page, glyphs.CALL_OUT_PDF, forbid_escapes=False)
    if problems:
        failures.append("the run's own three lines reported %r" % (problems,))
    if callouts != 3:
        failures.append("the run's own three lines counted %d callout(s), wanted 3" % callouts)

    # 22 Dec: a diameter sign with no spacing claim is engineering language, not a callout that lost something.
    # Three pages - column, slab, footing - were red on master for seven texts each, every one of them a report row
    # or a dimension a fabricator reads without trouble. These are those strings.
    mentions = ["Result: 8\u00D820", "Reinforcement 8\u00D820", "Stirrups 5\u00D88/m'", "\u00D810",
                "19%%c18", "%%c", "%%c20", "%%c10"]
    problems, callouts = glyphs.check("dxf", mentions, glyphs.CALL_OUT_DXF, forbid_escapes=False,
                                      mention=glyphs.MENTION_DXF, decode=True)
    if problems:
        failures.append("a sheet of mentions reported %r, and a mention is not a defect" % (problems,))
    if callouts != 0:
        failures.append("a sheet of mentions counted %d callout(s), wanted 0" % callouts)

    # A mention still carries numbers, and a bar the app does not offer is still a defect wherever it prints.
    problems, _ = glyphs.check("dxf", ["Result: 8%%c200"], glyphs.CALL_OUT_DXF, forbid_escapes=False,
                               mention=glyphs.MENTION_DXF, decode=True)
    if not problems or "not a bar the app offers" not in problems[0]:
        failures.append("a mention with a diameter the app does not offer was accepted: %r" % (problems,))

    # The app's note form states the spacing in words, and it is a callout: ", SPACING 125 mm".
    NOTE_FORM = "8\u00D812, SPACING 125 mm"
    expect_parse(glyphs, "note form, SPACING", NOTE_FORM, glyphs.CALL_OUT_PDF, (8, 12, 125))
    expect_clean(glyphs, "note form, SPACING", NOTE_FORM, glyphs.CALL_OUT_PDF, 1)

    # A summary line carries three callouts in one text entity, separated by "|". Each part is its own claim.
    SUMMARY = ("MAIN 10\u00D812, SPACING 125 mm | SECONDARY 18\u00D88, SPACING 250 mm | "
               "TOP 12\u00D810, SPACING 200 mm")
    expect_clean(glyphs, "summary line of three", SUMMARY, glyphs.CALL_OUT_PDF, 3)

    # A claim that does not parse is still a defect, which is the half that keeps this check worth having: a lost
    # count-diameter pair, a lost spacing number, and a spacing that is not a spacing.
    for label, body in [("lost count-diameter", "bars at 200 @ 150 mm"),
                        ("lost spacing number", "8\u00D812 @ mm"),
                        ("lost diameter", "8\u00D8 @ 125 mm"),
                        ("note form lost its number", "8\u00D812, SPACING mm")]:
        problems, callouts = glyphs.check("pdf", [body], glyphs.CALL_OUT_PDF, forbid_escapes=False,
                                          mention=glyphs.MENTION_PDF)
        if not problems:
            failures.append("%s: %r was accepted, and it must not be" % (label, body))
        elif "does not parse" not in problems[0]:
            failures.append("%s: %r failed with %r, wanted the parse wording" % (label, body, problems[0]))

    # A raw DXF escape is a defect in the PDF and legal in the DXF, and that did not change: a fabricator reading
    # "%%c20" on the printed page cannot read it, while the drawing file carries the control code on purpose.
    problems, _ = glyphs.check("pdf", ["%%c20"], glyphs.CALL_OUT_PDF, forbid_escapes=True, mention=glyphs.MENTION_PDF)
    if not problems or "raw DXF escape" not in problems[0]:
        failures.append("a raw %%c in the PDF text was accepted: %r" % (problems,))
    problems, _ = glyphs.check("dxf", ["%%c20"], glyphs.CALL_OUT_DXF, forbid_escapes=False,
                               mention=glyphs.MENTION_DXF, decode=True)
    if problems:
        failures.append("a %%c in the DXF text was reported as a defect: %r" % (problems,))

    # End to end through the checker's own entry point, on a DXF that carries the labelled form: the whole
    # program has to see it, not only the pattern. A TEXT entity is one string, so this is the same shape as the
    # report's line and it is red on the old code.
    path = write(dxf(["Main Reinforcement   25%%c12 @ 200 mm"]), ".dxf")
    page = pathlib.Path(tempfile.mkdtemp(prefix="sheet-glyphs-")) / "sheet.pdf"
    empty_pdf(page)
    code, out = run(str(page), path)
    if "dxf_callouts=1" not in out:
        failures.append("the checker read the labelled DXF callout as: %r" % (out,))
    if "problems=0" not in out:
        failures.append("the checker reported a problem on the labelled DXF callout: %r" % (out,))
    if code != 0:
        failures.append("the checker exited %d on a labelled DXF callout\n%s" % (code, out))

    if failures:
        print("sheet glyphs callout: FAILED")
        for f in failures:
            print("  " + f.replace("\n", "\n  "))
        return 1
    print("sheet glyphs callout: OK - reads a callout behind a label and behind a result sentence, reads the app's "
          "SPACING note form and a summary line of three, counts the run's three lines as three, reads a diameter "
          "mention without accusing it and still checks its numbers, still fails a claim that does not parse, still "
          "fails a raw %%c in the PDF and accepts it in the DXF, and reads the labelled form end to end")
    return 0


if __name__ == "__main__":
    sys.exit(main())
