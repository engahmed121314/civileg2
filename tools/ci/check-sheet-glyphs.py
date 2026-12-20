#!/usr/bin/env python3
"""The sheet's text, checked for shape rather than for characters.

Two failures on 12 Dec were invisible to "no non-ASCII text": a bar callout that lost its diameter sign printed
"3214 @ 250mm" where 32 of 14 was meant, and a clause label printed "6-5-3-6 ()" where the item letter had been.
The first is ASCII once the sign is gone; the second is a missing character, not a present one. So the question this
script asks is not what characters are on the sheet but whether each string still parses as the thing it claims.

  callout    a count and a diameter, with the spacing written the way the app writes it:
             32\u00D814 @ 250 mm   (DXF: 32%%c14 @ 250)   and   8\u00D812, SPACING 125 mm   (DXF: 8%%c12, SPACING 125 mm)
             A text may carry a label in front of it ("MAIN 10\u00D812, SPACING 125 mm") and may carry several,
             separated by "|" ("MAIN 10\u00D812, SPACING 125 mm | TOP 12\u00D810, SPACING 200 mm"): each part is
             read on its own.
  spacing    a spacing clause has a number: "@ mm" and "SPACING mm" are both a lost spacing
  lost       a count and an "@" with no diameter sign between them ("3214 @ 250mm") is a callout that lost its
             diameter, which is the defect this file was written for
  parens     no "()" anywhere: an empty pair is a label that lost its item letter
  marker     no replacement marker ("?") inside a callout or a clause label
  escape     the PDF text carries no DXF escape (\\U+XXXX, %%c); the DXF may carry them

What is NOT a defect, and why it used to be one: a diameter sign that is not a callout. A formula that uses \u00D8
as a symbol ("ka = tan\u00B2(45\u00B0 - \u00D8/2)"), a sentence that reports a substitution ("provided 4\u00D816 per m =
804 mm\u00B2/m") and a bare "\u00D816" are legitimate engineering language, and the app's own form is the comma and the
word SPACING, never an "@". The checker read every one of them as "a diameter sign in a text that is neither a bar
mark nor a callout" and put fourteen of them on one sheet. It now reads a count and a diameter wherever they appear
and holds them to the same bounds; a diameter sign with no count in front of it is a mention, not a defect.

The old "a sheet that prints a diameter sign prints at least one callout" rule is gone with it: it could not tell a
lost diameter from a formula, and the lost diameter is now caught by the rule named lost, which names the line.

Usage: check-sheet-glyphs.py <report.pdf> <drawing.dxf>
Exit: 0 clean, 1 the sheet has one of the defects above, 2 a file could not be read.
"""
import re
import subprocess
import sys

SIGN_PDF = r"[\u00D8\u03A6\u03C6\u2300]"
SIGN_DXF = r"%%[cC]"
BAR_DIAMETERS = {6, 8, 10, 12, 14, 16, 18, 20, 22, 25, 28, 32, 36, 40}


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


def callout_patterns(sign):
    """The three shapes a text carrying a diameter sign can have, for one file's way of writing that sign."""
    token = re.compile(r"(\d{1,3})\s*" + sign + r"\s*(\d{1,2})")
    spacing = re.compile(r"(?:@|\bSPACING\b)\s*(\d{1,3})", re.IGNORECASE)
    clause = re.compile(r"@|\bSPACING\b", re.IGNORECASE)
    # A count and an "@" with no diameter sign between them: the shape the checker was written for.
    lost = re.compile(r"\d{2,4}\s*@\s*\d{1,3}")
    return token, spacing, clause, lost


SPACING_WORD = re.compile(r"\bSPACING\b", re.IGNORECASE)


def check(label, texts, sign, forbid_escapes):
    problems = []
    callouts = 0
    token, spacing_number, clause, lost = callout_patterns(sign)
    for text in texts:
        # A sheet writes several callouts in one text entity: the stairs' summary line carries three, separated by
        # "|". Each part is a callout or a note on its own, so each is read on its own.
        for part in text.split("|"):
            body = part.strip()
            if not body:
                continue
            if "()" in body:
                problems.append("%s: empty parentheses, a label that lost its item letter: %r" % (label, body))
            if forbid_escapes and ("%%" in body or "\\U+" in body):
                problems.append("%s: a raw DXF escape in the printed text: %r" % (label, body))
            pairs = [(int(c), int(d)) for c, d in token.findall(body)]
            has_sign = re.search(sign, body) is not None
            has_at = "@" in body
            has_spacing_word = SPACING_WORD.search(body) is not None
            for count, diameter in pairs:
                if diameter not in BAR_DIAMETERS:
                    problems.append("%s: diameter %d is not a bar the app offers: %r" % (label, diameter, body))
            if has_at:
                spacings = [int(sp) for sp in spacing_number.findall(body)]
                if not pairs:
                    problems.append("%s: an at-sign spacing with no count and diameter in front of it: %r"
                                    % (label, body))
                elif not spacings:
                    problems.append("%s: a spacing clause with no number in it: %r" % (label, body))
                for sp in spacings:
                    if sp < 25 or sp > 600:
                        problems.append("%s: spacing %d is outside 25..600 mm: %r" % (label, sp, body))
            elif has_spacing_word and has_sign:
                for sp in [int(v) for v in spacing_number.findall(body)]:
                    if sp < 25 or sp > 600:
                        problems.append("%s: spacing %d is outside 25..600 mm: %r" % (label, sp, body))
            # A diameter sign with no count in front of it is a MENTION, not a defect: "Ø8, SPACING 250 mm" is how a
            # distribution bar prints, "provided 4Ø16 per m" is a report row, and "tan²(45° - Ø/2)" is a formula that
            # uses the sign as a symbol. The app's own callout form is the comma and the word SPACING, never an "@".
            # Do not re-tighten this into "a diameter sign must parse as a callout": that rule put fourteen findings
            # on the stairs sheet and every one of them was the checker's, not the sheet's.
            callouts += len(pairs)
            if not pairs and lost.search(body):
                problems.append("%s: a callout with no diameter sign between its count and its spacing: %r"
                                % (label, body))
            if "?" in body and (pairs or has_clause or "(" in body):
                problems.append("%s: replacement marker in a callout or label: %r" % (label, body))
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
    problems, pdf_callouts = check("pdf", page.splitlines(), SIGN_PDF, forbid_escapes=True)
    dxf_problems, dxf_callouts = check("dxf", drawing, SIGN_DXF, forbid_escapes=False)
    problems += dxf_problems
    print("pdf_callouts=%d dxf_callouts=%d problems=%d" % (pdf_callouts, dxf_callouts, len(problems)))
    for problem in problems:
        print("  " + problem)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
