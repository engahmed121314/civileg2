#!/usr/bin/env python3
"""standalone_launch.py refuses a call it cannot carry out with a sentence, not a traceback.

The script unpacks sys.argv[1] and sys.argv[2] at import time and calls adb for everything it
does. Run with no arguments it died on IndexError; run with arguments on a machine without adb it
died on FileNotFoundError from the first adb call, after creating its output directory. Both
arrive in a CI log as a traceback, which reads as the script being broken rather than as the run
being unable to drive a device.

This requires, for each of the three: exit 2, one sentence saying what is missing, no traceback,
and - for the missing-adb case - no output directory created, because a directory with nothing in
it is a run that looks like it happened.

Run: python3 tools/ci/test_standalone_launch_usage_case.py
"""
import os
import subprocess
import sys
import tempfile
from pathlib import Path

SCRIPT = Path(__file__).with_name("standalone_launch.py")
NO_ADB = {"PATH": "/nonexistent-adb-directory", "HOME": "/tmp"}


def run(args, env=None):
    return subprocess.run([sys.executable, str(SCRIPT), *args], capture_output=True, text=True,
                          env=env)


def refuses(label, out, wanted):
    problems = []
    if out.returncode != 2:
        problems.append(f"{label}: exit {out.returncode}, expected 2")
    both = out.stdout + out.stderr
    if "Traceback (most recent call last)" in both:
        problems.append(f"{label}: printed a traceback: {both.strip()[:300]}")
    if wanted not in both:
        problems.append(f"{label}: the refusal does not say {wanted!r}: {both.strip()[:300]}")
    return problems


def main():
    failures = []
    failures += refuses("no arguments", run([]), "expected 2 arguments")
    failures += refuses("one argument", run(["com.civileg.app"]), "expected 2 arguments")

    with tempfile.TemporaryDirectory() as tmp:
        out = Path(tmp) / "screens"
        failures += refuses("no adb on PATH", run(["com.civileg.app", str(out)], env=NO_ADB), "adb")
        if out.exists():
            failures.append("no adb on PATH: the output directory was created, so a run that "
                            "reported nothing looks like a run that happened")

    if failures:
        print("standalone-launch usage case: FAIL")
        for f in failures:
            print("  " + f)
        return 1
    print("standalone-launch usage case: OK - no arguments, one argument and no adb are each "
          "refused with a sentence, and the missing-adb run writes nothing")
    return 0


if __name__ == "__main__":
    sys.exit(main())
