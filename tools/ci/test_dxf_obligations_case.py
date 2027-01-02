#!/usr/bin/env python3
"""Case test for tools/ci/check-dxf-obligations.py.

The guard exists because the pages that owe no drawing are kept twice: in tools/ci/page-artifact-contract.txt, which
the workflow reads, and in PageArtifactTest.pagesOwingNoDxf, which the device case reads because it cannot see the
repository. A test that only ran the guard over the real tree would be green today and would still be green on the day
the two lists disagree, if the disagreement happened to be one the tree already carries - so this test builds the
disagreements in a temporary tree and asserts the guard names them.

What each case is for:

  1. agreement passes - otherwise every case below proves nothing about a working guard.
  2. a page the case excuses while its contract line asks for the drawing fails, and the page is named. This is the
     silent direction: the case skips a file the contract requires.
  3. a page whose contract line omits the drawing and which the case does not excuse fails, and the page is named.
     This is the direction that was live: concrete_mix, run 53276953745.
  4. a case file with no declaration is not an agreement - a renamed property would otherwise pass by having nothing
     to compare.
  5. a missing contract is not an agreement, for the same reason.
  6. the real tree agrees, so the guard is not red on the branch that adds it and a future drift is the guard's find
     rather than its baseline.

Run: python3 tools/ci/test_dxf_obligations_case.py
"""

import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
GUARD = HERE / "check-dxf-obligations.py"

CONTRACT = Path("tools/ci/page-artifact-contract.txt")
CASE = Path("app/src/androidTest/java/com/civileg/app/PageArtifactTest.kt")

CONTRACT_TEXT = """\
# what each page owes
obliged      01-page.png 02-report.pdf 03-drawing.dxf 01-page.txt
draws_none   01-page.png 02-report.pdf 01-page.txt
"""

CASE_TEMPLATE = """\
class PageArtifactTest {
    private val pagesOwingNoDxf: Set<String> = %s

    private fun verdict() = sheet.verdict(offered, why, id !in pagesOwingNoDxf, paths)
}
"""


def build(root, contract_text=CONTRACT_TEXT, kotlin_text=None):
    (root / CONTRACT).parent.mkdir(parents=True, exist_ok=True)
    (root / CASE).parent.mkdir(parents=True, exist_ok=True)
    if contract_text is not None:
        (root / CONTRACT).write_text(contract_text, encoding="utf-8")
    if kotlin_text is not None:
        (root / CASE).write_text(kotlin_text, encoding="utf-8")


def run(root):
    done = subprocess.run([sys.executable, str(GUARD), str(root)], capture_output=True, text=True)
    return done.returncode, done.stdout + done.stderr


def main():
    failures = []
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)

        # 1. agreement
        build(root, kotlin_text=CASE_TEMPLATE % 'setOf("draws_none")')
        code, out = run(root)
        if code != 0:
            failures.append("agreement was not accepted: exit %d %s" % (code, out.strip()))

        # 2. the case excuses a page the contract obliges
        build(root, kotlin_text=CASE_TEMPLATE % 'setOf("draws_none", "obliged")')
        code, out = run(root)
        if code != 1:
            failures.append("a page the case excuses and the contract obliges was not refused: exit %d %s"
                            % (code, out.strip()))
        if "obliged" not in out:
            failures.append("the disagreement does not name the page: " + out.strip())

        # 3. the contract excuses a page the case does not
        build(root, kotlin_text=CASE_TEMPLATE % 'setOf()')
        code, out = run(root)
        if code != 1:
            failures.append("a page whose contract line omits the drawing and which the case does not excuse was not"
                            " refused: exit %d %s" % (code, out.strip()))
        if "draws_none" not in out:
            failures.append("the disagreement does not name the page: " + out.strip())

        # 4. no declaration to read
        build(root, kotlin_text="class PageArtifactTest { private val x = 1 }\n")
        code, out = run(root)
        if code != 2:
            failures.append("a case file with no declaration was read as an agreement: exit %d %s"
                            % (code, out.strip()))

        # 5. no contract to read
        build(root, contract_text=None, kotlin_text=CASE_TEMPLATE % 'setOf("draws_none")')
        (root / CONTRACT).unlink(missing_ok=True)
        code, out = run(root)
        if code != 2:
            failures.append("a missing contract was read as an agreement: exit %d %s" % (code, out.strip()))

    # 6. the real tree, so the guard's own baseline is the repository it ships in.
    code, out = run(ROOT)
    if code != 0:
        failures.append("the real tree does not agree, so this branch would open with the guard red: " + out.strip())

    for f in failures:
        print("FAIL " + f)
    print("dxf obligations case test: " + ("OK" if not failures else "%d failed" % len(failures)))
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
