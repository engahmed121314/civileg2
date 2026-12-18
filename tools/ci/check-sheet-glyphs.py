#!/usr/bin/env python3
"""The sheet's text, checked for shape rather than for characters.

Two failures on 12 Dec were invisible to "no non-ASCII text": a bar callout that lost its diameter sign printed
"3214 @ 250mm" where 32 of 14 was meant, and a clause label printed "6-5-3-6 ()" where the item letter had been.
The first is ASCII once the sign is gone; the second is a missing character, not a present one. So the question this
script asks is not what characters are on the sheet but whether each string still parses as the thing it claims.

  callout    every text containing "@" is count, diameter, spacing: 32\u00D814 @ 250 mm   (DXF: 32%%c14 @ 250)
  stud       a text that says "studs" is a stud count, not bars: 240 studs \u00D88 @ 105 mm
  ties       a pile's steel is its bars with their ties: 16\u00D818 ties \u00D88 @288
  section    a member's diameter and length is not bar steel: \u00D81000\u00D715.0m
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

# The callout is looked for INSIDE the text, not required to be the whole of it. A sheet prints a callout as part of
# a line - "Main reinforcement: 8 Ø12 @ 125 mm (905 mm²/m);" - with a label in front and the steel area, a clause or a
# full stop behind, and every one of those is the sheet being correct. Anchoring to both ends did not test "is this
# callout on the sheet", it tested "is this string alone in its line", which is a formatting habit rather than a
# defect. What is still required is the whole shape: a count, a diameter sign, a bar size, "@", and a spacing, with
# the numbers range-checked. A text that carries "@" and no callout in it is still a failure - that is the 12 Dec
# "3214 @ 250mm" the gate exists for.
CALL_OUT_PDF = re.compile(r"(?<![\d.])(\d{1,3})\s*[\u00D8\u03A6\u03C6\u2300]\s*(\d{1,2})\s*@\s*(\d{1,4})(?!\d)")
CALL_OUT_DXF = re.compile(r"(?<![\d.])(\d{1,3})\s*%%[cC]\s*(\d{1,2})\s*@\s*(\d{1,4})(?!\d)")
# A stud ring is not a bar callout, and the sheet says so in words. Its count is a total over the ring - the studs
# along the perimeter times the number of rows - not bars in one line at one spacing, so "240 studs Ø8 @ 105 mm" and
# "240Ø8@105" are two different quantities with the same three numbers. The word "studs" is required here for exactly
# that reason: the parser never has to guess which of the two it is reading, and the stud count is checked against its
# own bound instead of the 1..200 a bar callout is held to.
STUD_PDF = re.compile(r"(?<![\d.])(\d{1,4})\s*studs?\s*[\u00D8\u03A6\u03C6\u2300]\s*(\d{1,2})\s*@\s*(\d{1,4})(?!\d)")
STUD_DXF = re.compile(r"(?<![\d.])(\d{1,4})\s*studs?\s*%%[cC]\s*(\d{1,2})\s*@\s*(\d{1,4})(?!\d)")
# A pile's steel is a longitudinal count and diameter with the ties behind it, and the app prints it as one string:
# "16Ø18 ties Ø8 @288" (PileDesignResult.barString). It is bar steel, so it counts as a callout; the tie diameter and
# the tie spacing are checked with it, because a row that lost either still has to fail.
TIES_PDF = re.compile(r"(?<![\d.])(\d{1,3})\s*[\u00D8\u03A6\u03C6\u2300]\s*(\d{1,2})\s*ties\s*[\u00D8\u03A6\u03C6\u2300]\s*(\d{1,2})\s*@\s*(\d{1,4})(?!\d)")
TIES_DXF = re.compile(r"(?<![\d.])(\d{1,3})\s*%%[cC]\s*(\d{1,2})\s*ties\s*%%[cC]\s*(\d{1,2})\s*@\s*(\d{1,4})(?!\d)")
# A member's own diameter is not bar steel: the pile report's subtitle reads "Bored Pile | Ø1000×15.0m | 1 piles", a
# diameter and a length in metres. A bar callout carries a spacing, never a length, so the two cannot be confused, and
# the shape requires the length to be there: "Ø1000" alone is still refused.
SECTION_PDF = re.compile(r"(?<![\d.])[\u00D8\u03A6\u03C6\u2300]\s*(\d{2,4})\s*[\u00D7xX]\s*(\d{1,3}(?:\.\d+)?)\s*m(?![a-z])")
SECTION_DXF = re.compile(r"(?<![\d.])%%[cC]\s*(\d{2,4})\s*[\u00D7xX]\s*(\d{1,3}(?:\.\d+)?)\s*m(?![a-z])")
# A bar mark is a count and a diameter with no spacing: a column's longitudinal bars are that, and the engine has no
# spacing to give them. Demanding one made the gate red every column sheet for printing the truth ("8Ø12"). A mark
# is searched for the same way, because a sheet prints it in a row too ("Main Reinforcement   8Ø12"), and every mark
# found in the text is range-checked rather than only the first.
BAR_MARK_PDF = re.compile(r"(?<![\d.])(\d{1,3})\s*[\u00D8\u03A6\u03C6\u2300]\s*(\d{1,2})(?!\d)")
BAR_MARK_DXF = re.compile(r"(?<![\d.])(\d{1,3})\s*%%[cC]\s*(\d{1,2})(?!\d)")
# A diameter on its own is a cell in a bar schedule, not a callout: the stairs sheet prints its schedule as
# MARK | DIA | CUT LEN | SPACING, and the DIA column holds "Ø12" with the count and the spacing in the cells beside
# it. This shape is matched against the WHOLE text, unlike the other two, because that is what makes it a cell: a
# line that carries a diameter and anything else is still held to the callout and mark shapes above.
#
# What this costs, said plainly: a callout that lost both its count and its spacing prints "Ø12" and is now
# accepted, because by text alone that is indistinguishable from a schedule cell. A callout that lost one of the
# two still keeps its "@" and still fails, and the sheet as a whole still has to parse at least one callout, so the
# hole is one text that lost everything at once rather than the ordinary mistakes.
DIAMETER_ONLY_PDF = re.compile(r"^[\u00D8\u03A6\u03C6\u2300]\s*(\d{1,2})$")
DIAMETER_ONLY_DXF = re.compile(r"^%%[cC]\s*(\d{1,2})$")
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


def ranges(label, kind, match, body, count_max=200):
    """The numbers a callout or a mark carries, range-checked. Both shapes go through here.

    The callout checks used to sit after a `continue` in the bar-mark branch, where nothing could reach them, so a
    callout's count, diameter and spacing were never checked at all: "999Ø12 @ 5000 mm" parsed and passed.
    """
    problems = []
    count, diameter = int(match.group(1)), int(match.group(2))
    if count < 1 or count > count_max:
        problems.append("%s: %s count %d is outside 1..%d: %r" % (label, kind, count, count_max, body))
    if diameter not in BAR_DIAMETERS:
        problems.append("%s: %s diameter %d is not a bar the app offers: %r" % (label, kind, diameter, body))
    if match.re.groups >= 3:
        spacing = int(match.group(3))
        if spacing < 25 or spacing > 600:
            problems.append("%s: %s spacing %d is outside 25..600 mm: %r" % (label, kind, spacing, body))
    return problems


def ties_problems(label, match, body):
    """A pile's longitudinal bars and its ties: count, bar diameter, tie diameter, tie spacing, all checked."""
    problems = []
    count, bar, tie, spacing = (int(match.group(i)) for i in (1, 2, 3, 4))
    if count < 1 or count > 200:
        problems.append("%s: ties count %d is outside 1..200: %r" % (label, count, body))
    for name, diameter in (("bar", bar), ("tie", tie)):
        if diameter not in BAR_DIAMETERS:
            problems.append("%s: ties %s diameter %d is not a bar the app offers: %r" % (label, name, diameter, body))
    if spacing < 25 or spacing > 600:
        problems.append("%s: ties spacing %d is outside 25..600 mm: %r" % (label, spacing, body))
    return problems


