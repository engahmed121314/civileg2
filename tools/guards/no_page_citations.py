#!/usr/bin/env python3
"""Guard: no page numbers from reference documents in the app or the code.

Ahmed's rule (Dec 2): no reference author names, no book titles and no page
numbers anywhere in the app or inside the code. Clause numbers, equation
numbers and table numbers stay - they are how a check is traced to its source.

The shapes a page citation takes in this repo:

    (printed p.3-5)      printed pp.6-61/6-62      p.16.1-26
    PDF page 79          footer 5-3               printed page 4-23
    printed 4-19         printed 4-43 to 4-47      PDF p.4-6
    صفحة 4-10            صفحة 3-3               p.169

The last shape is a bare "p." followed by digits. It was outside the guard
until Dec 7, and ten files were carrying eighteen of them - the guard was
teaching the safe phrasings rather than the rule. A bare "p." with a letter
after it (p.depth, p.weight) is a variable, not a citation, so the pattern
needs digits; and a dotted or ranged number is left to the pattern below, so
this one stops at a single number.

The patterns are case-insensitive. They were case-sensitive, and lines were outside
the guard because of a capital letter alone: "Printed page 4-58" (three lines in
SlabBarDetailingTest), "Printed 6-61" (ECPTankFixAuditCTest) and the "P. 6-80" /
"P. 6-84" note string in InclinedColumnElevation.

Four families were outside the guard until Dec 8, and the baseline was
measuring a fraction of what it claimed: the Arabic word for "printed" (only
the Arabic word for "page" was matched, so every «مطبوع ص.169» and
«مطبوع ٤-٥٠ إلى ٤-٥٣» was invisible), the Arabic abbreviation «ص.» / «ص», the
bare "printed <page>" form that the lanes write far more often than
"printed page <page>", and "page" with words in between ("as printed on page
6-46"). The count went from 200 lines to 265 when they were closed. That is
the honest count of a blind guard, not a dirtier repo: nothing was burned down
in the same commit, because a baseline burned against a blind guard is a
number that means nothing.

Known pre-existing citations live in page_citations_baseline.json as a count
per file, and that baseline is a CEILING, not an equality:

  - a citation in a file with no baseline entry, or a file whose count rose,
    FAILS, and is named;
  - a file whose count fell, or whose citations are all gone, PASSES. Nothing
    has to be edited for a burn-down to land.

The old rule failed a fall as well, so every lane that removed one page number
had to rewrite this same 73-file baseline, and two lanes doing it at once
collided. Ratcheting is deliberate, never automatic: --write-baseline (also
spelled --ratchet) rewrites the count as it stands now, and until it is run the
guard keeps allowing the old ceiling - the safe direction, since growth still
fails.

Two boundaries are deliberate and pinned by the case test, because each was
measured before it was drawn: a bare "page 42" is not read as a citation (the
three lines that shape adds are a PDF layout comment, a page-layout note and a
load description), and a bare Latin "p 42" is not either (356 lines, all
variables and loads). The locator forms a note actually writes - "see page 42",
"page 42 of" - are read.
"""
import json
import re
import sys
from pathlib import Path

# Every source tree the app is built from, not just the two that were scanned first. The rule is no page
# numbers in the app or the code, and app/src/androidTest, app/src/play, app/src/free, app/src/debug and
# core/calculations/src/test sat outside the scan: a citation written in any of them was invisible, which is
# the one thing a guard must not be. Widened to the trees themselves so a new source set is covered when it
# is added, rather than when someone remembers this list.
ROOTS = ["app/src", "core"]
EXTS = {".kt", ".xml", ".java"}
BASELINE = Path("tools/guards/page_citations_baseline.json")

# Set by --root: the tree to read, and the base its file keys are relative to. Without it the guard reads the
# repository it lives in and keys its findings the way the checked-in baseline is keyed, which is what CI runs;
# with it the guard is a program that can be pointed at a fixture, which is the only way its own rules can be
# exercised - an import-only case test proves the matcher and never the program CI starts.
ROOT_BASE = None

