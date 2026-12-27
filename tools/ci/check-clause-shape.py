#!/usr/bin/env python3
"""Check the shape of a clause label and a bar callout in an exported sheet.

What it answers, and nothing else:

  1. A clause label's parentheses are non-empty. "4-2-1-3 ()" is what a letter looks
     like after a writer dropped it, and it is indistinguishable from a typo to the
     engineer reading the paper.
  2. No Arabic item letter is left inside English text. The letter is the print's; the
     English sheet spells it in Latin, and a leftover reaches the paper as a gap in the
     PDF or as a literal \\U+XXXX in a DXF viewer.
  3. A bar callout carries a diameter sign between its count and its bar size. The sheets
     write it two ways - "32Ø14 @ 250mm" and "9%%c20 leave 6.8 mm" - so the shape checked is
     count, diameter, bar size; "3214 @ 250mm" is a callout that lost its diameter, which
     reads as a 3214-count of something.

A callout is a token in a drawing's text, not a substring of a sentence. "MAIN 4Ø20" and
"240Ø8@105 (SCHEMATIC)" are callouts; "cannot be placed in a 400 mm section: 9Ø20 leave
6.8 mm clear" is a refusal that names a bar, and counting it as a callout made the guard
red a page for saying why a row was refused - the opposite of the behaviour the sheets are
asked for. What follows the token decides: a unit, a column boundary or the end of the text
is a callout; a word is prose. The DXF is read one text entity at a time so a callout
cannot be assembled across two entities.

  4. A sheet that prints its bars as a schedule table is read as a table. The strap footing
     writes MARK, DIA, CUT LEN, SPACING, COUNT, KG with one cell per column, so it has no
     count-diameter-size token anywhere and the callout reading measures nothing on it. The
     table is read on its own terms: every row must carry a diameter in its DIA cell and a
     count in its COUNT cell. How many rows were read is printed, and a run that reads none
     when it was asked for a schedule is a failure, not a pass.

The count of callouts found is printed with the verdict, and a run that finds none is a
failure rather than a pass: a check over an empty set measured nothing.

Exit: 0 clean, 2 nothing to read, 3 nothing to cross-check, 4 problems found.
"""
import argparse
import re
import subprocess
import sys

EMPTY_PARENS = re.compile(r"\b\d+(?:-\d+)+(?:-\d+)*\s*\(\s*\)")
ARABIC_ITEM = re.compile(r"\(\s*[\u0600-\u06FF]\s*\)")
# count, diameter sign, bar size. The diameter is written as the glyph in a PDF and as the
# AutoCAD code %%c in a DXF.
CALLOUT = re.compile(r"(\d{1,3})\s*(?:Ø|Φ|φ|⌀|%%[cC])\s*(\d{1,2})")
# What may follow a callout and still leave it a callout: a unit, or nothing.
UNITS_AFTER = {"mm", "MM", "Mm", "cm", "CM", "c/c", "mm2", "mm²", "m"}
# A run of two or more spaces is a column boundary in pdftotext -layout, not a sentence.
COLUMN_GAP = re.compile(r"\s{2,}")
# A bar schedule: one cell per column, in this order. Read on its own terms because a table
# carries no count-diameter-size token - the count and the diameter are in different columns.
SCHEDULE_HEADER = ("MARK", "DIA", "CUT LEN", "SPACING", "COUNT", "KG")
# The report prints its schedule in its own columns, not the DXF's mark table: one line per row, the member and the
# bar mark first, and the Dia heading wrapped onto a second line. Two shapes of one thing, so both are read.
BBS_HEADER = ("Member", "Bar", "Dia", "Shape", "Qty", "Length/bar", "Weight", "Total")
DIAMETER_CELL = re.compile(r"^(?:%%[cC]|[ØΦφ⌀])\s*\d{1,2}$")
# A schedule cell on its own: the diameter with no count, because the count is in the table's own column.
BARE_CELL = re.compile(r"^(?:%%[cC]|[ØΦφ⌀])\s*(\d{1,2})$")
INTEGER_CELL = re.compile(r"^\d{1,4}$")
# A SPACING cell holds one spacing, or a dash when the row has none. It may also hold two, written
# "117.6/200": a beam's stirrups are spaced 117.6 mm in the end zones and 200 mm between them, and the
# schedule states both in the one cell rather than splitting the mark in two. Read here as a spacing,
# because that is what it is - not as a malformed number.
NUMBER_OR_DASH_CELL = re.compile(r"^(?:\d+(?:\.\d+)?|-)(?:/\d+(?:\.\d+)?)?$")
# The app's check-row format: a demand against its limit, "0.393 / 0.250 %", printed by every page and
# every sheet (SafetyCheckRowModel). A cell in that shape is never a schedule cell, so a run of cells
# carrying it is a check row and not a row of the bar schedule.
CHECK_ROW_CELL = re.compile(r"^\s*\d+(?:\.\d+)?\s+/\s+\d+(?:\.\d+)?(?:\s*[A-Za-z%]{1,6})?\s*$")
# A check row is told apart from a two-zone spacing by what follows the second number: a limit carries
# a unit ("0.393 / 0.250 %", "117.6 / 200 mm"), while a spacing cell carries nothing ("117.6/200").


