#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""Case test for the NOT-RUN marker in tools/ci/page-artifact-contract.txt.

A page whose line is complete and whose case no matrix entry runs reads exactly like a page that passes: the
line says what the page owes, nothing compares it, and nothing in the run says so. The marker makes that
visible in the one place the run already reads - run-page-artifacts.sh asks the contract what the page owes -
so a page marked NOT-RUN is refused instead of quietly judged on files nobody produced.

This test runs the real block out of run-page-artifacts.sh, not a copy of its logic: it cuts the text from the
CONTRACT assignment to the end of the NOT-RUN case and sources it with PAGE set. If that block is edited, this
test reads the edit.

Run: python3 tools/ci/test_page_contract_not_run_case.py
"""

from pathlib import Path
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
RUNNER = HERE / "run-page-artifacts.sh"
CONTRACT = HERE / "page-artifact-contract.txt"


def contract_block() -> str:
    """The contract section of the runner, from the CONTRACT assignment to the end of the NOT-RUN case."""
    text = RUNNER.read_text(encoding="utf-8")
    start = text.index('CONTRACT="tools/ci/page-artifact-contract.txt"')
    marker = text.find('*" NOT-RUN "*)', start)
    if marker < 0:
        return ""  # the runner does not read the marker at all, which is the failure this test exists for
    end = text.index("\nesac\n", marker) + len("\nesac\n")
    return text[start:end]


def run(page: str, cwd: Path):
    script = contract_block()
    if not script:
        return "CONTRACT_CODE=unread: the runner has no NOT-RUN case"
    probe = ("set +e\nOUT=/tmp/none\nPAGE=%s\n%s\necho \"CONTRACT_CODE=$CONTRACT_CODE\"\n"
             "echo \"REQUIRED=[$REQUIRED]\"\n" % (page, script))
    done = subprocess.run(["bash", "-c", probe], cwd=cwd, capture_output=True, text=True)
    return done.stdout + done.stderr


def main() -> int:
    failures = []
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        (root / "tools" / "ci").mkdir(parents=True)
        # The runner reads the contract relative to its working directory.
        (root / "tools" / "ci" / "page-artifact-contract.txt").write_text(
            "# a page no run reaches\n"
            "never_run    NOT-RUN 01-page.png 02-report.pdf 01-page.txt\n"
            "runs        01-page.png 02-report.pdf 01-page.txt\n",
            encoding="utf-8")
        out = run("never_run", root)
        if "CONTRACT_CODE=6" not in out:
            failures.append("a NOT-RUN page was not refused: " + out.strip())
        if "declared NOT-RUN" not in out:
            failures.append("the refusal does not say why: " + out.strip())
        if "01-page.png 02-report.pdf 01-page.txt" not in out:
            failures.append("the marker is not stripped from the file list: " + out.strip())
        out = run("runs", root)
        if "CONTRACT_CODE=0" not in out:
            failures.append("a page with no marker was refused: " + out.strip())

    # The real contract: the four pages no matrix entry runs carry the marker, and every other page does not.
    marked = []
    for line in CONTRACT.read_text(encoding="utf-8").splitlines():
        s = line.strip()
        if not s or s.startswith("#"):
            continue
        fields = s.split()
        if len(fields) > 1 and fields[1] == "NOT-RUN":
            marked.append(fields[0])
    expected = ["wall_opening", "quality_engineer", "advanced_design", "plan2d_section"]
    if sorted(marked) != sorted(expected):
        failures.append("the marked pages are %s, expected %s" % (sorted(marked), sorted(expected)))

    for f in failures:
        print("FAIL " + f)
    print("page contract NOT-RUN case test: " + ("OK" if not failures else "%d failed" % len(failures)))
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