PATTERNS = [
    re.compile(r"printed\s+pp?\.\s*\d"),
    re.compile(r"PDF\s+page\s+\d"),
    re.compile(r"footer\s+\d+[-\u2013]\d+"),
    re.compile(r"(?<![\w.])pp?\.\s*\d+(?:\.\d+)*-\d+"),
    re.compile(r"(?<![\w.])p\.\s?\d{1,3}(?![\d-])"),
    # The same locator in the shapes the lanes actually write. Each of these
    # requires a page shape, not merely the word "printed" before a number:
    # the naive "printed <digits>" rule also matches the English verb ("they
    # printed 0.00 / 0.00", "printed 13T16", "printed 60 db", a test named
    # "takes the printed 0_65") and would fail the build on prose.
    re.compile(r"printed\s+page\s*\d"),
    # A page reference after the printed word is a bare integer range. A clause reference is not:
    # ECP writes "printed 6-24b" for clause 6-24 item b, and "printed 6-2-1-1-1" for a clause five
    # groups deep, and the pattern below used to take the leading pair of each for a page - so two
    # correctly cited test names failed CI as if they carried page numbers.
    #   catches   printed 4-19   printed 129-131   printed 4-27/4-28
    #   leaves    printed 6-24b  printed 6-2-1-1-1  printed 18.7.5.4-1
    # The rule: a letter or a further dash group directly after the second number makes it a clause.
    re.compile(r"printed\s+\d{1,3}[-\u2013]\d{1,3}(?![\w\u2013\-])"),
    re.compile(r"\u0635\u0641\u062d\u0629\s*\d+[-\u2013]\d+"),
    re.compile(r"PDF\s+p(?:age|p)?\.?\s*\d"),
    # ── Dec 8: the families above were blind to ───────────────────────────
    # The Arabic word for "printed". The number has to follow the word (with
    # ص / صفحة / رقم الصفحة allowed in between), so the prose «كما هو مطبوع
    # يذكر 22.6.4.2» and «الحد المطبوع» stay out.
    # ── Dec 17: a bar size is not a page number ──────────────────────────────
    # «الحد المطبوع 5Ø8 مم/م» - "the printed limit 5Ø8 mm/m" - puts a number after
    # the printed word, and this pattern read it as a page citation. The English side
    # already refuses that shape ("printed 5Ø8" is excluded by the letter after the
    # digits); the Arabic side had no such guard, so every Arabic note that states "the
    # printed limit <bars>" would have to be reworded to satisfy the guard. The note is
    # right and the pattern was wrong, so the pattern is what changed.
    #
    # The printed word counts as a citation only when a page shape follows it: the word
    # for page and a number (always a citation), or a bare number that is not a bar size -
    # not a count-then-diameter token such as 5Ø8, 5D8 or 3Φ16.
    re.compile("\u0645\u0637\u0628\u0648\u0639\\s*(?:(?:\u0635\\.?|\u0635\u0641\u062d\u0629|\u0631\u0642\u0645\\s+\u0627\u0644\u0635\u0641\u062d\u0629)\\s*\\d|\\d(?!\\s*[D\u00d8\u00f8\u03a6\u03c6\u2300]\\s*\\d))"),
    # The Arabic abbreviation for a page, «ص.» or «ص» with or without the dot.
    # The lookbehind keeps it out of the middle of a word.
    re.compile("(?<![\\w.])\u0635\\.?\\s*\\d"),
    # صفحة with a single number, not only the ranged form below.
    re.compile("\u0635\u0641\u062d\u0629\\s*\\d"),
    # The bare "printed <page>" form. It needs a page-shaped number, so the
    # English verb stays out: "they printed 0.00 / 0.00" (decimal),
    # "printed 13T16" (letter), "the printed 0_65" (underscore), "printed 200
    # percent" and "the sheet printed 60 db" (unit), and "the printed 2018
    # text" (four digits cannot be a page number).
    #
    # Dec 22: the verb is a verb because it has a SUBJECT, and that is the only thing that separates it from the
    # citation. "the drawing printed 19 and 28 and the engine stored 18 and 28" was read as a citation of page 19,
    # because this pattern asked nothing of what came before the word. A citation's printed word follows
    # punctuation or a code token - "(printed 8)", "Table 20.6.1.3.1, printed 165", "Eq.[4-29] printed 4-19",
    # "verified, printed 4-6" - while the verb follows its subject: "the drawing printed", "it printed", "which
    # printed", "would have printed", "a callout that printed 105". A letter in front of the space before the word
    # is what tells them apart, and it costs nothing: measured over the tree, no line that this guard reads today
    # stops being read.
    #
    # Two smaller rules ride on the same line, both measured on the tree first:
    #   - a number that continues into a list ("19 and 28") is a pair of quantities, not one locator. No line in
    #     the tree writes a page list that way (a page list is "4-25, 4-27, 4-28", which the chapter-page pattern
    #     reads), so this takes nothing out of the corpus.
    #   - a sentence period after the number is not the start of a dotted clause number: "printed 165." is a page
    #     and "printed 8.3.1.1" is a clause. The old rule refused any dot after the digits, which kept the clause out
    #     and kept two real page citations out with it. Allowing the dot only when a digit does not follow sees both
    #     of them - SBCBeam "Table 20.6.1.3.1, printed 165." and ACIStaircaseTest "Table 24.4.3.2, printed 636." -
    #     and both are recorded in the baseline in this commit, because they are pre-existing citations that this
    #     pattern could not see, not new ones.
    #
    # Dec 24: the verb test was "the two characters before the word are a letter and a space", which is the same
    # thing as "the subject ended in a letter" - and a subject that is a call or an expression never does. Three
    # lines in InclinedColumnDetailing.kt and its test reported arithmetic ("ceil(6.2) printed 7", "floor(450/75) + 1
    # printed 7", "ceil(465/75) printed 7"), the two characters before the word were ") " and "1 ", and the guard
    # read each 7 as a page number and failed a PR on it. A checker that invents a finding is worse than one that
    # misses one, so the subject test now covers what a subject can end in: a letter, a digit, a closing bracket, a
    # quote or a backtick. Measured over the three trees before and after: 189 lines both times, so nothing that was
    # caught stops being caught. The price is stated in the case test: a genuine citation whose "printed" follows a
    # digit, a bracket, a quote or a backtick would be missed, and no line in the tree writes one.
    # Dec 27: and it must not take the first number of a range or of a clause. "printed 4-19" belongs to the
    # range pattern below, and "printed 6-2-1-1-1" is a clause five groups deep rather than a page - this rule
    # matched the "4" and the "6" of both and called each a page.
    re.compile(r"(?i)(?<![A-Za-z0-9)\]`'\"][ \t])printed\s+\d{1,3}(?!\d)(?![_A-Za-z])(?!\.\d)(?![\-\u2013]\d)"
               r"(?!\s*(?:percent|%|db|dB|mm|cm|MPa|kN|kg))(?!(?:\s+(?:and|or|&)\s*\d))"),
    # ── Dec 22: the PDF's own page number, with no page word in front of it ──
    # The two PDF patterns above both want a page word after "PDF" ("PDF page 79", "PDF p.4-6"), so a note that
    # names the number straight after the file - "(PDF 246)", "PDF 107, 108" - was invisible. Measured over the
    # three trees: three lines carry it, two of them already counted by the printed-page patterns on the same line
    # (ECPAdvancedColumn "printed pp.4-27, 4-28; PDF 107, 108", ECPColumnDetailingTest "printed p.6-55 (PDF 246)")
    # and one not counted at all (ColumnTieRules "(PDF 246)"). So this adds one line, and that file is the one
    # baseline entry this commit records.
    # A version is dotted and a page is not, so the number must not run into a decimal: "PDF 1.7" is a format
    # version, "PDF 107" is a page.
    re.compile(r"(?i)\bPDF\s+\d{1,3}(?!\.\d)"),
    # A dotted page number in a range: printed 16.1-18.
    # One dot group, not many: "printed 16.1-18" is a page, "printed 18.7.5.4-1" is a clause with a dash after
    # it, and the star that used to sit there let the second be read as the first.
    re.compile(r"(?i)printed\s+\d{1,3}\.\d{1,3}[-\u2013]\d{1,3}(?![\w\u2013\-])"),
    # "page" with words in between: "as printed on page 6-46". A chapter-page
    # range after the word is a citation; a bare "page 1" is a PDF layout
    # comment ("=== Page 1: Frame Geometry ==="), so it stays out.
    re.compile(r"(?i)\bpage\s+\d{1,3}[-\u2013]\d{1,3}\b"),
    # ── Dec 10: the Arabic word order that puts the page word first ──
    # "الصفحة المطبوعة 123" and "صفحة مطبوعة 123" put the page word before the printed word, so the
    # مطبوع pattern above (which wants the printed word immediately before the
    # number) never saw them. Three of them were written into ECPSeismic.kt by an agent
    # that this guard had just failed in English, which is the proof the pattern was
    # the problem. Arabic-Indic digits included; "وهذه الصفحة" (this page, the app page)
    # stays out because the printed word does not follow it.
    re.compile("(?:\u0627\u0644)?\u0635\u0641\u062d\u0629\\s*(?:\u0627\u0644)?\u0645\u0637\u0628\u0648\u0639\u0629\\s*[\\d\u0660-\u0669]"),
    # ── Dec 16: the plural ──
    # "printed pages 4-18" put an s between the word and the number, so the
    # "printed page <digit>" pattern above never saw it. One letter was the whole
    # gap, so the fix is the plural and nothing wider. A wider version was tried
    # on 11 December - any page-shaped number a few words after the printed word -
    # and it flagged twelve lines in twelve files, every one a table number
    # ("one printed row of Table 4-1"), which the rule keeps. A guard that teaches
    # people to ignore it is worse than a narrow one.
    re.compile(r"printed\s+pages\s*[\d\u0660-\u0669]"),
    # ── Dec 17: the shapes below were outside the guard, measured before widening ──
    # A locator word in front of the page word - "see page 42", "on page 42",
    # "page 42 of the code". Measured over 340,638 lines: zero new lines, because
    # the repo writes this shape nowhere yet. That is why it was invisible, not
    # why it was safe: a note that says "see page 42" prints a page number and
    # this guard was green.
    #
    # A bare "page 42" stays out on purpose. Widening to it added three lines and
    # all three are false: "=== Page 1: Frame Geometry + Drawing ===", "left page
    # 2 mostly blank" and "beam page 15.0 dead and 10.0 live kN/m". The case test
    # pins that boundary so a later pass does not quietly widen into it.
    re.compile(r"\b(?:see|on|at|from|per|in)\s+(?:the\s+)?pages?\s+\d{1,3}\b"),
    re.compile(r"\bpages?\s+\d{1,3}\s+of\b"),
    # The plural before a chapter-page range: "pages 4-17 to 4-21". The pattern
    # above reads "page <n>-<n>", and one letter made the plural invisible - the
    # same one-letter gap the printed word had on Dec 16.
    re.compile(r"\bpages\s+\d{1,3}[-\u2013]\d{1,3}\b"),
    # "printed p 42" and "printed pp 42": the printed word, the abbreviation, no
    # dot. The dotted forms above require the dot, and "printed 42" requires the
    # number to follow the word directly, so the undotted abbreviation fell
    # between the two.
    re.compile(r"printed\s+pp?\s+\d{1,3}(?![\d._A-Za-z])"),
    # The same abbreviation with Arabic-Indic digits and no dot: "p \u0664\u0662".
    # A bare Latin "p <digits>" stays out: allowing the missing dot for Latin
    # digits added 356 lines, every one a variable ("p1", "Offset(p1.x, p1.y)")
    # or a load ("Case A: P 600, D 600"). The case test carries both.
    re.compile("(?<![\\w.])pp?\\s*[\\u0660-\\u0669]"),
]