def section_problems(label, match, body):
    """A member's diameter and length: a pile, not bar steel. Checked so a lost digit is still caught."""
    diameter, length = int(match.group(1)), float(match.group(2))
    problems = []
    if diameter < 100 or diameter > 5000:
        problems.append("%s: member diameter %d mm is outside 100..5000: %r" % (label, diameter, body))
    if length <= 0 or length > 200:
        problems.append("%s: member length %g m is outside 0..200: %r" % (label, length, body))
    return problems


def check(label, texts, callout, forbid_escapes, bar_mark=None, diameter_only=None, stud=None,
          ties=None, section=None):
    problems = []
    callouts = 0
    signs = 0
    for text in texts:
        body = text.strip()
        if not body:
            continue
        if "%%" in body or "\\U+" in body:
            signs += 1
        has_sign = "\u00D8" in body or "%%c" in body or "%%C" in body
        studs_found = list(stud.finditer(body)) if stud is not None else []
        ties_found = list(ties.finditer(body)) if ties is not None else []
        section_found = list(section.finditer(body)) if section is not None else []
        if ties_found:
            # A pile's steel: longitudinal bars with their ties, counted as a callout because it is bar steel.
            for match in ties_found:
                callouts += 1
                problems += ties_problems(label, match, body)
        elif section_found and "@" not in body:
            # A member dimension - a diameter and a length - not bar steel, and not counted as a callout.
            for match in section_found:
                problems += section_problems(label, match, body)
        elif studs_found:
            # Checked as studs and not as a callout: the same three numbers mean a different quantity in each shape,
            # and this text says which one it is. A stud ring's count is a total, so it gets its own bound.
            for match in studs_found:
                problems += ranges(label, "stud", match, body, count_max=2000)
        elif "@" in body:
            # Every callout in the line, not the first: a row that prints two must have both checked.
            found = list(callout.finditer(body))
            if not found:
                problems.append("%s: a callout that does not parse as count, diameter, spacing: %r" % (label, body))
            for match in found:
                callouts += 1
                problems += ranges(label, "callout", match, body)
        elif has_sign and bar_mark is not None:
            # A mark with no spacing word is a count and a diameter. Anything carrying a diameter sign that is
            # neither shape is a callout that lost something, and still fails.
            found = list(bar_mark.finditer(body))
            cell = diameter_only.fullmatch(body) if diameter_only is not None else None
            if not found and cell is None:
                problems.append("%s: a diameter sign in a text that is neither a bar mark nor a callout: %r"
                                % (label, body))
            elif cell is not None and not found:
                # A schedule cell: a diameter with no count and no spacing, which is a column of a table rather than
                # a callout. Its diameter is still checked; it is not counted as a callout because it is not one.
                diameter = int(cell.group(1))
                if diameter not in BAR_DIAMETERS:
                    problems.append("%s: schedule diameter %d is not a bar the app offers: %r"
                                    % (label, diameter, body))
            for match in found:
                callouts += 1
                problems += ranges(label, "bar mark", match, body)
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
                                   bar_mark=BAR_MARK_PDF, diameter_only=DIAMETER_ONLY_PDF, stud=STUD_PDF,
                                   ties=TIES_PDF, section=SECTION_PDF)
    dxf_problems, dxf_callouts = check("dxf", drawing, CALL_OUT_DXF, forbid_escapes=False,
                                       bar_mark=BAR_MARK_DXF, diameter_only=DIAMETER_ONLY_DXF, stud=STUD_DXF,
                                       ties=TIES_DXF, section=SECTION_DXF)
    problems += dxf_problems
    print("pdf_callouts=%d dxf_callouts=%d problems=%d" % (pdf_callouts, dxf_callouts, len(problems)))
    for problem in problems:
        print("  " + problem)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
