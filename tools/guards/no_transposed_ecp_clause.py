#!/usr/bin/env python3
"""Guard: no transposed ECP chapter-4 clause numbers in the app or the code.

The ECP 203-2025 print numbers its chapter-4 clauses 4-2-1-x: 4-2-1-1 is the
flexural assumptions, 4-2-1-2 the sections subjected to flexure, 4-2-1-3 the
sections under combined flexure and axial compression. There is no 4-1-2-x
clause in that chapter - 4-1 is the general chapter, and 4-1-2 is its own
sub-heading, so "4-1-2-1" is a different clause from "4-2-1-1" and not a
variant of it.

The app carried the transposition in nine files: the second and third groups
swapped, uniformly, from the flexure assumptions through the spiral-column
equations. Twelve lines were corrected in one pass against the print. This
guard keeps it from coming back, because the transposed number reads as
plausible and nothing else catches it.

The exception is not a phrase. A line is allowed only when its exact stripped
text is listed in ALLOW under its exact path - currently the single note in
ECPBeam.kt that records a cite being removed. A note about a cite is not a
cite, and an exact line is a decision written down: rewording that note, or
writing a new sentence that happens to mention a removed cite, fails the guard
and has to be added here deliberately. An allow entry that no longer matches
anything is reported as stale so the list cannot quietly outlive its reason.
"""
import re
import sys
from pathlib import Path

ROOTS = ["app/src/main", "app/src/test", "core/calculations/src/main"]
EXTS = {".kt", ".xml", ".java"}

# Latin and Arabic-Indic digits, in both orders a reader might type them.
PATTERNS = [
    re.compile(r"(?<![\d-])4-1-2-\d"),
    re.compile("\u0664-\u0661-\u0662-[\u0660-\u0669]"),
]

# file -> exact stripped lines that may carry the transposed string.
ALLOW = {
    "app/src/main/java/com/civileg/app/domain/calculations/ecp/ECPBeam.kt": {
        "// (The former cite, 4-1-2-2-h, does not appear in the 2025 text's minimum-steel clause.)",
    },
}


def scan():
    hits = []
    used = set()
    for root in ROOTS:
        base = Path(root)
        if not base.exists():
            continue
        for path in sorted(base.rglob("*")):
            if path.suffix not in EXTS or not path.is_file():
                continue
            try:
                lines = path.read_text(encoding="utf-8", errors="replace").splitlines()
            except OSError:
                continue
            allowed = ALLOW.get(str(path), set())
            for n, line in enumerate(lines, 1):
                if not any(p.search(line) for p in PATTERNS):
                    continue
                stripped = line.strip()
                if stripped in allowed:
                    used.add((str(path), stripped))
                    continue
                hits.append((str(path), n, stripped))
    return hits, used


def main():
    hits, used = scan()
    stale = [
        (path, text)
        for path, texts in ALLOW.items()
        for text in texts
        if (path, text) not in used
    ]
    if hits:
        print("Transposed ECP clause number (4-1-2-x) - the print numbers it 4-2-1-x:")
        for path, n, line in hits:
            print(f"  {path}:{n}: {line}")
    for path, text in stale:
        print(f"Stale allow entry, no line matches it any more - remove it: {path}: {text}")
    if hits or stale:
        return 1
    print("Transposed-clause guard: no 4-1-2-x clause reference outside the recorded removal note.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