# Case-insensitive, for every pattern above and any added later: a capital letter
# alone ("Printed page 4-58", "P. 6-80") must not take a citation out of the guard.
PATTERNS = [re.compile(p.pattern, p.flags | re.IGNORECASE) for p in PATTERNS]

# ── Dec 11: the invisible marks a citation was hiding behind ──────────────
# Bidi control characters separate nothing a reader sees, but they did
# separate a page number from this guard. The column page's three Arabic code
# notes carried «البند 6-4-7 (أ)، ص ‎6-55‎» — a left-to-right mark between «ص» and
# the number — so the «ص\s*\d» pattern never matched, the guard stayed green,
# and three printed page numbers shipped inside the app's own visible notes.
# Every line is stripped of these marks before it is matched, so each pattern
# above sees the same line the reader sees. Stripping cannot invent a citation:
# it only removes characters that occupy no width.
BIDI = re.compile("[\u061c\u200e\u200f\u202a-\u202e\u2066-\u2069\ufeff]")


def matches(line):
    """True when the line carries a page citation, bidi marks or not."""
    line = BIDI.sub("", line)
    return any(p.search(line) for p in PATTERNS)


SCANNED = 0  # source files read by the last cites(), so a scan that covers nothing is not read as a clean tree


# A citation is not always one line. A comment wraps, and a string is assembled from pieces:
#
#     // printed page
#     // 4-6
#     val s = "printed p." + "4-58"
#
# Both read as a page citation to a person and neither matched, because the scan read one physical line at a time.
# Measured before this: a green tree stayed at 167 lines in 69 files with all of the above added to it.
#
# The count does not move. A physical line that carries a citation still counts as it did, and a run of lines counts
# once MORE only when the joined text carries a citation that none of its own lines does. Joining two lines that each
# carry one would otherwise fold two citations into one and lower a ceiling by accident, which is the same defect as
# raising one. A comment run is joined only while the text so far does not end a sentence: a citation does not resume
# after a full stop.
SENTENCE_END = (".", ":", "!", "?")


