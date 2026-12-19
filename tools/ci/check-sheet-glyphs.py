#!/usr/bin/env python3
"""The sheet's text, checked for shape rather than for characters.

Two failures on 12 Dec were invisible to "no non-ASCII text": a bar callout that lost its diameter sign printed
"3214 @ 250mm" where 32 of 14 was meant, and a clause label printed "6-5-3-6 ()" where the item letter had been.
The first is ASCII once the sign is gone; the second is a missing character, not a present one. So the question this
script asks is not what characters are on the sheet but whether each string still parses as the thing it claims.

  callout    every text that states a bar run is count, diameter, spacing, in either of the two shapes the app
             prints: "32\u00D814 @ 250 mm" and "32\u00D814, SPACING 250 mm" (DXF: %%c for \u00D8). A summary line
             separated by "|" is parsed part by part, and a callout inside a longer text is read only behind one of
             the app's own labels and before one of its own annotations.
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

# A bar run, in either of the two shapes the app prints.
#
# "@ n mm" is SheetBarCallout.of. "SPACING n mm" is SheetBarCallout.spacingText, which is what the drawing code puts
# on every label and every stirrup line - "8Ø12, SPACING 125 mm" - and it never carries an "@". The checker used to
# accept only the @ form, so the app's own labels fell through to the bar-mark branch and were reported as a diameter
# sign in a text that is neither a mark nor a callout: 14 findings on #1759's stairs sheet, none of them a defect in
# the sheet. The form stands - it is unambiguous to a fabricator and it is on every sheet already - so the checker
# learns it. The count is optional in the SPACING form because spacingText prints "Ø8, SPACING 125 mm" for a stirrup
# row, where the count is per metre and the schedule states it; the @ form still requires one.
CALL_OUT = re.compile(
    r"(\d{1,3})?\s*[\u00D8\u03A6\u03C6\u2300]\s*(\d{1,2})\s*"
    r"(?:@\s*(\d{1,3})(?:\s*mm)?|,\s*SPACING\s+(\d{1,3})\s*mm)", re.IGNORECASE)
# The same, for a DXF group-1 value, where the diameter sign is the escape %%c.
CALL_OUT_DXF_TEXT = re.compile(
    r"(\d{1,3})?\s*%%[cC]\s*(\d{1,2})\s*"
    r"(?:@\s*(\d{1,3})(?:\s*mm)?|,\s*SPACING\s+(\d{1,3})\s*mm)", re.IGNORECASE)

# The words the drawing code puts in front of a callout, from its own call sites in ElementDxfDrawings, and the
# annotations it puts after one. A callout is only accepted inside a longer text when what surrounds it is one of
# these: the list is the app's, not a general licence to find a bar run in any sentence.
CALLOUT_LABELS = {
    "MAIN", "SECONDARY", "TOP", "BOTTOM", "CAP BOTTOM", "STEM MAIN", "VERT", "HORZ",
    "STIRRUPS", "STIRRUP", "TIE", "TIES", "LEG",
}
CALLOUT_SUFFIX = re.compile(
    r"^(?:,\s*\d+\s*deg hooks|\(\d+ LEGS\)|,\s*COVER \d+ mm \(EARTH FACE\)\.|THROUGH THE FOOTING DEPTH)$",
    re.IGNORECASE)
# The report's own labels, each with the place that prints it. A callout is read inside a sentence only behind one
# of these, so "FOO 8Ø12 @ 125 mm" is still a problem. The list is the engines' code notes, not a general licence:
#   "Main reinforcement", "Distribution"   ECPStaircase.kt:420, SBCStaircase.kt:296-297, SBCFooting.kt:197
#   "Top steel at supports"                ECPStaircase.kt:470, StairViewModel.kt:410
#   "at supports"                          the same sentence as pdftotext wraps it when the label column is wide
#   "Secondary reinforcement", "Bottom reinforcement", "Stirrups", "Ties"   the same note shape on the other pages
PROSE_LABELS = (
    "main reinforcement", "secondary reinforcement", "bottom reinforcement",
    "distribution", "top steel at supports", "at supports", "stirrups", "ties",
)
# What may follow a callout that is quoted inside a sentence: a separator, and only a separator. The tail is where a
# callout stops being the whole text, so a word with no separator in front of it - "8Ø12 @ 125 mm BAR" - still fails.
PROSE_TAIL_SEPARATORS = ("(", ";", ".", ",", " -", " \u2014", " per", " and ", " of ")

# The report's table rows: a label in one column and the bar mark in the next, separated by the layout's spacing.
# The mark a table row puts in its second column: a count and a diameter, or a diameter alone.
MARK_ROW = re.compile(r"^(\d{0,3})\s*[\u00D8\u03A6\u03C6\u2300]\s*(\d{1,2})$")
TABLE_ROW = re.compile(r"^(?P<label>[A-Za-z][A-Za-z /()'-]{2,40}?)\s{2,}(?P<mark>\d{0,3}\s*[\u00D8\u03A6\u03C6\u2300]\s*\d{1,2})$")
# A bar mark with no spacing at all: a column's longitudinal bars are a count and a diameter, and the engine has no
# spacing to give them. Demanding one made the gate red every column sheet for printing the truth ("8Ø12"). A text
# that does carry a spacing word is still held to the full form, so a stirrup line that lost its number still fails.
#
# The limit this leaves, stated here because nothing else will say it: a beam or a stair sheet whose main-bar callout
# lost its spacing prints exactly the shape this accepts, so "8Ø12" where the sheet owed "8Ø12 @ 125 mm" passes this
# checker. That is the page's own artifact case's job - it is the one that knows which sentence the page owes - and
# this checker must not try to guess it from the shape of the text.
BAR_MARK_PDF = re.compile(r"^(\d{1,3})[\u00D8\u03A6\u03C6\u2300](\d{1,2})$")
BAR_MARK_DXF = re.compile(r"^(\d{1,3})%%[cC](\d{1,2})$")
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
    """Every TEXT or MTEXT entity as {text, x, y, layer}, in file order.

    The position is kept for one rule: a bare diameter is a schedule cell where the count sits in the next column,
    and it is a callout that lost its count anywhere else on the sheet. Telling those apart needs to know where the
    text sits, not only what it says.
    """
    try:
        with open(path, "r", encoding="utf-8", errors="replace") as handle:
            lines = [line.rstrip("\r\n") for line in handle]
    except OSError as exc:
        print("cannot read the DXF: " + str(exc), file=sys.stderr)
        return None
    texts, entity, i = [], "", 0
    current = None
    while i + 1 < len(lines):
        code, value = lines[i].strip(), lines[i + 1].strip()
        i += 2
        if code == "0":
            if current is not None:
                texts.append(current)
                current = None
            entity = value
        elif entity in ("TEXT", "MTEXT"):
            if code == "1":
                current = current or {"x": 0.0, "y": 0.0, "layer": ""}
                current["text"] = value
            elif code in ("10", "20", "8") and current is not None:
                try:
                    if code == "10":
                        current["x"] = float(value)
                    elif code == "20":
                        current["y"] = float(value)
                    else:
                        current["layer"] = value
                except ValueError:
                    pass
    if current is not None:
        texts.append(current)
    return [t for t in texts if "text" in t]


# A diameter with no count in front of it. In a schedule it is a cell whose count is in the next column; anywhere
# else on a sheet it is a callout that lost its count, which is one of the defects this checker exists to catch.
BARE_DIA = re.compile(r"^[\u00D8\u03A6\u03C6\u2300]\s*(\d{1,2})$")
BARE_DIA_DXF = re.compile(r"^%%[cC]\s*(\d{1,2})$")
# How many bare diameters have to share a column before the column is read as a schedule's: a table has one per row,
# and a stray mark on the drawing has none beside it.
SCHEDULE_COLUMN_MIN = 3


def prose_callout(pattern, text):
    """The callout inside a report sentence, when the words in front of it are one of the report's own labels."""
    lower = text.lower()
    for label in PROSE_LABELS:
        if not lower.startswith(label):
            continue
        rest = text[len(label):].lstrip()
        if rest.startswith(":"):
            rest = rest[1:].lstrip()
        inner = pattern.match(rest)
        if not inner:
            return None
        tail = rest[inner.end():].strip()
        if tail and not tail.startswith(PROSE_TAIL_SEPARATORS):
            return None
        return inner
    return None


