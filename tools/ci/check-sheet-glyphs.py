#!/usr/bin/env python3
"""The sheet's text, checked for shape rather than for characters.

Two failures on 12 Dec were invisible to "no non-ASCII text": a bar callout that lost its diameter sign printed
"3214 @ 250mm" where 32 of 14 was meant, and a clause label printed "6-5-3-6 ()" where the item letter had been.
The first is ASCII once the sign is gone; the second is a missing character, not a present one. So the question this
script asks is not what characters are on the sheet but whether each string still parses as the thing it claims.

  callout    every text containing "@" is count, diameter, spacing: 32\u00D814 @ 250 mm   (DXF: 32%%c14 @ 250)
             or, for a per-metre schedule row, diameter and spacing with no count: \u00D812@105 mm
  present    a sheet that prints bar text anywhere reads at least one bar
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
CALL_OUT_PDF = re.compile(r"(\d{1,3})\s*[\u00D8\u03A6\u03C6\u2300](\d{1,2})\s*@\s*(\d{1,3})(?:\s*mm)?")
CALL_OUT_DXF = re.compile(r"(\d{1,3})\s*%%[cC](\d{1,2})\s*@\s*(\d{1,3})(?:\s*mm)?")
# A bar mark with no spacing at all: a column's longitudinal bars are a count and a diameter, and the engine has no
# spacing to give them. Demanding one made the gate red every column sheet for printing the truth ("8Ø12"). A text
# that does carry a spacing word is still held to the full form, so a stirrup line that lost its number still fails.
# A per-metre schedule row: a diameter and a spacing, no count, because the row states a rate rather than a set of
# bars - "Col Top Rebar ... \u00D812@105 mm" on the flat slab's column schedule. The count is not applicable there, so
# holding it to the callout form reported two rows on a sheet that was right. It is a form, not a tolerance: a line
# carrying "@" still has to read as one of the six, and "\u00D8@105" - a spacing with no diameter - is still a finding.
SPACING_PDF = re.compile(r"[\u00D8\u03A6\u03C6\u2300](\d{1,2})\s*@\s*(\d{1,3})(?:\s*mm)?")
SPACING_DXF = re.compile(r"%%[cC](\d{1,2})\s*@\s*(\d{1,3})(?:\s*mm)?")
# What separates a schedule row from a reinforcement line that lost its count: the row names the member section it
# belongs to ("Col Top Rebar - T1 - 300 x 600 mm \u00d812@105 mm"). A line with a diameter and a spacing and no section
# is a callout whose count went missing - "HORZ \u00d810 @ 200", "MAIN \u00d812 @ 125" - and that is the finding this
# checker exists for. Without this the sixth form would have silenced sixteen recorded findings on the retaining wall
# and flat slab sheets, which is a tolerance wearing a form's clothes.
SECTION = re.compile(r"\d{2,4}\s*[x\u00d7]\s*\d{2,4}")
BAR_MARK_PDF = re.compile(r"^(\d{1,3})\s*[\u00D8\u03A6\u03C6\u2300](\d{1,2})$")
BAR_MARK_DXF = re.compile(r"^(\d{1,3})\s*%%[cC](\d{1,2})$")
# A schedule cell: the diameter on its own, with no count, because the count is in the COUNT column of the table the
# sheet draws. Every sheet that schedules bars this way - the retaining wall's MARK | DIA | CUT LEN | SPACING | COUNT |
# KG table is the one that turned this up - prints its diameters as cells, and reading them as marks that lost a count
# made thirteen findings on a sheet that was right.
CELL_PDF = re.compile(r"^[\u00D8\u03A6\u03C6\u2300](\d{1,2})$")
CELL_DXF = re.compile(r"^%%[cC](\d{1,2})$")
# A bar stated in words rather than as a callout: "Stem Reinforcement 4Ø16", "STEM MAIN 11Ø16, SPACING 250 mm",
# "Result: 4Ø16 per m". The token is the same count and diameter; what is missing is the "@" the callout form uses.
TOKEN_PDF = re.compile(r"(\d{1,3})\s*[\u00D8\u03A6\u03C6\u2300](\d{1,2})")
TOKEN_DXF = re.compile(r"(\d{1,3})\s*%%[cC](\d{1,2})")
# A diameter sign with a number after it is a claim about a bar; a sign with nothing after it is a symbol in prose or
# in a formula ("Ø/2", "the Ø"), and a symbol is not a bar. That is the line between the two, and it is what keeps the
# formula on the retaining wall sheet out of the findings without excusing a bar that lost its count.
SIGN_WITH_NUMBER_PDF = re.compile(r"[\u00D8\u03A6\u03C6\u2300]\s*\d")
# A sentence that states a bar, not a callout. "Substitution: Vc = 70.8 kN, Vs = 126.2 kN, \u00D810@200 mm" and
# "Anchorage at the support face: development length of the bottom \u00D816 bar = 850 mm" are prose: an equals sign is
# what tells them from a callout, because a callout is a token with no arithmetic around it. Both were read as callouts
# that do not parse, so two sentences made every beam page exit 7. A colon is NOT enough: "Main reinforcement:
# \u00D812 @ 125 mm c/c" carries one and is exactly the count-less callout this checker exists to catch, so a colon
# leaves a line held to the callout form. The lines this accepts are listed under "prose", never counted as clean.
SENTENCE = re.compile(r" = ")
SIGN_WITH_NUMBER_DXF = re.compile(r"%%[cC]\s*\d")
BAR_DIAMETERS = {6, 8, 10, 12, 14, 16, 18, 20, 22, 25, 28, 32, 36, 40}
# How many bars one line may claim. The old ceiling was 200, which was never applied - the checks under the callout
# branch were unreachable - and making them run turned two flat slab sheets red for printing the truth: "PUNCHING
# STUDS: 240%%c8@105" is 240 studs in a slab, not a miscount. A slab's studs are counted in hundreds, so the ceiling
# moves to where a miscount is unmistakable and a real schedule still fits.
MAX_BARS = 2000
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


def check(label, texts, callout, forbid_escapes, bar_mark=None, cell=None, token=None, sign=None, spacing=None,
          prose_sink=None):
    """Every problem this sheet's text has, and how many bars read.

    A bar is one of six things, and each is checked as the thing it is:

      callout     a line carrying "@": count, diameter and spacing, and the spacing has to be there
      row         a line carrying "@" with a member section, a diameter and a spacing and no count
                  ("... 300 x 600 mm \u00D812@105 mm"): a per-metre schedule row, where the count is not applicable
                  because the row is a rate. The section is what tells it from a callout whose count went missing.
      mark        the whole text is count and diameter ("8\u00D812"): a column's longitudinal bars
      cell        the whole text is a diameter ("\u00D816"): a schedule row's DIA column, count in its own column
      statement   count and diameter inside a line of words ("Stem Reinforcement 4\u00D816", "4\u00D816 per m")
      symbol      a diameter sign with no number after it ("\u00D8/2"): prose or a formula, not a bar

    Everything that is not one of those, and carries a diameter sign with a number after it, is a bar that lost its
    count and is reported as one. The count is returned as well as the problems, because a sheet whose bars all failed
    to read is a finding of its own - a check over zero bars is not a check.
    """
    problems = []
    prose = prose_sink if prose_sink is not None else []
    bars = 0
    claims = 0
    # Claims that are neither a bar nor a sentence: the backstop below is about those, not about prose.
    strict_claims = 0
    for text in texts:
        body = text.strip()
        if not body:
            continue
        sentence = bool(SENTENCE.search(body))
        if "@" in body:
            claims += 1
            match = callout.search(body)
            if not match and spacing is not None and spacing.search(body) and SECTION.search(body):
                # The sixth form: diameter and spacing, no count. Counted as a bar, because the sheet did state one.
                bars += 1
            elif not match and sentence:
                # An equals sign in the line: it is arithmetic in prose, not a callout. Listed, not failed.
                prose.append("%s: %s" % (label, body))
            elif not match:
                strict_claims += 1
                problems.append("%s: a callout that does not parse as count, diameter, spacing: %r" % (label, body))
            else:
                bars += 1
                # Not `spacing`: that is this function's compiled pattern, and rebinding it to an int here made the
                # next "@" line that is not a callout call .search() on an int and take the whole sheet's glyph
                # result down with an AttributeError. One sheet with a callout and a note mentioning a stud spacing
                # was enough - the second "@" line is the one that crashed.
                n, dia, sp = int(match.group(1)), int(match.group(2)), int(match.group(3))
                if n < 1 or n > MAX_BARS:
                    problems.append("%s: callout count %d is outside 1..%d: %r" % (label, n, MAX_BARS, body))
                if dia not in BAR_DIAMETERS:
                    problems.append("%s: callout diameter %d is not a bar the app offers: %r" % (label, dia, body))
                if sp < 25 or sp > 600:
                    problems.append("%s: callout spacing %d is outside 25..600 mm: %r" % (label, sp, body))
        elif cell is not None and cell.match(body):
            claims += 1
            bars += 1
            diameter = int(cell.match(body).group(1))
            if diameter not in BAR_DIAMETERS:
                problems.append("%s: schedule cell diameter %d is not a bar the app offers: %r" % (label, diameter, body))
        elif bar_mark is not None and bar_mark.match(body):
            claims += 1
            bars += 1
            count, diameter = int(bar_mark.match(body).group(1)), int(bar_mark.match(body).group(2))
            if count < 1 or count > MAX_BARS:
                problems.append("%s: bar mark count %d is outside 1..%d: %r" % (label, count, MAX_BARS, body))
            if diameter not in BAR_DIAMETERS:
                problems.append("%s: bar mark diameter %d is not a bar the app offers: %r" % (label, diameter, body))
        elif token is not None and token.search(body):
            claims += 1
            bars += 1
            match = token.search(body)
            count, diameter = int(match.group(1)), int(match.group(2))
            if count < 1 or count > MAX_BARS:
                problems.append("%s: bar count %d is outside 1..%d: %r" % (label, count, MAX_BARS, body))
            if diameter not in BAR_DIAMETERS:
                problems.append("%s: bar diameter %d is not a bar the app offers: %r" % (label, diameter, body))
        elif sign is not None and sign.search(body):
            claims += 1
            if sentence:
                # "Anchorage at the support face: development length of the bottom \u00D816 bar = 850 mm" states a bar
                # in a sentence; it is not a callout that lost its count.
                prose.append("%s: %s" % (label, body))
            else:
                problems.append("%s: a bar with a diameter and no count: %r" % (label, body))
        if "()" in body:
            problems.append("%s: empty parentheses, a label that lost its item letter: %r" % (label, body))
        if "?" in body and ("@" in body or "(" in body):
            problems.append("%s: replacement marker in a callout or label: %r" % (label, body))
        if forbid_escapes and ("%%" in body or "\\U+" in body):
            problems.append("%s: a raw DXF escape in the printed text: %r" % (label, body))
    if strict_claims > 0 and bars == 0:
        problems.append("%s: the sheet prints bar text and no bar reads: a callout, a mark or a schedule cell may have "
                        "lost its number, and a check over zero bars is not a check" % label)
    return problems, bars


def main():
    if len(sys.argv) != 3:
        print(__doc__.strip().splitlines()[0], file=sys.stderr)
        return 2
    pdf_path, dxf_path = sys.argv[1], sys.argv[2]
    page = pdf_text(pdf_path)
    drawing = dxf_texts(dxf_path)
    if page is None or drawing is None:
        return 2
    prose = []
    problems, pdf_callouts = check("pdf", page.splitlines(), CALL_OUT_PDF, forbid_escapes=True,
                                   bar_mark=BAR_MARK_PDF, cell=CELL_PDF, token=TOKEN_PDF, sign=SIGN_WITH_NUMBER_PDF,
                                   spacing=SPACING_PDF, prose_sink=prose)
    dxf_problems, dxf_callouts = check("dxf", drawing, CALL_OUT_DXF, forbid_escapes=False,
                                       bar_mark=BAR_MARK_DXF, cell=CELL_DXF, token=TOKEN_DXF, sign=SIGN_WITH_NUMBER_DXF,
                                       spacing=SPACING_DXF, prose_sink=prose)
    problems += dxf_problems
    # The sentences the checker read and did not judge, printed so that "it did not fail" and "it did not look" stay
    # different things. A prose line that is really a callout whose count went missing still fails above: this list is
    # for the lines that carry a colon or an equals sign, or no diameter sign at all.
    print("pdf_callouts=%d dxf_callouts=%d prose=%d problems=%d" % (pdf_callouts, dxf_callouts, len(prose), len(problems)))
    for problem in problems:
        print("  " + problem)
    for line in prose:
        print("  prose (not a callout): " + line)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