def logical_runs(lines):
    """(first index, member indexes, joined text) for every comment run and '+' continuation in the file."""
    runs = []
    i = 0
    while i < len(lines):
        text = lines[i]
        stripped = text.strip()
        if stripped.startswith("//"):
            members = [i]
            acc = stripped[2:].strip()
            j = i + 1
            while j < len(lines) and lines[j].strip().startswith("//") and not acc.endswith(SENTENCE_END):
                acc = (acc + " " + lines[j].strip()[2:].strip()).strip()
                members.append(j)
                j += 1
            if len(members) > 1:
                # The seam: "ECP 203-" + "2025" is one printed string, so the quotes and the plus between the two
                # pieces go. Leaving them in reads two literals, and the year in the second one is not a citation.
                runs.append((i, members, re.sub(r'"\s*\+\s*"', '', acc)))
            i = j
            continue
        # Only a string concatenation, and only between lines that each carry a literal. Joining arbitrary code
        # lines produced 366 edition-year strings in 93 files the first time this was written: a code family on one
        # line and a year on the next are two unrelated facts, and a join that reads them as one is a false positive
        # machine. A literal on both sides of the plus is the shape a printed string is assembled in.
        if text.rstrip().endswith("+") and '"' in text and i + 1 < len(lines) and '"' in lines[i + 1]:
            members = [i]
            acc = text.rstrip()[:-1].rstrip()
            j = i + 1
            while j < len(lines) and '"' in lines[j]:
                nxt = lines[j].strip().lstrip("+").strip()
                # The seam across the line break: the first piece's closing quote and the next piece's opening
                # quote are one string, so they go and the two texts meet.
                if acc.rstrip().endswith('"') and nxt.startswith('"'):
                    acc = acc.rstrip()[:-1] + nxt[1:]
                else:
                    acc = acc.rstrip() + " " + nxt
                members.append(j)
                continued = lines[j].rstrip().endswith("+")
                j += 1
                if not continued:
                    break
            if len(members) > 1:
                runs.append((i, members, re.sub(r'"\s*\+\s*"', '', acc)))
            i = j
            continue
        i += 1
    return runs