def read(path):
    if path.lower().endswith(".pdf"):
        try:
            return subprocess.run(["pdftotext", "-layout", path, "-"],
                                  capture_output=True, text=True, check=True).stdout
        except Exception as exc:  # noqa: BLE001 - the message is the finding
            print("could not read %s: %s" % (path, exc))
            return None
    try:
        with open(path, encoding="utf-8", errors="replace") as fh:
            return fh.read()
    except OSError as exc:  # noqa: BLE001 - the message is the finding
        # A path that is not there, or is a directory, or cannot be opened. This is the same
        # refusal as the PDF branch above: a sentence naming the file, not a traceback. In a CI
        # log a traceback reads as the checker being broken, which is the one thing a refusal
        # must never look like - the checker works, the argument does not.
        print("could not read %s: %s" % (path, exc.strerror or exc))
        return None


def is_a_callout(rest):
    """Does the text after a count-diameter-size token leave it a callout?

    A unit, a column boundary or the end of the text does. A word does not: that is a
    sentence about a bar, and a sentence is not a callout.
    """
    stripped = rest.lstrip()
    gap = len(rest) - len(stripped)
    if not stripped:
        return True
    if gap >= 2:
        return True
    # The whitespace after the punctuation goes too. Without it, ", SPACING 250 mm" left a leading space, the word
    # match below found nothing, and the sentence "STEM MAIN 11%%c16, SPACING 250 mm, COVER 50 mm" was read as a
    # callout of eleven 16 mm bars - which is what made the retaining wall's cross-check demand that the report
    # repeat a per-metre statement as a callout.
    tail = stripped.lstrip("([{,'\";:.-\u2013\u2014").lstrip()
    word = re.match(r"[A-Za-z]+", tail)
    if word is None:
        return True
    return word.group(0) in UNITS_AFTER


def callouts_in(text):
    """Every callout token in one line or one text entity, in order."""
    found = []
    for match in CALLOUT.finditer(text):
        if is_a_callout(text[match.end():]):
            found.append((match.group(1), match.group(2)))
    return found


def dxf_text_entities(text):
    """The values of the DXF group code 1 - one entry per text entity.

    A DXF is a stream of code/value line pairs, and code 1 carries a text value. Reading it
    this way is what makes "a callout is one text entity" checkable: a callout split across
    two entities is not a callout on the sheet, whatever the file's raw bytes look like.

    The pairs are walked in step, not by looking for a line that says "1". Looking for one
    mis-reads a sheet whose text value IS a group code: a bar schedule's MARK column is 1, 2,
    3, so the value "1" was taken for a code and the next entity's code was read as its value,
    which shifted every cell after it and made a well-formed schedule fail on its own MARK.
    """
    lines = text.splitlines()
    values = []
    for index in range(0, len(lines) - 1, 2):
        if lines[index].strip() == "1":
            values.append(lines[index + 1])
    return values


def dxf_callouts(text):
    """Callouts the DXF prints, one text entity at a time."""
    found = []
    for value in dxf_text_entities(text):
        found.extend(callouts_in(value))
    return found


def is_dxf(text):
    """A DXF is a stream of group code / value pairs, so a bare splitlines() interleaves the two."""
    return "\nENTITIES\n" in text or "\nAC10" in text


