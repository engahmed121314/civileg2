#!/usr/bin/env python3
"""The sheet's text, checked for shape rather than for characters.

Two failures on 12 Dec were invisible to "no non-ASCII text": a bar callout that lost its diameter sign printed
"3214 @ 250mm" where 32 of 14 was meant, and a clause label printed "6-5-3-6 ()" where the item letter had been.
The first is ASCII once the sign is gone; the second is a missing character, not a present one. So the question this
script asks is not what characters are on the sheet but whether each string still parses as the thing it claims.

  callout    every text containing "@" carries a count, diameter, spacing token: 32\u00D814 @ 250 mm
             (DXF: 32%%c14 @ 250). The token is looked for inside the text, not as the whole of it: the
             sheets print callouts as labelled sentences ("Main reinforcement: 8 \u00D812 @ 125 mm
             (905 mm2/m);"), and requiring the whole line to be the token read every one of those as a
             callout that had lost its shape. A text with "@" and no such token is reported as unparsed,
             in the sheet's own words - never as a callout missing from the other file.
  present    a sheet that prints a diameter sign anywhere prints at least one callout
  parens     no "()" anywhere: an empty pair is a label that lost its item letter
  marker     no replacement marker ("?") inside a callout or a clause label
  escape     the PDF text carries no DXF escape (\\U+XXXX, %%c); the DXF may carry them

Usage: check-sheet-glyphs.py <report.pdf> <drawing.dxf>
Exit: 0 clean, 1 the sheet has one of the defects above, 2 a file could not be read.
"""
import re
import subprocess
import sys

CALL_OUT_PDF = re.compile(r"(?<![\d.])(\d{1,3})\s*[\u00D8\u03A6\u03C6\u2300]\s*(\d{1,2})\s*@\s*(\d{1,3})(?![\d])")
CALL_OUT_DXF = re.compile(r"(?<![\d.])(\d{1,3})\s*%%[cC]\s*(\d{1,2})\s*@\s*(\d{1,3})(?![\d])")
BAR_DIAMETERS = {6, 8, 10, 12, 14, 16, 18, 20, 22, 25, 28, 32, 36, 40}
CLAUSE = re.compile(r"^\d+(?:-\d+)+$")


def pdf_text(path):
    try:
        out = subprocess.run(["pdftotext", "-layout", path, "-"], capture_output=True, check=True)
    except FileNotFoundError:
        print("cannot read the PDF: pdftotext is not installed", file=sys.stderr)
        return None
    except subprocess.CalledProcessError as exc:
        print("cannot read the PDF: pdftotext failed: " + exc.stderr.decode("utf-8", "replace"), file=sys.stderr)
        return None
    return out.stdout.decode("utf-8", "replace")


def dxf_texts(path):
    """Every group-1 value on a TEXT or MTEXT entity, in file order."""
    try:
        with open(path, "r", encoding="utf-8", errors="replace") as handle:
            lines = [line.rstrip("\r\n") for line in handle]
    except OSError as exc:
        print("cannot read the DXF: " + str(exc), file=sys.stderr)
        return None
    texts, entity, i = [], "", 0
    while i + 1 < len(lines):
        code, value = lines[i].strip(), lines[i + 1].strip()
        i += 2
        if code == "0":
            entity = value
        elif code == "1" and entity in ("TEXT", "MTEXT"):
            texts.append(value)
    return texts


def check(label, texts, callout, forbid_escapes):
    problems = []
    callouts = 0
    signs = 0
    for text in texts:
        body = text.strip()
        if not body:
            continue
        if "%%" in body or "\\U+" in body:
            signs += 1
        if "@" in body:
            matches = list(callout.finditer(body))
            if not matches:
                problems.append("%s: a text with '@' that carries no count, diameter, spacing token, so it was "
                                "read as unparsed and not as a callout: %r" % (label, body))
                continue
            for match in matches:
                count, diameter, spacing = int(match.group(1)), int(match.group(2)), int(match.group(3))
                callouts += 1
                if count < 1 or count > 200:
                    problems.append("%s: callout count %d is outside 1..200: %r" % (label, count, body))
                if diameter not in BAR_DIAMETERS:
                    problems.append("%s: callout diameter %d is not a bar the app offers: %r" % (label, diameter, body))
                if spacing < 25 or spacing > 600:
                    problems.append("%s: callout spacing %d is outside 25..600 mm: %r" % (label, spacing, body))
        if "\u00D8" in body or "%%c" in body or "%%C" in body:
            signs += 1
        if "()" in body:
            problems.append("%s: empty parentheses, a label that lost its item letter: %r" % (label, body))
        if "?" in body and ("@" in body or "(" in body):
            problems.append("%s: replacement marker in a callout or label: %r" % (label, body))
        if forbid_escapes and ("%%" in body or "\\U+" in body):
            problems.append("%s: a raw DXF escape in the printed text: %r" % (label, body))
    if signs > 0 and callouts == 0:
        problems.append("%s: the sheet prints a diameter sign but no callout parses: a callout may have lost its "
                        "diameter, and a check over zero callouts is not a check" % label)
    return problems, callouts


def main():
    if len(sys.argv) != 3:
        print(__doc__.strip().splitlines()[0], file=sys.stderr)
        return 2
    pdf_path, dxf_path = sys.argv[1], sys.argv[2]
    page = pdf_text(pdf_path)
    drawing = dxf_texts(dxf_path)
    if page is None or drawing is None:
        return 2
    problems, pdf_callouts = check("pdf", page.splitlines(), CALL_OUT_PDF, forbid_escapes=True)
    dxf_problems, dxf_callouts = check("dxf", drawing, CALL_OUT_DXF, forbid_escapes=False)
    problems += dxf_problems
    print("pdf_callouts=%d dxf_callouts=%d problems=%d" % (pdf_callouts, dxf_callouts, len(problems)))
    for problem in problems:
        print("  " + problem)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
