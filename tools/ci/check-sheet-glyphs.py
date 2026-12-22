#!/usr/bin/env python3
"""The sheet's text, checked for shape rather than for characters.

Two failures on 12 Dec were invisible to "no non-ASCII text": a bar callout that lost its diameter sign printed
"3214 @ 250mm" where 32 of 14 was meant, and a clause label printed "6-5-3-6 ()" where the item letter had been.
The first is ASCII once the sign is gone; the second is a missing character, not a present one. So the question this
script asks is not what characters are on the sheet but whether each string still parses as the thing it claims.

  callout    a text that CLAIMS a spacing is count, diameter, spacing: 32\u00D814 @ 250 mm, 8\u00D812, SPACING 125 mm
  mention    a diameter sign with no spacing claim is engineering language, not a defect: "Result: 8\u00D820",
             "Stirrups 5\u00D88/m'", a bare "\u00D820" on a dimension. Its count and diameter are still checked against
             the bars the app offers, so a typo such as 8\u00D8200 is still caught.
  parens     no "()" anywhere: an empty pair is a label that lost its item letter
  marker     no replacement marker ("?") inside a callout or a clause label
  escape     the PDF text carries no DXF escape (\\U+XXXX, %%c); the DXF may carry them

A text that claims a spacing ("@", or the app's "SPACING n mm" note form) and does not parse is still a
defect, and that is the case this exists for: "bars at 200 @ 150 mm" lost its count-diameter pair. What is no
longer a defect is a diameter sign that was never a callout: on 22 Dec three pages - column, slab, footing -
were red for seven such texts each ("Result: 8\u00D820", "Reinforcement 8\u00D820", "Stirrups 5\u00D88/m'",
"%%c20", "%%c10"), every one of them a report row or a dimension a fabricator reads without trouble. The rule
that made them red - a sheet that prints any diameter sign must parse at least one callout - is gone with
them, because a page whose bars reach the sheet as a schedule table prints signs and no callout by design,
and its own case declares that in 09-callouts.txt.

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
# The spacing clause has two spellings in this app: the callout's "@" (SheetBarCallout.of) and the note form's
# ", SPACING 125 mm" (SheetBarCallout.spacingText). Only the first was read, so every note that states a spacing in
# words was a text carrying a diameter sign and no callout - a defect the app does not have.
SPACING_CLAIM = re.compile(r"@|\bSPACING\b", re.IGNORECASE)
CALL_OUT_PDF = re.compile(
    r"(\d{1,3})\s*[\u00D8\u03A6\u03C6\u2300]\s*(\d{1,2})\s*(?:@|,?\s*SPACING)\s*(\d{1,3})(?:\s*mm)?",
    re.IGNORECASE)
# A DXF carries the diameter as a control code, not as the character: "%%c20" is how the file says Ø20, and any CAD
# reader renders it as one. Reading the raw text meant every diameter in a DXF table or note looked like a glyph that
# had gone missing, which is the half of this check that fails correct pages most often. So the file's text is decoded
# to what the reader sees, once, and every pattern below speaks one spelling.
DXF_CONTROL = [
    (re.compile(r"%%[cC]"), "\u00D8"),
    (re.compile(r"%%[dD]"), "\u00B0"),
    (re.compile(r"%%[pP]"), "\u00B1"),
    (re.compile(r"%%%"), "%"),
    (re.compile(r"\\U\+00D8", re.IGNORECASE), "\u00D8"),
    (re.compile(r"\\U\+00F8", re.IGNORECASE), "\u00D8"),
    (re.compile(r"\\U\+03A6", re.IGNORECASE), "\u03A6"),
]


def decode_dxf(text):
    """The string as the CAD reader shows it: %%c20 is Ø20, and a bare %%c is a diameter with no count."""
    for pattern, character in DXF_CONTROL:
        text = pattern.sub(character, text)
    return text


CALL_OUT_DXF = CALL_OUT_PDF
# A mention: a count and a diameter with no spacing claim. Three digits are allowed so that a typo is read and
# checked against the bars the app offers (8\u00D8200) instead of sliding past as prose.
MENTION_PDF = re.compile(r"(\d{1,3})\s*[\u00D8\u03A6\u03C6\u2300]\s*(\d{1,3})")
MENTION_DXF = MENTION_PDF
SIGN = re.compile(r"[\u00D8\u03A6\u03C6\u2300]|%%[cC]")
# A bar mark with no spacing at all: a column's longitudinal bars are a count and a diameter, and the engine has no
# spacing to give them. Demanding one made the gate red every column sheet for printing the truth ("8Ø12"). A text
# that does carry a spacing word is still held to the full form, so a stirrup line that lost its number still fails.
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


def bar_problems(label, count, diameter, body, spacing=None):
    """The numbers of a bar token, whichever form it came in: the app's bar list, and the ranges a sheet can hold."""
    problems = []
    if count < 1 or count > 200:
        problems.append("%s: bar count %d is outside 1..200: %r" % (label, count, body))
    if diameter not in BAR_DIAMETERS:
        problems.append("%s: bar diameter %d is not a bar the app offers: %r" % (label, diameter, body))
    if spacing is not None and (spacing < 25 or spacing > 600):
        problems.append("%s: callout spacing %d is outside 25..600 mm: %r" % (label, spacing, body))
    return problems


def check(label, texts, callout, forbid_escapes, mention=None, decode=False):
    """The sheet's texts, part by part: a spacing claim must parse, a mention is read but not accused."""
    problems = []
    callouts = 0
    if decode:
        texts = [decode_dxf(text) for text in texts]
    for text in texts:
        # A summary line carries several callouts in one entity, separated by "|". Each part is its own claim, and a
        # part that is a callout must not be read through its neighbours' numbers.
        for part in text.split("|"):
            body = part.strip()
            if not body:
                continue
            if SPACING_CLAIM.search(body):
                match = callout.search(body)
                if not match:
                    problems.append("%s: a callout that does not parse as count, diameter, spacing: %r"
                                    % (label, body))
                else:
                    count, diameter, spacing = (int(match.group(i)) for i in (1, 2, 3))
                    callouts += 1
                    problems.extend(bar_problems(label, count, diameter, body, spacing))
            else:
                # No spacing claim: a diameter sign in engineering language - a report row, a note, a dimension, a
                # formula. It is not a callout that lost something, and calling it one reddened three pages on 22 Dec.
                # Its numbers are still read, so a diameter the app does not offer is still a defect wherever it prints.
                match = mention.search(body) if mention is not None else None
                if match:
                    problems.extend(bar_problems(label, int(match.group(1)), int(match.group(2)), body))
            if "()" in body:
                problems.append("%s: empty parentheses, a label that lost its item letter: %r" % (label, body))
            if "?" in body and ("@" in body or "(" in body):
                problems.append("%s: replacement marker in a callout or label: %r" % (label, body))
            if forbid_escapes and ("%%" in body or "\\U+" in body):
                problems.append("%s: a raw DXF escape in the printed text: %r" % (label, body))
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
                                   mention=MENTION_PDF)
    dxf_problems, dxf_callouts = check("dxf", drawing, CALL_OUT_DXF, forbid_escapes=False,
                                       mention=MENTION_DXF, decode=True)
    problems += dxf_problems
    print("pdf_callouts=%d dxf_callouts=%d problems=%d" % (pdf_callouts, dxf_callouts, len(problems)))
    for problem in problems:
        print("  " + problem)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
