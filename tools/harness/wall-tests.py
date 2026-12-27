#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""The test files of the wall slice: shear walls, wall openings and wall shear.

Selection is by what a test exercises, not by what it is called. The gate this replaces picked
files whose *name* contained "Wall" from four folders, which read as coverage while missing nine
files that test the same engines: three of them in the openings folder, which was not in the
folder list at all, and six whose names carry the subject without the word - a divergence test, a
spacing test, a warning-export test, the factory that hands out a wall engine, and two ECP table
tests. A guard that is green because the gate never copied it is worse than no guard.

  ./wall-tests.py <repo> [--list | --excluded]

--list      selected test files, relative to <repo> (default)
--excluded  every test file under the calculations tree that mentions a wall engine and is still
            left out, with the reason, so an exclusion is a decision in the open
"""
import os
import re
import sys

# A test belongs to the slice when it names one of these. The type names are included because a
# test that builds a ShearWallInput or reads a WallOpeningDesign.Result is testing this lane even
# when the engine name never appears.
SUBJECT = re.compile(
    r"\b(ShearWall|WallOpening|WallShear|ShearWallDesign|ShearWallResult|ShearWallInput"
    r"|WallOpeningDesign|WallSafetyCheck|WallOpeningInputs)\b"
)

# Retaining walls are a different lane with their own gate: they are a stability problem, not a
# section problem, and pulling them in here would make this gate slower without making it truer.
#
# CalculationFactoryTest names a wall engine only because the factory hands out every lane's, so
# compiling it here would mean compiling every engine in the app. It is not a wall test and it is
# listed as excluded rather than silently dropped.
EXCLUDED_BY_NAME = [
    ("RetainingWall", "retaining walls are a different lane"),
    ("CalculationFactoryTest", "tests the factory that hands out every lane's engine, not the wall lane"),
]

TREE = "app/src/test/java/com/civileg/app/domain/calculations"


def test_files(repo):
    base = os.path.join(repo, TREE)
    for dirpath, _, names in os.walk(base):
        for name in sorted(names):
            if name.endswith("Test.kt"):
                yield os.path.join(dirpath, name)


def reason_to_exclude(path):
    for token, why in EXCLUDED_BY_NAME:
        if token in os.path.basename(path):
            return why
    return None


def selected(repo):
    out, dropped = [], []
    for path in test_files(repo):
        text = open(path, encoding="utf-8", errors="ignore").read()
        if not SUBJECT.search(text):
            continue
        why = reason_to_exclude(path)
        if why:
            dropped.append((path, why))
        else:
            out.append(path)
    return out, dropped


def main(argv):
    if len(argv) < 2:
        print(__doc__.strip().splitlines()[0], file=sys.stderr)
        return 2
    repo = argv[1]
    mode = "--excluded" if "--excluded" in argv[2:] else "--list"
    out, dropped = selected(repo)
    for path in out:
        print(os.path.relpath(path, repo))
    if mode == "--excluded":
        for path, why in dropped:
            print("%s\t%s" % (os.path.relpath(path, repo), why), file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