def parse_bar(part, dxf):
    """(count, diameter, spacing) for a text that states a bar run, or None.

    Three accepted shapes, each bounded to where the app prints it:
      - a bare callout in either spacing clause: "8Ø12 @ 125 mm", "8Ø12, SPACING 125 mm";
      - a callout behind one of the drawing's own labels and before one of its own annotations;
      - a callout quoted in a report sentence, behind one of the report's labels, with a separator after it.
    A bar mark with no spacing is handled by the caller, because whether a bare diameter is a schedule cell or a
    callout that lost its count depends on where it sits on the sheet.
    """
    pattern = CALL_OUT_DXF_TEXT if dxf else CALL_OUT
    text = part.strip()
    m = pattern.search(text)
    if m:
        before = text[:m.start()].strip()
        after = text[m.end():].strip()
        if before:
            label = re.sub(r"^\d+\s+", "", before.rstrip(":").strip()).upper()
            if label not in CALLOUT_LABELS:
                m = None
        if m and after and not CALLOUT_SUFFIX.match(after):
            m = None
    if not m:
        m = prose_callout(pattern, text)
    if not m:
        return None
    count = int(m.group(1)) if m.group(1) else 0
    diameter = int(m.group(2))
    spacing = int(m.group(3) or m.group(4))
    return count, diameter, spacing


