#!/usr/bin/env python3
"""Guard: 6-7-5 is the seismic group, and no rigidity or elastic-foundation statement may cite it.

The clause audit read the held print for the 6-7 block and found the whole group
cited to the wrong subject, not a shifted digit. On printed 6-73 / 6-74 / 6-77:

    6-7-3    combined footings and raft foundations
    6-7-3-1  design follows the relative stiffness of foundation and soil; slab,
             flat-slab and beam analysis are all forbidden for them
    6-7-3-2  the rigidity conditions: Kr >= 0.50 (Eq 6-60a) or mean column
             spacing below 1.75/beta (Eq 6-60b)
    6-7-3-3  neither holds, so a flexible plate on a Winkler or elastic
             half-space foundation
    6-7-5    foundations subject to seismic loads

So a 6-7-5-x citation standing next to a rigidity gate or an elastic-foundation
analysis is a subject mismatch: it sends a reader to the seismic chapter for a
question the seismic chapter does not answer. The tree carried 74 of them in 16
files, six of them user-visible strings in values and values-ar, which print.

The mapping this guard enforces is the print's own: 6-7-5-1 -> 6-7-3-1,
6-7-5-2 -> 6-7-3-2, 6-7-5-3 -> 6-7-3-3, and a bare 6-7-5 -> 6-7-3.

The guard fails on any 6-7-5 citation under app/src. It does not try to tell a
rigidity statement from a seismic one: a real seismic citation of 6-7-5 belongs
to whatever page implements the seismic load cases, and when one arrives this
guard should be narrowed with that page's name rather than the citation allowed
back in by default.

Run: python3 tools/guards/no_seismic_group_citations.py [--root DIR]
"""
import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]

# Any 6-7-5, with or without an item number after it. Case-insensitive digits are
# not a thing, but the Arabic-Indic forms are: the app carries Latin digits in the
# Arabic strings today, and a future one in Arabic-Indic digits is the same defect.
PATTERNS = [
    re.compile(r"6\s*-\s*7\s*-\s*5(?:-\d+)?"),
    re.compile(r"\u0666\s*-\s*\u0667\s*-\s*\u0665(?:-\u0660-\u0669)?"),
]

SCAN_DIRS = ("app/src/main", "app/src/test", "app/src/androidTest")
SUFFIXES = {".kt", ".xml", ".json", ".md"}

# The guard's own case test quotes the bad shape on purpose.
EXEMPT_NAMES = {"test_no_seismic_group_citations_case.py"}


def scan(root: Path):
    hits = []
    for rel in SCAN_DIRS:
        base = root / rel
        if not base.is_dir():
            continue
        for path in sorted(base.rglob("*")):
            if not path.is_file() or path.suffix not in SUFFIXES:
                continue
            if path.name in EXEMPT_NAMES:
                continue
            text = path.read_text(encoding="utf-8", errors="ignore")
            for lineno, line in enumerate(text.splitlines(), 1):
                if any(p.search(line) for p in PATTERNS):
                    hits.append((path.relative_to(root).as_posix(), lineno, line.strip()))
    return hits


def main(argv=None) -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", default=str(ROOT))
    args = ap.parse_args(argv)
    root = Path(args.root).resolve()
    hits = scan(root)
    if hits:
        print("6-7-5 is the seismic group; a rigidity or elastic-foundation statement")
        print("cites 6-7-3-x (6-7-5-1 -> 6-7-3-1, 6-7-5-2 -> 6-7-3-2, 6-7-5-3 -> 6-7-3-3).")
        for rel, lineno, line in hits:
            print(f"  {rel}:{lineno}: {line[:160]}")
        print(f"{len(hits)} citation(s) to the seismic group.")
        return 1
    print("ok: no 6-7-5 citation for a rigidity or elastic-foundation statement")
    return 0


if __name__ == "__main__":
    sys.exit(main())
