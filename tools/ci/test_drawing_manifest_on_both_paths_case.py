#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""The drawing-samples manifest must be consulted on a sharded run, not only on a full one.

Two proofs, because the failure this guards against had two halves.

BEHAVIOUR: the checker itself must fail when a sample-producing page exists with no manifest line, and pass
when the manifest lists it. Planted in a temporary tree and run through the checker's real entry point.

PLACEMENT: the runner script must call that checker on BOTH paths. A sharded instrumentation run cannot be
executed here - it needs an emulator - so this half is read from the script: the manifest call must appear
before the `if [ -z "${SWEEP_SHARD:-}" ]` line, and the produced-file check must stay inside that branch,
because it needs every page the manifest lists and a shard writes one folder.

Run: python3 tools/ci/test_drawing_manifest_on_both_paths_case.py
"""
import re
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CHECKER = ROOT / "tools/ci/check-drawing-sample-manifest.py"
RUNNER = ROOT / "tools/ci/run-instrumentation-samples.sh"

SOURCE = """package com.example

import org.junit.Rule
import org.junit.Test

class AlphaSampleUiTest {
    @get:Rule
    val rule = SampleKit(rule, "alpha")

    @Test
    fun draws() {}
}
"""


def run_checker(source_dir: Path, manifest: Path):
    return subprocess.run([sys.executable, str(CHECKER), str(source_dir), str(manifest)],
                          capture_output=True, text=True)


def main():
    failures = []

    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        source_dir = tmp / "androidTest"
        source_dir.mkdir()
        # Two sample-producing pages; the manifest will declare only one of them.
        (source_dir / "AlphaSampleUiTest.kt").write_text(SOURCE, encoding="utf-8")
        (source_dir / "BetaSampleUiTest.kt").write_text(SOURCE.replace("alpha", "beta"), encoding="utf-8")

        declared = tmp / "declared.txt"
        declared.write_text("alpha alpha png,pdf\nbeta beta png,pdf\n", encoding="utf-8")
        ok = run_checker(source_dir, declared)
        if ok.returncode != 0:
            failures.append("a manifest that declares every sample-producing page must pass, got %d\n%s"
                            % (ok.returncode, ok.stdout + ok.stderr))

        undeclared = tmp / "undeclared.txt"
        undeclared.write_text("alpha alpha png,pdf\n", encoding="utf-8")
        bad = run_checker(source_dir, undeclared)
        if bad.returncode == 0:
            failures.append("a sample-producing page missing from the manifest must fail, got exit 0\n%s"
                            % (bad.stdout + bad.stderr))
        if "beta" not in (bad.stdout + bad.stderr):
            failures.append("the failure must name the undeclared folder, got:\n%s" % (bad.stdout + bad.stderr))

    text = RUNNER.read_text(encoding="utf-8")
    branch = re.search(r'if \[ -z "\$\{SWEEP_SHARD:-\}" \]; then', text)
    manifest_call = text.find("check-drawing-sample-manifest.py")
    produced_call = text.find("check-drawing-samples.sh")
    if branch is None:
        failures.append("the shard branch is gone from %s: this test cannot prove placement" % RUNNER.name)
    else:
        if manifest_call == -1:
            failures.append("the runner never calls check-drawing-sample-manifest.py")
        elif manifest_call > branch.start():
            failures.append("the manifest check sits after the shard branch, so a sharded run skips it")
        if produced_call != -1 and produced_call < branch.start():
            failures.append("the produced-file check moved out of the full-run branch, where it cannot work: "
                            "a shard writes one folder and the manifest lists every page")

    if failures:
        print("drawing-manifest-on-both-paths case test: FAILED")
        for f in failures:
            print("  " + f)
        return 1
    print("drawing-manifest-on-both-paths case test: OK - the checker bites, and the runner calls it on both paths")
    return 0


if __name__ == "__main__":
    sys.exit(main())
