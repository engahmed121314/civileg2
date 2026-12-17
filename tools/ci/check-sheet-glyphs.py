#!/usr/bin/env python3
"""The sheet's text, checked for shape rather than for characters.

Two failures on 12 Dec were invisible to "no non-ASCII text": a bar callout that lost its diameter sign printed
"3214 @ 250mm" where 32 of 14 was meant, and a clause label printed "6-5-3-6 ()" where the item letter had been.
The first is ASCII once the sign is gone; the second is a missing character, not a present one. So the question this
script asks is not what characters are on the sheet but whether each string still parses as the thing it claims.

  callout    every text containing "@" carries a callout of count, diameter, spacing: 32\u00D814 @ 250 mm
             (DXF: 32%%c14 @ 250). In the PDF the callout is found inside the line, because the report's
             text layer holds the tables and the notes as well as the drawing's annotations; in the DXF the
             whole text entity must be the callout, because there the entity IS the annotation.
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

# Count, diameter sign, bar size, spacing. The two files are held to different rules on purpose.
#
# The PDF is a report: its text layer carries the reinforcement tables and the calculation notes as well as the
# drawing's annotations, and pdftotext -layout puts a table row on one line as "Main Reinforcement  25\u00D812 @ 200 mm".
# Anchoring to the whole line there would not test "is this callout on the drawing", it would test "is this string
# alone on its line", which is a formatting accident - nine pages failed on that accident, printing correct callouts.
# So the PDF side SEARCHES within the line and still demands all three parts, which is what catches the 12 Dec
# string that lost its diameter sign ("3214 @ 250 mm") and any callout that lost its count.
CALL_OUT_PDF = re.compile(r"(?<![\d.])(\d{1,3})\s*[\u00D8\u03A6\u03C6\u2300]\s*(\d{1,2})\s*@\s*(\d{1,3})(?![\d])")
# The DXF is the drawing. One text entity is one annotation, so "a callout stands alone" is a property of the
# drawing rather than a layout habit, and the whole entity must be the callout.
CALL_OUT_DXF = re.compile(r"^(\d{1,3})%%[cC](\d{1,2})\s*@\s*(\d{1,3})(\s*mm)?$")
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


def check(label, texts, callout, forbid_escapes, whole_entity):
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
            # whole_entity is the DXF: one text entity, one annotation, so it must be the callout and nothing else.
            # Otherwise the callout is looked for inside the line, and every one it finds must still be whole.
            if whole_entity:
                found = [callout.match(body)] if callout.match(body) else []
            else:
                found = list(callout.finditer(body))
            if not found:
                problems.append("%s: a callout that does not parse as count, diameter, spacing: %r" % (label, body))
                continue
            callouts += len(found)
            for match in found:
                count, diameter, spacing = int(match.group(1)), int(match.group(2)), int(match.group(3))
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
    problems, pdf_callouts = check("pdf", page.splitlines(), CALL_OUT_PDF, forbid_escapes=True, whole_entity=False)
    dxf_problems, dxf_callouts = check("dxf", drawing, CALL_OUT_DXF, forbid_escapes=False, whole_entity=True)
    problems += dxf_problems
    print("pdf_callouts=%d dxf_callouts=%d problems=%d" % (pdf_callouts, dxf_callouts, len(problems)))
    for problem in problems:
        print("  " + problem)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