def bbs_schedule_rows(lines):
    """The report's bar bending schedule, read as cells the same way the mark table is.

    The sheet prints Member / Bar / Dia / Shape / Qty / Length per bar / Weight / Total, one row per line with the
    columns held by character offset, and its Dia heading wraps onto a second line - so the heading is recognised by
    its seven named columns rather than by one line of six words. A row whose Dia cell is not a number is a problem:
    that is the lost diameter this checker exists to catch, in the report's own table rather than in a sentence.

    Returns (rows, problems). An empty pair means this shape is not on the page.
    """
    for index, line in enumerate(lines):
        if not all(heading in line for heading in BBS_HEADER):
            continue
        rows, problems = [], []
        for row_line in lines[index + 1:]:
            if not row_line.strip():
                continue
            # The Dia heading wraps onto a second line ("(mm)") that carries no digit: it is part of the heading,
            # not the first row, and breaking on it would read a page with a schedule as a page with none.
            if not any(ch.isdigit() for ch in row_line):
                continue
            # Split the row from its own left edge, not from the column the heading's first word starts at. The
            # heading is indented under the table's title, while a data row begins with its member name at the
            # row's first character: reading from the heading's offset cut the member column off and moved every
            # cell one to the left, so the Shape column was read as the diameter and the Length/bar column as the
            # count - which reported a bar the report does state as missing from the report.
            cells = [c for c in COLUMN_GAP.split(row_line) if c]
            # A row is a member, a bar mark and a diameter: anything else (the total line, the next section's
            # heading) ends the table.
            if len(cells) < 5 or not INTEGER_CELL.match(cells[1]):
                break
            if not re.match(r"^\d{1,3}$", cells[2]):
                problems.append("the schedule: mark %s has no bar diameter in its DIA cell: %r" % (cells[1], cells[2]))
                continue
            rows.append(cells)
        return rows, problems
    return [], []


def schedule_rows(text):
    """Every row of a bar schedule table, read as cells rather than as a sentence.

    Two encodings, because the same sheet is read as a PDF and as a DXF. A layout PDF puts a
    whole row on one line with runs of spaces between the columns; a DXF writes every cell as
    its own text entity, so the heading is six consecutive one-word lines and the cells follow
    in row order. Both are read here; a sheet that prints neither has no schedule.

    Returns (rows, problems). A row whose DIA cell is not a diameter, or whose COUNT cell is not
    a number, is a problem - that is the table's own form of the lost diameter the callout
    reading catches in a sentence.
    """
    # Not stripped: the layout path reads columns by character offset, and stripping a row moves its cells.
    lines = dxf_text_entities(text) if is_dxf(text) else text.splitlines()
    problems = []

    def read_cells(cells, where):
        if any(CHECK_ROW_CELL.match(cell) for cell in cells):
            # A check row that happens to sit inside the table's cells is not a schedule row. It is skipped
            # rather than reported: a demand against its limit is the app's own format on every page.
            return None
        if len(cells) < len(SCHEDULE_HEADER):
            problems.append("%s: a schedule row has %d cell(s) where the heading has %d: %r"
                            % (where, len(cells), len(SCHEDULE_HEADER), cells))
            return None
        cells = cells[:len(SCHEDULE_HEADER)]
        row = dict(zip(SCHEDULE_HEADER, cells))
        if not DIAMETER_CELL.match(row["DIA"]):
            problems.append("%s: mark %s has no bar diameter in its DIA cell: %r"
                            % (where, row["MARK"], row["DIA"]))
        if not INTEGER_CELL.match(row["COUNT"]):
            problems.append("%s: mark %s has no count in its COUNT cell: %r"
                            % (where, row["MARK"], row["COUNT"]))
        if not NUMBER_OR_DASH_CELL.match(row["SPACING"]):
            problems.append("%s: mark %s has no spacing in its SPACING cell: %r"
                            % (where, row["MARK"], row["SPACING"]))
        return row

    # One line carrying all six headings: a layout PDF.
    for index, line in enumerate(lines):
        if all(heading in line for heading in SCHEDULE_HEADER):
            # The heading may sit after a title on the same line; the table starts at the MARK column, and
            # every row below it is read from that same character offset, which is what -layout preserves.
            start = line.index("MARK")
            columns = [c for c in COLUMN_GAP.split(line[start:]) if c]
            if len(columns) != len(SCHEDULE_HEADER):
                problems.append("a schedule heading line splits into %d column(s) where %d are expected: %r"
                                % (len(columns), len(SCHEDULE_HEADER), line))
                return [], problems
            rows = []
            for row_line in lines[index + 1:]:
                if not row_line.strip():
                    continue
                if len(row_line) < start:
                    break
                cells = [c for c in COLUMN_GAP.split(row_line[start:]) if c]
                if not cells or not INTEGER_CELL.match(cells[0]):
                    break
                row = read_cells(cells, "the schedule")
                if row is not None:
                    rows.append(row)
            return rows, problems

    # The report's own schedule table, which is a different shape from the DXF's mark table.
    bbs_rows, bbs_problems = bbs_schedule_rows(lines)
    if bbs_rows or bbs_problems:
        return bbs_rows, bbs_problems

    # Six consecutive one-cell lines: a DXF.
    for index in range(len(lines) - len(SCHEDULE_HEADER) + 1):
        window = tuple(line.strip() for line in lines[index:index + len(SCHEDULE_HEADER)])
        if window != SCHEDULE_HEADER:
            continue
        cells = [line.strip() for line in lines[index + len(SCHEDULE_HEADER):] if line.strip()]
        rows = []
        for start in range(0, len(cells) - len(SCHEDULE_HEADER) + 1, len(SCHEDULE_HEADER)):
            chunk = cells[start:start + len(SCHEDULE_HEADER)]
            if not INTEGER_CELL.match(chunk[0]):
                break
            row = read_cells(chunk, "the schedule")
            if row is not None:
                rows.append(row)
        return rows, problems

    return [], problems