def cites():
    global SCANNED
    SCANNED = 0
    found = {}
    for root in ROOTS:
        base = Path(root)
        if not base.exists():
            continue
        for path in base.rglob("*"):
            if path.suffix not in EXTS or not path.is_file():
                continue
            SCANNED += 1
            try:
                lines = path.read_text(encoding="utf-8", errors="replace").splitlines()
            except OSError:
                continue
            # The same seam inside one line: "printed p." + "4-58" prints one string.
            lines = [re.sub(r'"\s*\+\s*"', '', line) for line in lines]
            carrying = {number for number, line in enumerate(lines) if matches(line)}
            # A continuation that carries the citation its own lines do not: count it once, at the line it starts on.
            for first, members, joined in logical_runs(lines):
                if matches(joined) and not (carrying & set(members)):
                    carrying.add(first)
            n = len(carrying)
            if n:
                found[str(path.relative_to(ROOT_BASE)) if ROOT_BASE is not None else str(path)] = n
    return found


def scan_problems():
    """Why this run measured nothing, or an empty list when it measured the tree.

    A guard whose roots are gone reports the same words as a clean tree - "none new" - and exits 0. That is the
    one failure a guard cannot survive, because nothing downstream can tell it from a pass: a renamed folder, a
    moved module or a typo in ROOTS turns the check off and leaves the green behind. Measured before this change:
    with ROOTS = ["nope/nowhere"] the guard printed "none new" and exited 0, having read no file at all.
    """
    problems = []
    for root in ROOTS:
        if not Path(root).is_dir():
            problems.append(f"ROOT {root}: no such directory - the scan would cover nothing there")
    if SCANNED == 0:
        problems.append("SCAN 0 source files under " + ", ".join(ROOTS)
                        + " - a guard that read nothing is not a guard that found nothing")
    return problems


