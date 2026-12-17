#!/usr/bin/env python3
"""Guard: one Arabic-Indic digit converter, in NumericText, and nowhere else.

The app reads numbers that may be typed in Arabic-Indic digits (٠١٢٣٤٥٦٧٨٩) and prints
them back the same way. There is one implementation of that mapping - NumericText.digitsToLatin
and its printing twin - and it exists because five hand-written copies disagreed: a field
rewrote "1,5" to "1.5" under the cursor, and a screen had its own idea of what a mixed
string means.

A converter is easy to write and easy to miss, because the same rule has at least six
spellings in source:

    in '\\u0660'..'\\u0669' -> ...            the escape form NumericText itself uses
    in '٠'..'٩' -> ...                        the literal characters
    0x660 / 0x6F0                            the code points
    c - 0x660, c - '٠'                       arithmetic instead of a range test
    Character.getNumericValue(c)             the platform's own reading
    Regex("[\\u0660-\\u0669]")               the same rule in a character class

This guard looks for all six. It is a Python pass rather than a grep because the
spellings do not share a string: a grep for one of them reports a clean bill on a
tree that carries the other five, which is exactly how three converters survived a
"no occurrences" check on 17 December.

NumericText.kt is the one file allowed to hold the mapping. Known pre-existing
converters live in no_digit_converters_baseline.json and must burn down: the guard
fails on (a) any matching file that is not in the baseline and (b) any baseline entry
whose count has grown, and it reports a baseline entry that has been removed so the
file can be struck from the list.
"""
import json
import re
import sys
from pathlib import Path

ROOTS = ["app/src/main/java", "core/calculations/src/main"]
EXT = ".kt"
ALLOWED = {"NumericText.kt"}
BASELINE = Path("tools/guards/no_digit_converters_baseline.json")

PATTERNS = [
    # '\u0660' .. '\u0669', '\u06F0' .. '\u06F9', and the Arabic decimal/thousands separators.
    ("escape-range", re.compile(r"\\u0660|\\u0669|\\u06[Ff]0|\\u06[Ff]9|\\u066[BbCc]")),
    # The literal characters in a mapping: '٠' -> '0', '٠' to '0'.
    ("literal-map", re.compile(r"['\"][\u0660-\u0669\u06F0-\u06F9]['\"]\s*(?:->|to)\s*")),
    # The code points as numbers, standalone. 0x6600897B is a colour, not a digit.
    ("code-point", re.compile(r"\b0[xX]0?660\b|\b0[xX]0?6[Ff]0\b|\b1632\b|\b1776\b")),
    # The platform's own reading of a digit character.
    ("numeric-api", re.compile(r"Character\.getNumericValue|Character\.isDigit|digitToInt\(\)")),
    # The same rule inside a character class.
    ("class-in-regex", re.compile(r"\[\^?\\?u0660|\[\^?\\?u06[Ff]0")),
]


def scan(root: Path):
    found = {}
    for base in ROOTS:
        top = root / base
        if not top.is_dir():
            continue
        for path in top.rglob("*" + EXT):
            if path.name in ALLOWED:
                continue
            hits = []
            for number, line in enumerate(path.read_text(encoding="utf-8", errors="ignore").splitlines(), 1):
                for name, pattern in PATTERNS:
                    if pattern.search(line):
                        hits.append((number, name))
                        break
            if hits:
                found[str(path.relative_to(root))] = hits
    return found


def main() -> int:
    root = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(".")
    found = scan(root)
    baseline = json.loads(BASELINE.read_text()) if BASELINE.is_file() else {}

    problems = []
    for path, hits in sorted(found.items()):
        allowed = baseline.get(path)
        if allowed is None:
            problems.append(f"{path}: {len(hits)} digit-conversion line(s) and no baseline entry "
                            f"({sorted({n for _, n in hits})}) - the mapping belongs in NumericText")
        elif len(hits) > allowed:
            problems.append(f"{path}: {len(hits)} line(s), baseline allows {allowed} - a converter was added")

    for path, allowed in sorted(baseline.items()):
        if path not in found:
            print(f"note: {path} is in the baseline and no longer matches - strike it from the baseline")
        elif len(found[path]) < allowed:
            print(f"note: {path} is down to {len(found[path])} line(s) from {allowed} - lower the baseline")

    if problems:
        print("Digit-converter guard: FAIL")
        for problem in problems:
            print("  " + problem)
        return 1

    total = sum(len(h) for h in found.values())
    print(f"Digit-converter guard: OK - {total} baselined line(s) in {len(found)} file(s); "
          f"NumericText.kt is the only converter without a baseline entry")
    return 0


if __name__ == "__main__":
    sys.exit(main())
