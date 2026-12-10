#!/usr/bin/env python3
"""Guard: a string that carries the verdict may not sit inside a collapsed disclosure.

Ahmed's test, 9 Dec 23:16: would a reader who never opens this mark read the result
wrong? If yes, the string stays on the sheet - as one visible line, with the detail behind
the mark. A disclosure is only a detail while what it hides is the why - the derivation,
the basis, the checking. The day
a warning that says the design fails, or the sentence that says the result is not
approved for construction, moves behind the arrow, the card stops being a detail and
becomes a hidden verdict, and nobody notices because the card still looks like a card.

So this is a rule about position, not about vocabulary. A resource whose NAME marks it as
the verdict may not be referenced inside a collapsed region:

  * the content lambda of CollapsibleCard(...) { ... }
  * the content lambda of AnimatedVisibility(...) { ... }, which is the row's mark
  * the true branch of a disclosure flag: if (expanded), if (open), if (isExpanded), ...
  * a local lambda named *note* - the composable a row's mark renders

The verdict names are the ones that say how the result reads: *_preliminary*,
*not_acceptance*, *not_approved*, *approval*, *_unsafe*/*unsafe_*, *verdict*. A failed
export toast (pdf_failed, boq_export_failed) is not a design verdict and is not matched.

What it catches, and what it does not:
  caught  the sentence moved into the closed notes card (this is the specimen's defect,
          and the test case in test_no_verdict_behind_disclosure_case.py is that file)
  caught  a verdict string placed in a CollapsibleCard or under an expanded flag
  NOT caught  a verdict string held in an engine field and rendered by a shared component
          the page does not name, and a string whose name says nothing about what it is.
  A green run means no verdict string the app names is positioned behind a disclosure. It
  is not proof that every hidden string is a detail.
"""
import re
import sys
from pathlib import Path

ROOTS = ["app/src/main/java"]
SKIP_DIRS = {"build", ".gradle", ".git"}

VERDICT = re.compile(
    r"(?:_preliminary|preliminary_|_not_acceptance|_not_approved|_approval|approval_"
    r"|_unsafe|unsafe_|_verdict|verdict_)"
)
REF = re.compile(r"R\.string\.([A-Za-z0-9_]+)")

DISCLOSURE_CALLS = ("CollapsibleCard(", "AnimatedVisibility(")
FLAG_IF = re.compile(
    r"\bif\s*\(\s*(expanded|open|isExpanded|expandedState|showNotes|notesOpen|showFormulas"
    r"|formulasOpen|detailsOpen)\s*\)"
)
NOTE_LAMBDA = re.compile(r"\b([A-Za-z_][A-Za-z0-9_]*[Nn]ote[A-Za-z0-9_]*)\s*(?::\s*@Composable\s*\(\s*\)\s*->\s*Unit)?\s*=\s*\{")
INLINE_NOTE = re.compile(r"\bnote\s*=\s*\{")

PAIRS = {"{": "}", "(": ")", "[": "]"}


def masked(text):
    """Same length as text, with comments and string/char literals blanked to spaces.

    Newlines are kept, so an offset in the mask is an offset in the source and a brace
    inside a sentence can never move a region boundary.
    """
    out = list(text)
    i, n = 0, len(text)
    while i < n:
        c = text[i]
        if c == "/" and i + 1 < n and text[i + 1] == "/":
            while i < n and text[i] != "\n":
                out[i] = " "
                i += 1
            continue
        if c == "/" and i + 1 < n and text[i + 1] == "*":
            depth = 0
            while i < n:
                if text[i:i + 2] == "/*":
                    depth += 1
                    out[i] = out[i + 1] = " "
                    i += 2
                    continue
                if text[i:i + 2] == "*/":
                    depth -= 1
                    out[i] = out[i + 1] = " "
                    i += 2
                    if depth == 0:
                        break
                    continue
                if text[i] != "\n":
                    out[i] = " "
                i += 1
            continue
        if text[i:i + 3] == '"""':
            out[i] = out[i + 1] = out[i + 2] = " "
            i += 3
            while i < n:
                if text[i:i + 3] == '"""':
                    out[i] = out[i + 1] = out[i + 2] = " "
                    i += 3
                    break
                if text[i] != "\n":
                    out[i] = " "
                i += 1
            continue
        if c in "\"'":
            quote = c
            out[i] = " "
            i += 1
            while i < n:
                if text[i] == "\\":
                    out[i] = " "
                    if i + 1 < n:
                        out[i + 1] = " "
                    i += 2
                    continue
                if text[i] == quote:
                    out[i] = " "
                    i += 1
                    break
                if text[i] != "\n":
                    out[i] = " "
                i += 1
            continue
        i += 1
    return "".join(out)


def match_close(mask, start):
    """Index of the bracket that closes the one at start, or -1."""
    opener = mask[start]
    closer = PAIRS[opener]
    depth = 0
    for i in range(start, len(mask)):
        if mask[i] == opener:
            depth += 1
        elif mask[i] == closer:
            depth -= 1
            if depth == 0:
                return i
    return -1


def region_from_brace(mask, brace):
    end = match_close(mask, brace)
    return (brace, end) if end != -1 else None


def collapsed_regions(mask):
    """Every (start, end) span whose content the reader only sees after opening something."""
    regions = []
    for call in DISCLOSURE_CALLS:
        for m in re.finditer(re.escape(call), mask):
            paren = m.end() - 1
            close = match_close(mask, paren)
            if close == -1:
                continue
            j = close + 1
            while j < len(mask) and mask[j] in " \t\r\n":
                j += 1
            if j < len(mask) and mask[j] == "{":
                span = region_from_brace(mask, j)
                if span:
                    regions.append(span)
    for m in FLAG_IF.finditer(mask):
        brace = mask.find("{", m.end())
        if brace == -1:
            continue
        between = mask[m.end():brace]
        if between.strip():
            continue
        span = region_from_brace(mask, brace)
        if span:
            regions.append(span)
    for pattern in (NOTE_LAMBDA, INLINE_NOTE):
        for m in pattern.finditer(mask):
            brace = m.end() - 1
            span = region_from_brace(mask, brace)
            if span:
                regions.append(span)
    return regions


def kotlin_files():
    for root in ROOTS:
        base = Path(root)
        if not base.exists():
            continue
        for path in base.rglob("*.kt"):
            if any(part in SKIP_DIRS for part in path.parts):
                continue
            yield path


def main():
    problems = []
    scanned = 0
    for path in kotlin_files():
        scanned += 1
        text = path.read_text(encoding="utf-8", errors="replace")
        mask = masked(text)
        regions = collapsed_regions(mask)
        if not regions:
            continue
        for ref in REF.finditer(mask):
            name = ref.group(1)
            if not VERDICT.search(name):
                continue
            offset = ref.start()
            for start, end in regions:
                if start <= offset <= end:
                    line = text.count("\n", 0, offset) + 1
                    problems.append(
                        f"{path}:{line}: {name} is a verdict string rendered behind a disclosure; "
                        f"a reader who never opens the mark reads the result wrong - keep it on the sheet"
                    )
                    break

    if problems:
        print("A string that carries the verdict is hidden behind a disclosure:")
        for problem in problems:
            print("  " + problem)
        print(f"\n{len(problems)} problem(s) in {scanned} file(s).")
        return 1

    print(f"OK: {scanned} file(s), no verdict string sits behind a disclosure.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
