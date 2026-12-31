#!/usr/bin/env python3
"""Every guard the manifest lists must still run when it is run.

A guard whose entry point is broken passes its own case test when that test imports the module and calls the
functions: the test proves the module, not the program. The mutation probe found it on resource_apostrophes -
`if __name__ == "__main__":` flipped to `!=`, so the guard ran nothing and exited 0, and its case test, which
imports the module and calls main(), stayed green. 13 of the 28 case tests in this repository test by import.

This case runs each guard in gates.txt as a program, from the repository root, and requires it to say something. It
does not judge the verdict: a guard is allowed to fail on the tree it is given, and the tree is allowed to be red.
It refuses silence, because a program that prints nothing did not run.

What this does not cover, stated here because the next reader needs it: silence is the cheapest signature of "did
not run", and an entry point broken in a way that still prints a line would pass. This is a floor, not a proof. The
thirteen import-only case tests are the real gap, and closing it means a case per guard that runs it as a program
over a fixture it must fail - which is what test_resource_apostrophes_case.py is the first of.

Run: python3 tools/guards/test_entry_points_case.py
"""
import pathlib
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent.parent
MANIFEST = pathlib.Path(__file__).resolve().parent / "gates.txt"


def guards():
    """The guard programs in the manifest: not case tests, not the harness's own fixtures."""
    for line in MANIFEST.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        script = line.split()[0]
        if script.startswith("tools/guards/") and script.endswith(".py") and not script.endswith("_case.py"):
            yield script


def main():
    failures = []
    checked = 0
    for script in guards():
        checked += 1
        done = subprocess.run([sys.executable, script], cwd=ROOT, capture_output=True, text=True, timeout=300)
        said = (done.stdout + done.stderr).strip()
        if not said:
            failures.append(
                "%s ran and said nothing (exit %d): a guard that prints nothing did not run" % (script, done.returncode)
            )
    if checked == 0:
        print("guard entry-point case test: FAILED - no guard programs in gates.txt to check")
        return 1
    if failures:
        print("guard entry-point case test: FAILED")
        for f in failures:
            print("  " + f)
        return 1
    print("guard entry-point case test: OK - %d guard(s) run as programs, and each one said something" % checked)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
