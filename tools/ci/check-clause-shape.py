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

The count of callouts found is printed with the verdict, and a run that finds none is a
failure rather than a pass: a check over an empty set measured nothing.

Exit: 0 clean, 4 problems found, 2 nothing to read.
"""
import argparse
import re
import subprocess
import sys

EMPTY_PARENS = re.compile(r"\b\d+(?:-\d+)+(?:-\d+)*\s*\(\s*\)")
ARABIC_ITEM = re.compile(r"\(\s*[\u0600-\u06FF]\s*\)")
CALLOUT = re.compile(r"\b\d{1,3}\s*(?:Ø|Φ|φ|⌀|%%[cC])\s*\d{1,2}\b")
DXF_CALLOUT = re.compile(r"\b(\d{1,3})%%[cC](\d{1,2})\b")
PDF_CALLOUT = re.compile(r"\b(\d{1,3})\s*[ØΦφ⌀]\s*(\d{1,2})\b")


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


def check(text, label, require_callouts):
    problems = []
    lines = text.splitlines()
    for line in lines:
        if EMPTY_PARENS.search(line):
            problems.append("%s: a clause label has empty parentheses: %r" % (label, line.strip()[:110]))
        if ARABIC_ITEM.search(line) and len(re.findall(r"[A-Za-z]", line)) >= 10:
            problems.append("%s: an Arabic item letter is left in English text: %r" % (label, line.strip()[:110]))
    callouts = CALLOUT.findall(text)
    if len(callouts) < require_callouts:
        problems.append("%s: %d callout(s) parsed as count, diameter, bar size; %d required - a check over an empty set is not a check"
                        % (label, len(callouts), require_callouts))
    return problems, len(callouts)


def cross_check(pdf_text, dxf_text):
    """Every diameter the DXF prints must appear in the PDF.

    The two files carry the same callouts in different encodings - %%c in the DXF, the glyph in
    the PDF - so a callout that lost its diameter in the PDF is a pair that is in one file and
    not the other. This is the precise form of "the callout parses": it names the bar that went
    missing instead of guessing at a line's shape.
    """
    problems = []
    for count, size in sorted(set(DXF_CALLOUT.findall(dxf_text))):
        if not re.search(r"\b%s\s*[ØΦφ⌀]\s*%s\b" % (count, size), pdf_text):
            problems.append("the DXF prints %s bars of diameter %s and the PDF has no such callout - the diameter sign was lost between the two files" % (count, size))
    return problems


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("files", nargs="+", help="PDF, DXF or pdftotext output")
    ap.add_argument("--dxf", help="the drawing exported beside the PDF: every diameter it prints must appear in the PDF")
    ap.add_argument("--require-callouts", type=int, default=1,
                    help="how many callouts must parse before the run counts as a check (default 1)")
    args = ap.parse_args()

    problems, seen, callouts = [], 0, 0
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

    if args.dxf:
        pdfs = [read(f) for f in args.files]
        dxf_text = read(args.dxf)
        if dxf_text is None or not pdfs or any(p is None for p in pdfs):
            print("nothing to cross-check: a PDF and a DXF are both required")
            return 2
        for pdf_text in pdfs:
            problems += cross_check(pdf_text, dxf_text)

    print("files=%d callouts=%d problems=%d" % (seen, callouts, len(problems)))
    for p in problems:
        print("  " + p)
    return 4 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
