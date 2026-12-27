#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""Copyright header tool for the source tree.

  python3 tools/legal/copyright_headers.py            report only (default), changes nothing
  python3 tools/legal/copyright_headers.py --check    exit 1 if any tracked source file lacks the header
  python3 tools/legal/copyright_headers.py --apply    add the header where it is missing

The header is one comment line placed above the first line of the file. It is a comment only: it adds no code,
no resource and no string, so the compiled program does not change. Line numbers inside each touched file move
down by one, so a stack trace or a lint report that quotes a line number will differ by one.
Files that start with a shebang line are skipped, and so are generated paths.
"""
import subprocess, sys

HEADER = "Copyright (c) 2026 Ahmed Magdy. All rights reserved. See LICENSE."
STYLES = {".kt": "// ", ".kts": "// ", ".java": "// ", ".py": "# ", ".sh": "# "}
SKIP_PARTS = ("/build/", "/generated/", "/.gradle/", "/node_modules/")


def tracked():
    out = subprocess.run(["git", "ls-files"], capture_output=True, text=True, check=True).stdout.splitlines()
    for p in out:
        ext = "." + p.rsplit(".", 1)[-1] if "." in p.rsplit("/", 1)[-1] else ""
        if ext in STYLES and not any(s in "/" + p for s in SKIP_PARTS):
            yield p, STYLES[ext]


def classify(path, prefix):
    try:
        with open(path, encoding="utf-8") as f:
            first = f.readline()
    except (UnicodeDecodeError, FileNotFoundError):
        return "skipped"
    if first.startswith("#!"):
        return "skipped"
    return "has" if HEADER in first else "missing"


def main():
    mode = "--apply" if "--apply" in sys.argv else "--check" if "--check" in sys.argv else "report"
    counts = {"has": 0, "missing": 0, "skipped": 0}
    missing = []
    for path, prefix in tracked():
        c = classify(path, prefix)
        counts[c] += 1
        if c == "missing":
            missing.append((path, prefix))
    print("files with the header: %d, missing: %d, skipped: %d" % (counts["has"], counts["missing"], counts["skipped"]))
    if mode == "--apply":
        for path, prefix in missing:
            with open(path, encoding="utf-8", newline="") as f:
                body = f.read()
            nl = "\r\n" if "\r\n" in body[:2000] else "\n"
            with open(path, "w", encoding="utf-8", newline="") as f:
                f.write(prefix + HEADER + nl + body)
        print("header added to %d files" % len(missing))
    elif mode == "--check" and missing:
        for path, _ in missing[:50]:
            print("missing header:", path)
        sys.exit(1)


if __name__ == "__main__":
    main()
