#!/usr/bin/env python3
"""The sheet's text, checked for shape rather than for characters.

Two failures on 12 Dec were invisible to "no non-ASCII text": a bar callout that lost its diameter sign printed
"3214 @ 250mm" where 32 of 14 was meant, and a clause label printed "6-5-3-6 ()" where the item letter had been.
The first is ASCII once the sign is gone; the second is a missing character, not a present one. So the question this
script asks is not what characters are on the sheet but whether each string still parses as the thing it claims.

  callout    every text containing "@" is count, diameter, spacing: 32\u00D814 @ 250 mm   (DXF: 32%%c14 @ 250)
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

# A callout is a token, not a line. The reports print it behind a label ("Main Reinforcement   25Ø12 @ 200 mm")
# and behind a result sentence ("Result: ... = 3890 mm² -> 20Ø16@130.0 mm"), and an anchored pattern read both
# as "a callout that does not parse" - three pages' worth of pdf_callouts=0 on sheets whose callout was there
# and correct. What the check is for is whether the SIGN survived, so it looks for the token anywhere in the
# text; a line that carries "@" and no count-diameter-spacing token at all is still a problem.
CALL_OUT_PDF = re.compile(r"(\d{1,3})[\u00D8\u03A6\u03C6\u2300](\d{1,2})\s*@\s*(\d{1,3})(?:\s*mm)?")
CALL_OUT_DXF = re.compile(r"(\d{1,3})%%[cC](\d{1,2})\s*@\s*(\d{1,3})(?:\s*mm)?")
# A bar mark with no spacing at all: a column's longitudinal bars are a count and a diameter, and the engine has no
# spacing to give them. Demanding one made the gate red every column sheet for printing the truth ("8Ø12"). A text
# that does carry a spacing word is still held to the full form, so a stirrup line that lost its number still fails.
BAR_MARK_PDF = re.compile(r"^(\d{1,3})[\u00D8\u03A6\u03C6\u2300](\d{1,2})$")
BAR_MARK_DXF = re.compile(r"^(\d{1,3})%%[cC](\d{1,2})$")
# The same three things the sheets actually print, read where they print them rather than only at the start of a
# line. A report row puts its label in the first column and the bar in the last ("Reinforcement 1      20\u00D816"),
# and a bar schedule puts the diameter alone in its DIA cell ("%%c16", "\u00D816"), one row at a time. Both were
# refused as "neither a bar mark nor a callout", which reddened every sheet that prints a schedule: 15 findings on
# the strap footing, all of them the app's own text. The question this check asks is whether the SIGN survived, not
# whether the line is laid out the one way an earlier page happened to print it.
BAR_TOKEN_PDF = re.compile(r"(?<![\d.])(\d{1,3})\s*[\u00D8\u03A6\u03C6\u2300]\s*(\d{1,2})(?![\d.])")
BAR_TOKEN_DXF = re.compile(r"(?<![\d.])(\d{1,3})\s*%%[cC]\s*(\d{1,2})(?![\d.])")
# A DIA cell: the diameter and nothing else, with or without a column label in front of it.
DIA_CELL_PDF = re.compile(r"(?:^|[\s:])[\u00D8\u03A6\u03C6\u2300]\s*(\d{1,2})\s*$")
DIA_CELL_DXF = re.compile(r"(?:^|[\s:])%%[cC]\s*(\d{1,2})\s*$")
# A stirrup row states its diameter and its spacing and no count: "Stirrups   \u00D88 @ 200 mm", and the same
# inside a result sentence. It is a callout that never had a count, not one that lost it.
DIAMETER_SPACING_PDF = re.compile(r"[\u00D8\u03A6\u03C6\u2300]\s*(\d{1,2})\s*@\s*(\d{1,3})(?:\s*mm)?")
DIAMETER_SPACING_DXF = re.compile(r"%%[cC]\s*(\d{1,2})\s*@\s*(\d{1,3})(?:\s*mm)?")
# A line that ends in a word is prose that mentions a bar - a refusal, a warning, a sentence in a calculation
# step - not a bar line that lost something. "9\u00D820 leave 6.8 mm clear" is the sheet saying why a row was
# refused, and the check for a lost diameter is the whole-sheet presence rule below, not this line.
ENDS_IN_WORD = re.compile(r"[A-Za-z]{2,}\s*$")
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


def check(label, texts, callout, forbid_escapes, bar_mark=None, bar_token=None, dia_cell=None, dia_spacing=None):
    problems = []
    callouts = 0
    signs = 0
    for text in texts:
        body = text.strip()
        if not body:
            continue
        if "%%" in body or "\\U+" in body:
            signs += 1
        # Counted before any branch decides what this text is: a line carrying a diameter sign is evidence the sheet
        # prints diameters, and the presence rule at the end of this function is what catches a sheet whose only sign
        # sits on a line that turned out to be prose. Without this, a text that continues early leaves the count at
        # zero and the sheet reads as one that prints no diameters at all.
        if "\u00D8" in body or "%%c" in body or "%%C" in body:
            signs += 1
        if "@" in body:
            match = callout.search(body)
            if not match:
                # A stirrup row carries a diameter and a spacing and no count at all. Read it as what it is; a line
                # that carries "@" and no diameter-and-spacing either is still a callout that lost its diameter.
                stirrup = dia_spacing.search(body) if dia_spacing is not None else None
                if stirrup is None:
                    problems.append("%s: a callout that does not parse as count, diameter, spacing: %r" % (label, body))
                    continue
                diameter, spacing = int(stirrup.group(1)), int(stirrup.group(2))
                callouts += 1
                if diameter not in BAR_DIAMETERS:
                    problems.append("%s: callout diameter %d is not a bar the app offers: %r" % (label, diameter, body))
                if spacing < 25 or spacing > 600:
                    problems.append("%s: callout spacing %d is outside 25..600 mm: %r" % (label, spacing, body))
                continue
            count, diameter, spacing = int(match.group(1)), int(match.group(2)), int(match.group(3))
            callouts += 1
        elif bar_mark is not None and ("\u00D8" in body or "%%c" in body or "%%C" in body):
            # A mark with no spacing word is read as a count and a diameter, which is what a column's longitudinal
            # bars are. Anything else that carries a diameter sign is still a callout that lost something.
            mark = bar_mark.match(body)
            if mark is None and bar_token is not None:
                mark = bar_token.search(body)
            if mark is None and dia_cell is not None and dia_cell.search(body):
                # The DIA column of a bar schedule: a diameter and nothing else.
                cell = dia_cell.search(body)
                diameter = int(cell.group(1))
                callouts += 1
                if diameter not in BAR_DIAMETERS:
                    problems.append("%s: schedule diameter %d is not a bar the app offers: %r" % (label, diameter, body))
                continue
            if mark is None:
                if ENDS_IN_WORD.search(body):
                    # Prose that names a bar, not a bar line: the refusal sentence and the calculation step. The
                    # sheet still has to print a real callout somewhere, and the presence rule below holds it to that.
                    continue
                problems.append("%s: a diameter sign in a text that is neither a bar mark nor a callout: %r"
                                % (label, body))
                continue
            count, diameter = int(mark.group(1)), int(mark.group(2))
            callouts += 1
            if count < 1 or count > 200:
                problems.append("%s: bar mark count %d is outside 1..200: %r" % (label, count, body))
            if diameter not in BAR_DIAMETERS:
                problems.append("%s: bar mark diameter %d is not a bar the app offers: %r" % (label, diameter, body))
            continue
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
    problems, pdf_callouts = check("pdf", page.splitlines(), CALL_OUT_PDF, forbid_escapes=True,
                                   bar_mark=BAR_MARK_PDF, bar_token=BAR_TOKEN_PDF, dia_cell=DIA_CELL_PDF,
                                   dia_spacing=DIAMETER_SPACING_PDF)
    dxf_problems, dxf_callouts = check("dxf", drawing, CALL_OUT_DXF, forbid_escapes=False,
                                       bar_mark=BAR_MARK_DXF, bar_token=BAR_TOKEN_DXF, dia_cell=DIA_CELL_DXF,
                                       dia_spacing=DIAMETER_SPACING_DXF)
    problems += dxf_problems
    print("pdf_callouts=%d dxf_callouts=%d problems=%d" % (pdf_callouts, dxf_callouts, len(problems)))
    for problem in problems:
        print("  " + problem)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
