#!/usr/bin/env python3
"""Fail when a source file under the project carries no authorship header.

The header is the one `tools/apply_authorship_header.py` writes:

    Copyright (c) 2026 Ahmed Magdy. All rights reserved.
    Proprietary and confidential. No copying, modification, distribution,
    or use in training any AI model without written permission.

The check is on the first block of the file, not on the whole text: a file that
mentions the string somewhere deep in a comment is not a file that states its
authorship at the top.

It prints how many files it examined. A run that walked zero files cannot pass -
the same rule as every other guard here, because a sweep that reached nothing
looks exactly like a sweep that found nothing wrong.
"""
import os
import sys

ROOTS = ["app/src", "tools", "build.gradle.kts", "settings.gradle.kts", "gradle.properties"]
SUFFIXES = (".kt", ".kts", ".java", ".py", ".sh", ".xml", ".pro")
MARKER = "Copyright (c) 2026 Ahmed Magdy"
HEAD_LINES = 12


def files():
    for root in ROOTS:
        if os.path.isfile(root):
            yield root
            continue
        for dirpath, dirnames, filenames in os.walk(root):
            dirnames[:] = [d for d in dirnames if d not in ("build", ".gradle", ".git")]
            for name in filenames:
                if name.endswith(SUFFIXES):
                    yield os.path.join(dirpath, name)


def main():
    checked = 0
    missing = []
    for path in files():
        checked += 1
        try:
            with open(path, encoding="utf-8", errors="replace") as fh:
                head = [next(fh, "") for _ in range(HEAD_LINES)]
        except OSError as exc:
            missing.append((path, "unreadable: %s" % exc))
            continue
        if not any(MARKER in line for line in head):
            missing.append((path, "no header in the first %d lines" % HEAD_LINES))

    if checked == 0:
        print("authorship header: FAILED - no source files were examined, so this run proves nothing")
        return 1
    for path, why in missing[:40]:
        print("  %s: %s" % (path, why))
    if missing:
        print("authorship header: FAILED - %d of %d file(s) carry no header" % (len(missing), checked))
        return 1
    print("authorship header: %d file(s) checked, all carry the header" % checked)
    return 0


if __name__ == "__main__":
    sys.exit(main())
