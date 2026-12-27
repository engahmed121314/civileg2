#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""Guard: on a CI run no artifact may record sha=unknown.

Every text artifact SampleKit writes opens with "# sha=<commit>" (SampleKit.header). When the runner
does not pass -Pandroid.testInstrumentationRunnerArguments.pageArtifactSha, that line reads
sha=unknown and sha_source "not supplied", and the file is then indistinguishable from an artifact
written before the argument existed. Run 48404569314's raft dumps were read as a defect in the page
for a day on exactly that: a missing file and a file that cannot name its tree look the same in a
folder listing.

Locally the value is legitimately unknown, so this check passes outside CI. In CI it never is:
GITHUB_SHA is set in every step, so unknown means the argument did not reach the device.

A file without a header is skipped rather than failed: what a page owes is the page contract's
question (tools/ci/page-artifact-contract.txt), not this one's.
"""
from __future__ import annotations

import os
import sys
from pathlib import Path

HEADER_BYTES = 512
MAX_READ_BYTES = 256 * 1024


def main() -> int:
    roots = [Path(a) for a in sys.argv[1:]]
    if not roots:
        print("usage: check-sample-sha.py <dir> [<dir>...]", file=sys.stderr)
        return 2
    if os.environ.get("GITHUB_ACTIONS") != "true":
        print("OK: not a CI run; sha=unknown is allowed here")
        return 0

    named = 0
    unknown: list[str] = []
    for root in roots:
        if not root.is_dir():
            print(f"::error::nothing to check: {root} is not a directory", file=sys.stderr)
            return 2
        for path in sorted(root.rglob("*")):
            if not path.is_file() or path.stat().st_size > MAX_READ_BYTES:
                continue
            with path.open("r", encoding="utf-8", errors="ignore") as handle:
                head = handle.read(HEADER_BYTES)
            if not head.startswith("# sha="):
                continue
            named += 1
            if head.startswith("# sha=unknown"):
                unknown.append(str(path))

    if unknown:
        for path in unknown[:20]:
            print(f"::error::artifact records sha=unknown: {path}", file=sys.stderr)
        print(
            f"FAIL: {len(unknown)} of {named} artifact(s) record sha=unknown: the run did not pass "
            "pageArtifactSha (GITHUB_SHA), so nothing in this artifact can be tied to the commit it "
            "came from",
            file=sys.stderr,
        )
        return 1
    print(f"OK: {named} artifact(s) name their commit; none records sha=unknown")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
