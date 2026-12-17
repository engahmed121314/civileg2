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


def read(path):
    if path.lower().endswith(".pdf"):
        try:
            return subprocess.run(["pdftotext", "-layout", path, "-"],
                                  capture_output=True, text=True, check=True).stdout
        except Exception as exc:  # noqa: BLE001 - the message is the finding
            print("could not read %s: %s" % (path, exc))
            return None
    with open(path, encoding="utf-8", errors="replace") as fh:
        return fh.read()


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
    tail = stripped.lstrip("([{,'\";:.-\u2013\u2014")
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
    """
    lines = text.splitlines()
    values = []
    for index in range(len(lines) - 1):
        if lines[index].strip() == "1":
            values.append(lines[index + 1])
    return values


def dxf_callouts(text):
    """Callouts the DXF prints, one text entity at a time."""
    found = []
    for value in dxf_text_entities(text):
        found.extend(callouts_in(value))
    return found


def check(text, label, require_callouts):
    problems = []
    callouts = []
    for line in text.splitlines():
        if EMPTY_PARENS.search(line):
            problems.append("%s: a clause label has empty parentheses: %r" % (label, line.strip()[:110]))
        if ARABIC_ITEM.search(line) and len(re.findall(r"[A-Za-z]", line)) >= 10:
            problems.append("%s: an Arabic item letter is left in English text: %r" % (label, line.strip()[:110]))
        callouts.extend(callouts_in(line))
    if len(callouts) < require_callouts:
        problems.append("%s: %d callout(s) parsed as count, diameter, bar size; %d required - a check over an empty set is not a check"
                        % (label, len(callouts), require_callouts))
    return problems, len(callouts)


def cross_check(pdf_text, dxf_text):
    """Every callout the DXF prints as its own text must appear as a callout in the PDF.

    The two files carry the same callouts in different encodings - %%c in the DXF, the glyph in
    the PDF - so a callout that lost its diameter in the PDF is a pair that is in one file and
    not the other. This is the precise form of "the callout parses": it names the bar that went
    missing instead of guessing at a line's shape.

    A callout the DXF prints only inside a sentence is not compared: it is prose, and the PDF is
    not obliged to repeat another file's prose.

    The comparison is on the bar size, not on the (count, size) pair. A drawing states the total
    number of bars for the member and a report may state the same steel as a count per metre: the
    stair sheet draws "MAIN 31%%c12, SPACING 125 mm" and reports "Main reinforcement: 8 \u00D812 @
    125 mm", which is the same bar at the same spacing counted two ways. Requiring the same count
    reported that difference of units as a lost diameter sign, which is a claim the two files do
    not support.

    A callout the PDF prints in a shape this reader cannot parse is reported as unparsed, in the
    PDF's own words, and not as a callout missing from the other file.
    """
    problems = []
    printed = dxf_callouts(dxf_text)
    in_pdf = []
    unparsed = []
    for line in pdf_text.splitlines():
        found = callouts_in(line)
        in_pdf.extend(found)
        if "@" in line and not found:
            unparsed.append(line.strip()[:110])
    pdf_sizes = set(size for _, size in in_pdf)
    for count, size in sorted(set(printed)):
        if size in pdf_sizes:
            continue
        problems.append("the DXF prints %s bars of diameter %s and the PDF prints no callout of that bar size - the diameter sign was lost between the two files" % (count, size))
    for line in unparsed:
        problems.append("the PDF prints text with '@' that this reader cannot parse as a callout, so it is reported as unparsed and not compared with the drawing: %r" % line)
    return problems, len(set(printed)), len(set(in_pdf))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("files", nargs="+", help="PDF, DXF or pdftotext output")
    ap.add_argument("--dxf", help="the drawing exported beside the PDF: every callout it prints as its own text must appear in the PDF")
    ap.add_argument("--require-callouts", type=int, default=1,
                    help="how many callouts must parse before the run counts as a check (default 1)")
    args = ap.parse_args()

    problems, seen, callouts = [], 0, 0
    pdf_texts = []
    for path in args.files:
        text = read(path)
        if text is None:
            return 2
        if not text.strip():
            print("nothing to read in %s" % path)
            return 2
        seen += 1
        p, c = check(text, path, args.require_callouts)
        problems += p
        callouts += c
        pdf_texts.append(text)

    cross_compared = None
    if args.dxf:
        dxf_text = read(args.dxf)
        if dxf_text is None or not pdf_texts:
            print("nothing to cross-check: a PDF and a DXF are both required")
            return 2
        for pdf_text in pdf_texts:
            p, printed, in_pdf = cross_check(pdf_text, dxf_text)
            problems += p
            cross_compared = (printed, in_pdf)

    print("files=%d callouts=%d problems=%d" % (seen, callouts, len(problems)))
    if cross_compared is not None:
        printed, in_pdf = cross_compared
        print("dxf callouts=%d pdf callouts=%d" % (printed, in_pdf))
    for p in problems:
        print("  " + p)
    if problems:
        return 4
    if cross_compared is not None and cross_compared[0] == 0:
        # Nothing the DXF prints is a callout, so the cross half compared nothing. That is not a
        # clean cross-check, and it is not a failure of the page either: say which it is.
        print("nothing to cross-check: the DXF prints no callout as its own text entity")
        return 3
    return 0


if __name__ == "__main__":
    sys.exit(main())