def check(label, texts, forbid_escapes, bar_mark=None, dxf=False):
    items = []
    for item in texts:
        if dxf:
            items.append((item.get("text", ""), item.get("x")))
        else:
            items.append((item, None))
    # The columns of bare diameters, so a schedule cell can be told from a callout that lost its count.
    columns = {}
    for text, x in items:
        if x is not None and BARE_DIA_DXF.fullmatch(text.strip()):
            key = round(x, 0)
            columns[key] = columns.get(key, 0) + 1

    problems = []
    callouts = 0
    signs = 0
    for body, x in items:
        body = body.strip()
        if not body:
            continue
        if "%%" in body or "\\U+" in body:
            signs += 1
        for part in (body.split("|") if "|" in body else [body]):
            piece = part.strip()
            if not piece:
                continue
            carries = "@" in piece or "\u00D8" in piece or "%%c" in piece or "%%C" in piece
            if not carries:
                continue
            # A schedule cell: a bare diameter in a column of them. Anywhere else, the same text is a callout that
            # lost its count and is reported below.
            bare = BARE_DIA_DXF.fullmatch(piece) if dxf else BARE_DIA.fullmatch(piece)
            if bare is not None:
                in_column = x is not None and columns.get(round(x, 0), 0) >= SCHEDULE_COLUMN_MIN
                if not in_column:
                    problems.append("%s: a bare diameter outside a schedule column, so a callout lost its count: %r"
                                    % (label, piece))
                    continue
                diameter = int(bare.group(1))
                callouts += 1
                if diameter not in BAR_DIAMETERS:
                    problems.append("%s: schedule diameter %d is not a bar the app offers: %r"
                                    % (label, diameter, piece))
                continue
            parsed = parse_bar(piece, dxf)
            if parsed is None:
                # A report table row: a label in one column, the mark in the next.
                row = TABLE_ROW.match(piece)
                if row is not None and row.group("label").strip().lower() in PROSE_LABELS:
                    inner = MARK_ROW.fullmatch(row.group("mark"))
                    count = int(inner.group(1)) if inner and inner.group(1) else 0
                    diameter = int(inner.group(2)) if inner else 0
                    if inner is not None and diameter:
                        callouts += 1
                        if count and (count < 1 or count > 200):
                            problems.append("%s: table row count %d is outside 1..200: %r" % (label, count, piece))
                        if diameter not in BAR_DIAMETERS:
                            problems.append("%s: table row diameter %d is not a bar the app offers: %r"
                                            % (label, diameter, piece))
                        continue
                mark = bar_mark.match(piece) if bar_mark is not None else None
                if mark is not None and "@" not in piece and "SPACING" not in piece.upper():
                    count, diameter = int(mark.group(1)), int(mark.group(2))
                    callouts += 1
                    if count < 1 or count > 200:
                        problems.append("%s: bar mark count %d is outside 1..200: %r" % (label, count, piece))
                    if diameter not in BAR_DIAMETERS:
                        problems.append("%s: bar mark diameter %d is not a bar the app offers: %r"
                                        % (label, diameter, piece))
                    continue
                if "@" in piece or "SPACING" in piece.upper():
                    problems.append("%s: a callout that does not parse as count, diameter, spacing: %r"
                                    % (label, piece))
                else:
                    problems.append("%s: a diameter sign in a text that is neither a bar mark nor a callout: %r"
                                    % (label, piece))
                continue
            count, diameter, spacing = parsed
            callouts += 1
            if count and (count < 1 or count > 200):
                problems.append("%s: callout count %d is outside 1..200: %r" % (label, count, piece))
            if diameter not in BAR_DIAMETERS:
                problems.append("%s: callout diameter %d is not a bar the app offers: %r" % (label, diameter, piece))
            if spacing < 25 or spacing > 600:
                problems.append("%s: callout spacing %d is outside 25..600 mm: %r" % (label, spacing, piece))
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
    problems, pdf_callouts = check("pdf", page.splitlines(), forbid_escapes=True,
                                   bar_mark=BAR_MARK_PDF)
    dxf_problems, dxf_callouts = check("dxf", drawing, forbid_escapes=False,
                                       bar_mark=BAR_MARK_DXF, dxf=True)
    problems += dxf_problems
    print("pdf_callouts=%d dxf_callouts=%d problems=%d" % (pdf_callouts, dxf_callouts, len(problems)))
    for problem in problems:
        print("  " + problem)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
