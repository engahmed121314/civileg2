#!/usr/bin/env python3
"""Guard: an apostrophe in a string resource must be escaped, or aapt2 rejects the file.

Usage: python3 tools/guards/resource_apostrophes.py     (from the repo root; no network, no SDK)

Why this exists next to resource_strings_compile.py: that guard compiles the
values files with the exact aapt2 the Android Gradle Plugin resolves, which is
the only check that proves a resource compiles. It needs the pinned aapt2 jar,
which needs the network on a first run and a build-tools install. This one
needs python and nothing else, so a lane with no Android SDK still has a floor
to stand on before it asks the integrator.

It is the floor, not a substitute. Where aapt2 exists, run
resource_strings_compile.py; a green here means one known failure class is
absent, not that the resources compile.

The class: aapt2 reads a bare apostrophe in a <string> body as the start of a
quoted section and rejects the file with "unescaped apostrophe in string" and
"not a valid string", failing mergeFreeDebugResources before a single test
runs. The fix is always the same two characters: \\' instead of '.

Found on 10 Dec in the stairs patch: values/strings.xml carried
"the bar schedule's total for this stair", Export Guard went red on it, and the
authoring lane had aapt2 on its own box and had not run either guard.
"""

from __future__ import annotations

import glob
import os
import re
import sys

RES_DIR = os.path.join("app", "src", "main", "res")
STRING = re.compile(r"<string\b[^>]*>(.*?)</string>")


def values_files() -> list[str]:
    return sorted(
        f for f in glob.glob(os.path.join(RES_DIR, "values*", "*.xml"))
    )


def offending(text: str) -> bool:
    """True when the body carries an apostrophe aapt2 will read as a quote."""
    return "'" in text.replace("\\'", "")


def main() -> int:
    files = values_files()
    if not files:
        print(f"resource_apostrophes: no values files under {RES_DIR}", file=sys.stderr)
        return 2
    bad = 0
    for path in files:
        with open(path, encoding="utf-8") as handle:
            for number, line in enumerate(handle, 1):
                match = STRING.search(line)
                if match and offending(match.group(1)):
                    bad += 1
                    print(f"{path}:{number}: error: unescaped apostrophe in string")
    if bad:
        print(f"resource_apostrophes: {bad} unescaped apostrophe(s) in {len(files)} files")
        return 1
    print(f"resource_apostrophes: clean, {len(files)} values files")
    return 0


if __name__ == "__main__":
    sys.exit(main())