def check(text, label, require_callouts, require_schedule=0):
    problems = []
    callouts = []
    for line in text.splitlines():
        if EMPTY_PARENS.search(line):
            problems.append("%s: a clause label has empty parentheses: %r" % (label, line.strip()[:110]))
        if ARABIC_ITEM.search(line) and len(re.findall(r"[A-Za-z]", line)) >= 10:
            problems.append("%s: an Arabic item letter is left in English text: %r" % (label, line.strip()[:110]))
        callouts.extend(callouts_in(line))
    rows, schedule_problems = schedule_rows(text)
    problems += ["%s: %s" % (label, p) for p in schedule_problems]
    if require_schedule:
        if len(rows) < require_schedule:
            problems.append("%s: %d schedule row(s) read, %d required - a schedule checker that finds no schedule is the same defect one level over"
                            % (label, len(rows), require_schedule))
    elif not rows and len(callouts) < require_callouts:
        problems.append("%s: %d callout(s) parsed as count, diameter, bar size and no bar schedule was read; %d required - a check over an empty set is not a check"
                        % (label, len(callouts), require_callouts))
    return problems, len(callouts), len(rows)


def row_diameter(row):
    """The bar diameter a schedule row states, as a number, or None."""
    if isinstance(row, dict):
        cell = row.get("DIA", "")
    else:
        cell = row[2] if len(row) > 2 else ""
    match = BARE_CELL.match(str(cell).strip()) or DIAMETER_CELL.match(str(cell).strip())
    if match:
        return int(match.group(1) if match.groups() else re.sub(r"[^0-9]", "", str(cell)))
    digits = re.sub(r"[^0-9]", "", str(cell))
    return int(digits) if digits else None


def row_count(row):
    """The count a schedule row states, as a number, or None."""
    cell = row.get("COUNT") if isinstance(row, dict) else (row[4] if len(row) > 4 else None)
    text = str(cell).strip() if cell is not None else ""
    return int(text) if re.match(r"^\d{1,4}$", text) else None


def bars_on_drawing(dxf_text):
    """Every bar diameter the drawing states, and its schedule rows.

    A bar is stated in four shapes on a drawing: a callout ("28%%c18 @ 111"), a mark ("11%%c16"), a schedule cell
    ("%%c16", its count in the table's own column) and a sentence that names the bar ("STEM MAIN 11%%c16, SPACING
    250 mm"). They are the same claim about a bar, so all four are read. A comparison that reads only the callout
    shape misses the other three and then reports a bar as missing from the report that the drawing did state.
    """
    diameters = set()
    for value in dxf_text_entities(dxf_text):
        cell = BARE_CELL.match(value.strip())
        if cell:
            diameters.add(int(cell.group(1)))
        for match in CALLOUT.finditer(value):
            diameters.add(int(match.group(2)))
    rows, _ = schedule_rows(dxf_text)
    for row in rows:
        diameter = row_diameter(row)
        if diameter is not None:
            diameters.add(diameter)
    return diameters, rows


def bars_on_report(pdf_text):
    """Every bar diameter the report states, and its schedule rows. The same four shapes, read the same way."""
    diameters = set()
    for line in pdf_text.splitlines():
        cell = BARE_CELL.match(line.strip())
        if cell:
            diameters.add(int(cell.group(1)))
        for match in CALLOUT.finditer(line):
            diameters.add(int(match.group(2)))
    rows, _ = schedule_rows(pdf_text)
    for row in rows:
        diameter = row_diameter(row)
        if diameter is not None:
            diameters.add(diameter)
    return diameters, rows


def counts_by_diameter(rows):
    """How many bars of each diameter a schedule states, as the set of counts that appear for it."""
    out = {}
    for row in rows:
        diameter, count = row_diameter(row), row_count(row)
        if diameter is None or count is None:
            continue
        out.setdefault(diameter, set()).add(count)
    return out


