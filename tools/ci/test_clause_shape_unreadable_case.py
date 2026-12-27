#!/usr/bin/env python3
"""A path the checker cannot read is a refusal with a sentence, not a traceback.

check-clause-shape.py read a PDF through pdftotext and refused a failure there with a sentence,
but read every other path with a bare open(): a missing file, or a directory, reached the reader
as FileNotFoundError or IsADirectoryError and the run printed a traceback. In a CI log that is
indistinguishable from the checker being broken, so a run whose argument is wrong looked like a
run whose code is wrong - the one thing a refusal must never look like.

This drives the reader over both unreadable shapes and requires: exit 2, the path named, and no
traceback. It also drives the same path over a file it can read, so the refusal cannot be bought
by refusing everything.

Run: python3 tools/ci/test_clause_shape_unreadable_case.py
"""
import subprocess
import sys
import tempfile
from pathlib import Path

SCRIPT = Path(__file__).with_name("check-clause-shape.py")

# A bar callout the checker parses as count, diameter, bar size, so the control file is one the
# script has something to report on and exits 0.
READABLE = "32\u00d814 @ 250mm\n"


def run(*args):
    return subprocess.run([sys.executable, str(SCRIPT), *args], capture_output=True, text=True)


def refuses(label, out, path):
    problems = []
    if out.returncode != 2:
        problems.append(f"{label}: exit {out.returncode}, expected 2")
    both = out.stdout + out.stderr
    if "Traceback (most recent call last)" in both:
        problems.append(f"{label}: printed a traceback: {both.strip()[:300]}")
    if str(path) not in both:
        problems.append(f"{label}: the refusal does not name the path: {both.strip()[:300]}")
    if "could not read" not in both:
        problems.append(f"{label}: no sentence saying it could not read: {both.strip()[:300]}")
    return problems


def main():
    failures = []
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)

        missing = root / "no-such-sheet.txt"
        failures += refuses("a missing file", run(str(missing)), missing)

        directory = root / "a-directory"
        directory.mkdir()
        failures += refuses("a directory", run(str(directory)), directory)

        readable = root / "sheet.txt"
        readable.write_text(READABLE, encoding="utf-8")
        ok = run(str(readable))
        if ok.returncode != 0:
            failures.append(f"a readable file must still be checked and pass; exit {ok.returncode}: "
                            f"{(ok.stdout + ok.stderr).strip()[:300]}")
        if "callouts=1" not in ok.stdout:
            failures.append(f"the readable file's callout must be counted; got: {ok.stdout.strip()[:300]}")

    if failures:
        print("clause-shape unreadable case: FAIL")
        for f in failures:
            print("  " + f)
        return 1
    print("clause-shape unreadable case: OK - a missing file and a directory are refused with a "
          "sentence naming the path, and a readable file is still checked")
    return 0


if __name__ == "__main__":
    sys.exit(main())
