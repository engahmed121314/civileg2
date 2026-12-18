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
  spacing    a sheet that names its spacing in words: 31\u00D812, SPACING 125 mm
  note       prose about a rule cites the rule, and its diameters are not judged: "min \u00D810 up to \u00D832 bars OK"
             (counted, printed, and compared against tools/ci/glyph-notes-baseline.txt so the count cannot rise unseen)
  present    a sheet that prints a diameter sign anywhere prints at least one callout
  parens     no "()" anywhere: an empty pair is a label that lost its item letter
  marker     no replacement marker ("?") inside a callout or a clause label
  escape     the PDF text carries no DXF escape (\\U+XXXX, %%c); the DXF may carry them

Usage: check-sheet-glyphs.py <report.pdf> <drawing.dxf>
Exit: 0 clean, 1 the sheet has one of the defects above, 2 a file could not be read.
"""
import os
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
# Some sheets name the spacing in words instead of "@": "MAIN 31%%c12, SPACING 125 mm", "TIES %%c8, SPACING 288 mm",
# "CAP BOTTOM 22%%c14, SPACING 100 mm". It is the same three numbers as a callout and it is checked the same way, with
# the count optional because the sheet leaves it out when the steel is a distribution or a tie ring and there is no
# count to give. What that costs, said plainly: on this notation the diameter and the spacing are checked on every
# line, and the count only on a line that printed one. A line that lost its count reads exactly like a line that never
# had one, so "checked" here does not mean everything on the line was checked - it means every number the line still
# carries was. The schedule cell carries the same limitation for the same reason.
SPACING_PDF = re.compile(r"(?<![\d.])(?:(\d{1,3})\s*)?[\u00D8\u03A6\u03C6\u2300]\s*(\d{1,2})\s*,\s*SPACING\s*(\d{1,4})\s*mm")
SPACING_DXF = re.compile(r"(?<![\d.])(?:(\d{1,3})\s*)?%%[cC]\s*(\d{1,2})\s*,\s*SPACING\s*(\d{1,4})\s*mm")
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
# The column headings of a bar schedule. A sheet whose only steel is bare diameters is a schedule, and a schedule has
# a table: without one of these on the sheet those diameters are rows whose bars went missing, not a table. This is a
# requirement on the sheet, not a loosening of the rule that something must parse.
SCHEDULE_HEADERS = {"MARK", "DIA", "CUT LEN", "SPACING", "COUNT", "KG", "LENGTH"}
# The characters that mean "diameter", and nothing else. This used to be "any %% or any \U+ escape", which counted a
# degree sign and a multiplication sign as diameter signs: the seismic drawing prints no steel text at all and still
# failed with "prints a diameter sign but nothing parses", because it prints a degree symbol. A sign that is not one of
# these four characters or the DXF %%c code is not a diameter, and the sheet is not judged as if it were.
DIAMETER_SIGNS = ("\u00D8", "\u03A6", "\u03C6", "\u2300")
# A note is prose about a rule, and what makes it prose rather than a steel row is that it cites the rule: a standard
# and a clause number. A text that carries a diameter sign, parses as no shape, and cites a clause is a note, and its
# diameters are not judged - "min Ø10 up to Ø32 bars OK" is the sheet explaining a rule, not three bars. A callout
# that cites a clause still goes down the callout branch first, so this exemption only ever reaches prose.
#
# An exemption that is silent is a check that cannot fail, so the count of notes is reported per page and compared
# against tools/ci/glyph-notes-baseline.txt: a page whose notes rise fails, because real callouts turning into prose
# is exactly the change nobody would otherwise see.
CITATION = re.compile(r"\b(?:SBC|ECP|ACI|AISC|BS|EN|ISO)\s*[-0-9]")
# A stirrup or a distribution has no count to give, and the sheet says so in words: "Stirrups   Ø8 @ 200 mm",
# "Result: Strap stirrups: Ø8@200 mm", "As,req = 291 mm²/m → Ø12 c/c 200 mm". The word is required, the same way the
# stud shape requires "studs": without it this is a callout that lost its count and still fails.
SPACED_WORDS = re.compile(r"\b(?:stirrups?|ties|links?)\b|c/c", re.IGNORECASE)
NO_COUNT_BARS = re.compile(r"(?<![\d.])[\u00D8\u03A6\u03C6\u2300]\s*(\d{1,2})\s*(?:c/c|@)\s*(\d{1,4})\s*mm")


# A diameter sign is followed by a number. Ø followed by a letter is not a diameter: it is the strength-reduction
# factor the reports print as "ØPn = 1190 kN", and the PDF's WinAnsi map turns phi into the same character. Reading
# that as a diameter made the column report fail on its own capacity line.
DIAMETER_SIGN = re.compile(r"[\u00D8\u03A6\u03C6\u2300]\s*\d|%%[cC]\s*\d")


def has_diameter_sign(body):
    return DIAMETER_SIGN.search(body) is not None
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


def spacing_form_problems(label, match, body):
    """A sheet that names its spacing in words: count (optional), diameter, spacing, each checked when present."""
    problems = []
    if match.re.groups == 2:
        count, diameter, spacing = None, int(match.group(1)), int(match.group(2))
    else:
        count, diameter, spacing = match.group(1), int(match.group(2)), int(match.group(3))
    if count is not None and not 1 <= int(count) <= 200:
        problems.append("%s: spaced callout count %s is outside 1..200: %r" % (label, count, body))
    if diameter not in BAR_DIAMETERS:
        problems.append("%s: spaced callout diameter %d is not a bar the app offers: %r" % (label, diameter, body))
    if spacing < 25 or spacing > 600:
        problems.append("%s: spaced callout spacing %d is outside 25..600 mm: %r" % (label, spacing, body))
    return problems


def check(label, texts, callout, forbid_escapes, bar_mark=None, diameter_only=None, stud=None,
          ties=None, section=None, spacing_form=None, neighbour_citation=False):
    problems = []
    callouts = 0
    parsed = 0
    cells = 0
    headers = 0
    notes = 0
    signs = 0
    stripped = [t.strip() for t in texts]
    for index, text in enumerate(texts):
        body = text.strip()
        if not body:
            continue
        if body.upper() in SCHEDULE_HEADERS:
            headers += 1
        has_sign = has_diameter_sign(body)
        if has_sign:
            signs += 1
        parsed_here = 0
        studs_found = list(stud.finditer(body)) if stud is not None else []
        ties_found = list(ties.finditer(body)) if ties is not None else []
        section_found = list(section.finditer(body)) if section is not None else []
        spaced_found = list(spacing_form.finditer(body)) if spacing_form is not None else []
        no_count_found = list(NO_COUNT_BARS.finditer(body)) if spacing_form is not None and SPACED_WORDS.search(body) else []
        # callout.search, not finditer: a fresh iterator is always truthy, so "not finditer(...)" is always False.
        if no_count_found and callout.search(body) is None:
            # A stirrup or distribution the sheet has named, with or without an "@": "Ø8 @ 200 mm" under a Stirrups
            # label, or "Ø12 c/c 200 mm". Checked here, before the callout branch, because a line like the first has
            # an "@" and would otherwise be read as a callout that lost its count.
            for match in no_count_found:
                callouts += 1
                parsed += 1
                parsed_here += 1
                problems += spacing_form_problems(label, match, body)
        elif spaced_found:
            # The sheet names its spacing in words. Checked here, before the "@" callout, because such a line has no
            # "@" and would otherwise be read as a bar mark with its spacing never looked at.
            for match in spaced_found:
                callouts += 1
                parsed += 1
                parsed_here += 1
                problems += spacing_form_problems(label, match, body)
        elif ties_found:
            # A pile's steel: longitudinal bars with their ties, counted as a callout because it is bar steel.
            for match in ties_found:
                callouts += 1
                parsed += 1
                parsed_here += 1
                problems += ties_problems(label, match, body)
        elif section_found and "@" not in body:
            # A member dimension - a diameter and a length - not bar steel, and not counted as a callout.
            for match in section_found:
                parsed += 1
                parsed_here += 1
                problems += section_problems(label, match, body)
        elif studs_found:
            # Checked as studs and not as a callout: the same three numbers mean a different quantity in each shape,
            # and this text says which one it is. A stud ring's count is a total, so it gets its own bound.
            for match in studs_found:
                parsed += 1
                parsed_here += 1
                problems += ranges(label, "stud", match, body, count_max=2000)
        elif "@" in body:
            # Every callout in the line, not the first: a row that prints two must have both checked.
            found = list(callout.finditer(body))
            if not found:
                problems.append("%s: a callout that does not parse as count, diameter, spacing: %r" % (label, body))
            for match in found:
                callouts += 1
                parsed += 1
                parsed_here += 1
                problems += ranges(label, "callout", match, body)
        elif has_sign and bar_mark is not None:
            # A mark with no spacing word is a count and a diameter. Anything carrying a diameter sign that is
            # neither shape is a callout that lost something, and still fails.
            found = list(bar_mark.finditer(body))
            cell = diameter_only.fullmatch(body) if diameter_only is not None else None
            if not found and cell is None:
                # Neither shape. If it cites a clause it is prose about a rule and its diameters are not judged; if it
                # does not, it is a callout that lost something and still fails.
                wrapped = neighbour_citation and (
                    (index > 0 and CITATION.search(stripped[index - 1]))
                    or (index + 1 < len(stripped) and CITATION.search(stripped[index + 1])))
                if CITATION.search(body) or wrapped:
                    notes += 1
                else:
                    problems.append("%s: a diameter sign in a text that is neither a bar mark nor a callout, and it "
                                    "cites no clause, so it is not a note either: %r" % (label, body))
            elif cell is not None and not found:
                # A schedule cell: a diameter with no count and no spacing, which is a column of a table rather than
                # a callout. Its diameter is still checked; it is not counted as a callout because it is not one.
                parsed += 1
                parsed_here += 1
                cells += 1
                diameter = int(cell.group(1))
                if diameter not in BAR_DIAMETERS:
                    problems.append("%s: schedule diameter %d is not a bar the app offers: %r"
                                    % (label, diameter, body))
            for match in found:
                callouts += 1
                parsed += 1
                parsed_here += 1
                problems += ranges(label, "bar mark", match, body)
        if "()" in body:
            problems.append("%s: empty parentheses, a label that lost its item letter: %r" % (label, body))
        if "?" in body and ("@" in body or "(" in body):
            problems.append("%s: replacement marker in a callout or label: %r" % (label, body))
        if forbid_escapes and ("%%" in body or "\\U+" in body):
            problems.append("%s: a raw DXF escape in the printed text: %r" % (label, body))
    if signs > 0 and parsed == 0 and notes == 0:
        problems.append("%s: the sheet prints a diameter sign but nothing on it parses as steel: a callout may have "
                        "lost its diameter, and a check over zero callouts is not a check" % label)
    elif signs > 0 and parsed == 0 and notes > 0:
        pass  # every sign on the sheet is inside a note: nothing to check, and the count says so
    elif signs > 0 and callouts == 0 and cells > 0 and headers == 0:
        problems.append("%s: the sheet's only steel is %d bare diameter(s) and it prints no schedule header (MARK, "
                        "DIA, CUT LEN, SPACING, COUNT, KG): a diameter whose row is missing, not a schedule" % (label, cells))
    return problems, callouts, notes, signs


def notes_baseline(path):
    """The note count each page is allowed, from a committed file: <page> <notes>, comments and blanks ignored."""
    allowed = {}
    try:
        with open(path, "r", encoding="utf-8") as handle:
            for raw in handle:
                line = raw.strip()
                if not line or line.startswith("#"):
                    continue
                parts = line.split()
                if len(parts) == 2:
                    allowed[parts[0]] = int(parts[1])
    except OSError:
        return None
    return allowed


def notes_rise_problem(page, notes, allowed):
    """A page whose notes are more than it is allowed: real callouts may have turned into prose."""
    if allowed is None:
        return None
    limit = allowed.get(page, 0)
    if notes > limit:
        return ("%s: %d note(s) that cite a clause, against %d allowed in tools/ci/glyph-notes-baseline.txt: a steel "
                "callout may have turned into prose. If the rise is the sheet being right, raise the baseline in the "
                "commit that says why." % (page, notes, limit))
    return None


def main():
    args = [a for a in sys.argv[1:]]
    page_id = None
    if "--page" in args:
        i = args.index("--page")
        if i + 1 >= len(args):
            print("--page needs a page id", file=sys.stderr)
            return 2
        page_id = args[i + 1]
        del args[i:i + 2]
    if len(args) != 2:
        print(__doc__.strip().splitlines()[0], file=sys.stderr)
        return 2
    pdf_path, dxf_path = args[0], args[1]
    page = pdf_text(pdf_path)
    drawing = dxf_texts(dxf_path)
    if page is None or drawing is None:
        return 2
    problems, pdf_callouts, pdf_notes, pdf_signs = check("pdf", page.splitlines(), CALL_OUT_PDF, forbid_escapes=True,
                                   bar_mark=BAR_MARK_PDF, diameter_only=DIAMETER_ONLY_PDF, stud=STUD_PDF,
                                   ties=TIES_PDF, section=SECTION_PDF, spacing_form=SPACING_PDF,
                                   neighbour_citation=True)
    dxf_problems, dxf_callouts, dxf_notes, dxf_signs = check("dxf", drawing, CALL_OUT_DXF, forbid_escapes=False,
                                       bar_mark=BAR_MARK_DXF, diameter_only=DIAMETER_ONLY_DXF, stud=STUD_DXF,
                                       ties=TIES_DXF, section=SECTION_DXF, spacing_form=SPACING_DXF)
    problems += dxf_problems
    notes = pdf_notes + dxf_notes
    if page_id is not None:
        rise = notes_rise_problem(page_id, notes, notes_baseline(os.path.join(os.path.dirname(__file__),
                                                                            "glyph-notes-baseline.txt")))
        if rise:
            problems.append(rise)
    # A side with no diameter sign anywhere has nothing to check, and says so: a green over nothing is not a pass,
    # and a reader of this line has to be able to tell the two apart.
    print("pdf_callouts=%d dxf_callouts=%d pdf_signs=%d dxf_signs=%d notes=%d problems=%d"
          % (pdf_callouts, dxf_callouts, pdf_signs, dxf_signs, notes, len(problems)))
    if pdf_signs == 0:
        print("pdf=measured-but-empty: the report prints no diameter sign, so nothing there was checked")
    if dxf_signs == 0:
        print("dxf=measured-but-empty: the drawing prints no diameter sign, so nothing there was checked")
    for problem in problems:
        print("  " + problem)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