def cross_check(pdf_text, dxf_text):
    """Every bar the drawing states has to be a bar the report states.

    The claim this check has, and the only one it can make from two files: a bar detailed on the drawing is missing
    from the report. It is measured on the bars, not on the shape of the text that carries them - the drawing may
    print a callout where the report prints a table row and a sentence, and both are the same bar.

    Two measurements:
      diameter    every diameter the drawing states has to be stated by the report. A diameter that is in no report
                  at all is the failure this check exists for.
      count       where both sides print a bar schedule, the counts for a diameter have to agree: two files of one
                  design that schedule different numbers of the same bar disagree, and that is the sharper claim.
    A side with no readable schedule gets no count comparison, and says so instead of passing quietly: a bar whose
    diameter matches and whose count does not was then not checked, and the reader has to know that.
    """
    problems, notes = [], []
    dxf_diameters, dxf_rows = bars_on_drawing(dxf_text)
    pdf_diameters, pdf_rows = bars_on_report(pdf_text)

    for diameter in sorted(dxf_diameters - pdf_diameters):
        problems.append("the drawing states a bar of diameter %d and the report states no bar of that diameter - the "
                        "bar is missing from the report" % diameter)

    if dxf_rows and pdf_rows:
        dxf_counts, pdf_counts = counts_by_diameter(dxf_rows), counts_by_diameter(pdf_rows)
        shared = sorted(set(dxf_counts) & set(pdf_counts))
        if not shared:
            notes.append("counts not compared: the two schedules have no diameter in common, so no count was checked")
        for diameter in shared:
            if dxf_counts[diameter] != pdf_counts[diameter]:
                problems.append("diameter %d: the drawing schedules %s bar(s) and the report schedules %s - the two "
                                "files disagree about how many bars of it the element has"
                                % (diameter, sorted(dxf_counts[diameter]), sorted(pdf_counts[diameter])))
    else:
        missing = []
        if not dxf_rows:
            missing.append("the drawing")
        if not pdf_rows:
            missing.append("the report")
        notes.append("counts not compared: %s has no readable bar schedule, so a bar whose diameter matches and "
                     "whose count does not was not checked" % " and ".join(missing))
    return problems, notes, len(dxf_diameters), len(pdf_diameters)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("files", nargs="+", help="PDF, DXF or pdftotext output")
    ap.add_argument("--dxf", help="the drawing exported beside the PDF: every callout it prints as its own text must appear in the PDF")
    ap.add_argument("--require-callouts", type=int, default=1,
                    help="how many callouts must parse before the run counts as a check (default 1); a sheet whose bars are a schedule table satisfies this by its table instead")
    ap.add_argument("--require-schedule", type=int, default=0, metavar="ROWS",
                    help="how many bar-schedule rows must be read; 0 (the default) means the sheet is not read as a table")
    args = ap.parse_args()

    problems, seen, callouts, schedule = [], 0, 0, 0
    pdf_texts = []
    for path in args.files:
        text = read(path)
        if text is None:
            return 2
        if not text.strip():
            print("nothing to read in %s" % path)
            return 2
        seen += 1
        p, c, r = check(text, path, args.require_callouts, args.require_schedule)
        problems += p
        callouts += c
        schedule += r
        pdf_texts.append(text)

    cross_compared = None
    if args.dxf:
        dxf_text = read(args.dxf)
        if dxf_text is None or not pdf_texts:
            print("nothing to cross-check: a PDF and a DXF are both required")
            return 2
        for pdf_text in pdf_texts:
            p, notes, dxf_bars, pdf_bars = cross_check(pdf_text, dxf_text)
            problems += p
            for note in notes:
                print(note)
            cross_compared = (dxf_bars, pdf_bars)

    print("files=%d callouts=%d schedule_rows=%d problems=%d" % (seen, callouts, schedule, len(problems)))
    if cross_compared is not None:
        dxf_bars, pdf_bars = cross_compared
        print("dxf bar diameters=%d pdf bar diameters=%d" % (dxf_bars, pdf_bars))
    for p in problems:
        print("  " + p)
    if problems:
        return 4
    if cross_compared is not None and cross_compared[0] == 0:
        # The drawing states no bar in any of the four shapes, so the cross half compared nothing. That is not a
        # clean cross-check, and it is not a failure of the page either: say which it is.
        print("nothing to cross-check: the drawing states no bar in a callout, a mark, a schedule cell or a sentence")
        return 3
    return 0


if __name__ == "__main__":
    sys.exit(main())
