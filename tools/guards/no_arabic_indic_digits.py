#!/usr/bin/env python3
"""Fail when a file other than NumericText.kt converts Arabic-Indic digits itself.

The app has one reading of a number a user typed, and one place that turns Arabic-Indic digits
into Latin ones: [NumericText.digitsToLatin]. A second conversion is not a style problem - the six
private converters this app used to have disagreed about the thousands separator and one of them
read `1,250` as 1.25, a thousand-fold error with nothing shown to the user. That is the failure
this guard exists to keep from growing back.

What counts as a conversion, and why the rule is drawn here rather than at "any Arabic-Indic
digit in the file": Arabic-Indic digits are correct inside Arabic prose. The printed notes say
"البند ٤-٢-٢-١-٦" and "٠٫١٥٪", and a rule against the digit would fail on the app's own correct
Arabic. The defect is not the character, it is arithmetic on it, so the guard matches the three
shapes that arithmetic takes:

  a character literal in either Arabic-Indic block, raw or as a \\u escape   '٣'  '\\u0660'
  the block's code points as hex constants                                  0x0660  0x06F0
  a range over them in a when or a comparison                               '\\u0660'..'\\u0669'

A file listed in ALLOWED has a reason beside it. The list is short on purpose: an entry here is
a statement that a second converter exists, not that it is fine.
"""
import json
import re
import sys
import pathlib

SOURCE_ROOTS = ["app/src/main", "core"]

# The home of the conversion. Not an excuse: this is where the rule lives.
HOME = "app/src/main/java/com/civileg/app/utils/NumericText.kt"

# A second converter is a defect, and these are the ones known at this base. Each is excused with
# a reason and counted against a ceiling that may only come down: fixing one means deleting its
# entry AND lowering the ceiling in arabic_indic_digits_baseline.json in the same commit. A green
# gate over an allowlist nobody counts is the failure this file exists to prevent, so the count is
# printed on every run and a stale entry - excused but no longer converting - is a failure too.
EXCUSED = {
    "app/src/main/java/com/civileg/app/utils/SheetGlyphs.kt":
        "the sheet-glyph path (lines 62 and 159): converts sheet text the app already holds",
    "app/src/main/java/com/civileg/app/domain/boq/BoqSheets.kt":
        "the BOQ sheet path (lines 32 and 33): reads typed input, so a separator disagreement here "
        "costs a thousand-fold, which is why it is first in its row",
    "app/src/main/java/com/civileg/app/ui/compose/screens/AdvancedDesignScreen.kt":
        "a screen (lines 2792 and 2793): reads typed input, same row, same order",
}

BASELINE = pathlib.Path(__file__).with_name("arabic_indic_digits_baseline.json")

# A character literal of an Arabic-Indic digit, raw or escaped.
CHAR_LITERAL = re.compile(r"'\\?(?:u0?66[0-9]|u06[fF][0-9]|[\u0660-\u0669\u06F0-\u06F9])'")
# The block's code points as a hex constant, e.g. 0x0660 or 0x06F5.
# Exactly the digit code points, not the whole Arabic block: 0x0600..0x06FF is how the app asks
# "does this text contain Arabic", which is a different question from "convert this digit".
HEX_CONSTANT = re.compile(r"0x0?66[0-9]\b|0x0?6[fF][0-9]\b")


def is_comment(line):
    s = line.strip()
    return s.startswith("//") or s.startswith("*") or s.startswith("/*")


def conversions(path, text):
    """Line numbers in this file that do Arabic-Indic digit arithmetic."""
    found = []
    for number, line in enumerate(text.splitlines(), 1):
        if is_comment(line):
            continue
        if CHAR_LITERAL.search(line) or HEX_CONSTANT.search(line):
            found.append((number, line.strip()))
    return found


def main(argv=None):
    argv = list(sys.argv[1:] if argv is None else argv)
    root = pathlib.Path(__file__).resolve().parent.parent.parent
    if "--root" in argv:
        i = argv.index("--root")
        if i + 1 >= len(argv):
            print("usage: --root takes the path of the repository to read")
            return 2
        root = pathlib.Path(argv[i + 1]).resolve()
        del argv[i:i + 2]

    gone = [r for r in SOURCE_ROOTS if not (root / r).is_dir()]
    if gone:
        for path in gone:
            print("ROOT %s: no such directory - the scan would cover nothing there" % path)
        return 1

    read = 0
    violations = 0
    excused_seen = set()
    excused_converting = set()
    for source_root in SOURCE_ROOTS:
        for path in sorted((root / source_root).rglob("*.kt")):
            rel = path.relative_to(root).as_posix()
            if "/test/" in rel or "/androidTest/" in rel:
                continue
            try:
                text = path.read_text(encoding="utf-8")
            except (UnicodeDecodeError, OSError):
                continue
            read += 1
            if rel == HOME:
                continue
            if rel in EXCUSED:
                excused_seen.add(rel)
                if conversions(path, text):
                    excused_converting.add(rel)
                continue
            for number, line in conversions(path, text):
                print("%s:%d: Arabic-Indic digit conversion outside NumericText.kt" % (rel, number))
                print("    %s" % line[:160])
                violations += 1

    if read == 0:
        print("SCAN 0 Kotlin file(s) read under %s - a guard that read nothing is not a guard that found nothing" % root)
        return 1
    if violations:
        print("\nTOTAL VIOLATIONS: %d" % violations)
        print("One reading of a typed number: NumericText.digitsToLatin. A file that needs the conversion calls it.")
        return 1

    ceiling = 0
    if BASELINE.exists():
        try:
            ceiling = int(json.loads(BASELINE.read_text(encoding="utf-8")).get("excused_ceiling", 0))
        except (ValueError, OSError):
            print("BASELINE %s: unreadable - the ceiling cannot be checked" % BASELINE.name)
            return 1
    # Stale means present in this tree and no longer converting. A file that is not in the tree at
    # all is a fixture, not a stale entry, and a guard run over a fixture must not fail for it.
    stale = sorted(excused_seen - excused_converting)
    if stale:
        for rel in stale:
            print("%s: excused but no longer converting - delete its entry and lower the ceiling" % rel)
        return 1
    if len(EXCUSED) > ceiling:
        print("EXCUSED %d file(s) against a ceiling of %d: a new second converter needs a row, not an entry"
              % (len(EXCUSED), ceiling))
        return 1
    burned = ceiling - len(EXCUSED)
    print("Arabic-Indic digits: OK - %d Kotlin file(s) read, no conversion outside NumericText.kt; "
          "%d file(s) excused of a ceiling %d%s"
          % (read, len(EXCUSED), ceiling,
             "; %d burned down, lower the ceiling when the row lands" % burned if burned else ""))
    return 0


if __name__ == "__main__":
    sys.exit(main())