def main(argv):
    global ROOTS, BASELINE, ROOT_BASE
    argv = list(argv)
    if "--root" in argv:
        i = argv.index("--root")
        if i + 1 >= len(argv):
            print("usage: --root takes the path of the repository to read")
            return 2
        ROOT_BASE = Path(argv[i + 1]).resolve()
        ROOTS = [str(ROOT_BASE)]
        del argv[i:i + 2]
    if "--baseline" in argv:
        i = argv.index("--baseline")
        if i + 1 >= len(argv):
            print("usage: --baseline takes the path of the baseline file to read or write")
            return 2
        BASELINE = Path(argv[i + 1])
        del argv[i:i + 2]
    if "--write-baseline" in argv or "--ratchet" in argv:
        found = cites()
        broken = scan_problems()
        if broken:
            print("Page citations: FAILED - the ratchet refuses to write a baseline from this scan")
            print("\n".join("  " + p for p in broken))
            return 1
        BASELINE.write_text(json.dumps(found, indent=2, sort_keys=True) + "\n", encoding="utf-8")
        print("ratcheted %s: %d line(s) in %d file(s)" % (BASELINE.name, sum(found.values()), len(found)))
        return 0

    found = cites()
    measured_nothing = scan_problems()
    if BASELINE.exists():
        baseline = json.loads(BASELINE.read_text(encoding="utf-8"))
    else:
        baseline = {}

    new = {f: c for f, c in found.items() if f not in baseline}
    grown = {f: (baseline[f], c) for f, c in found.items() if f in baseline and c > baseline[f]}
    # A fall is not a failure. The baseline is a CEILING, not an equality: it fails
    # on a citation that is not in it, and passes when the tree carries fewer
    # citations than the baseline records, printing the burn-down instead. The old
    # rule failed a fall too, which made the baseline a file every lane had to edit
    # to remove one page number - 73 files, and every removal rewriting the same
    # file. A ceiling cannot conflict that way, and growth still fails.
    burned = sum(max(0, baseline[f] - found.get(f, 0)) for f in baseline)

    if measured_nothing:
        print("Page citations: FAILED")
        for p in measured_nothing:
            print("  " + p)
        return 1

    if new or grown:
        if new:
            print("Page citations in files with no baseline entry (rule: no page numbers in the app or the code):")
            for f, c in sorted(new.items()):
                print("  %s: %d line(s)" % (f, c))
        if grown:
            print("Page citations increased in baselined files:")
            for f, (old, cur) in sorted(grown.items()):
                print("  %s: %d -> %d" % (f, old, cur))
        print()
        print("%d line(s) in %d file(s), baseline allows %d in %d."
              % (sum(found.values()), len(found), sum(baseline.values()), len(baseline)))
        return 1

    # The count and the ceiling are two numbers. This line printed the ceiling twice, so every lane that read it
    # (and every report written from it) called 166 the count while the tree carried 150.
    print("Page citations: %d line(s) in %d file(s), none new; ceiling allows %d in %d%s"
          % (sum(found.values()), len(found), sum(baseline.values()), len(baseline),
             "; %d burned down, ratchet the baseline when the batch lands" % burned if burned else "."))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
