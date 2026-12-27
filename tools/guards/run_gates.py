#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""Run every guard listed in gates.txt, in order, and stop at the first failure.

The manifest exists so a new guard is one line in gates.txt rather than an edit to
.github/workflows/guards.yml - and so nobody is tempted to loop over
tools/guards/*.py, which holds repair scripts that rewrite Kotlin files when
imported.

A failure names the gate that failed and its output, because "the guards job is
red" tells a reader nothing they can act on.
"""
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent.parent
MANIFEST = Path(__file__).with_name("gates.txt")


def gates():
    for number, raw in enumerate(MANIFEST.read_text(encoding="utf-8").splitlines(), 1):
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        parts = line.split()
        script = parts[0]
        if not (ROOT / script).is_file():
            raise SystemExit(f"gates.txt line {number}: no such file: {script}")
        yield number, script, parts[1:]


def main(argv):
    selected = set(argv[1:])
    failures = 0
    ran = 0
    for number, script, args in gates():
        if selected and script not in selected:
            continue
        ran += 1
        result = subprocess.run(
            [sys.executable, script] + args, cwd=ROOT, capture_output=True, text=True
        )
        if result.returncode != 0:
            failures += 1
            print(f"FAILED: {script} (gates.txt line {number})", file=sys.stderr)
            sys.stderr.write(result.stdout)
            sys.stderr.write(result.stderr)
            break
        print(f"ok: {script}")
    if not ran:
        print("run_gates: no gates selected - the manifest is empty or the filter matched nothing")
        return 1
    print(f"run_gates: {ran} gate(s), {failures} failure(s)")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
