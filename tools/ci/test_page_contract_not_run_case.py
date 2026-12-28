#!/usr/bin/env python3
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
import re
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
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

    # The real contract, against the real matrix: a page carries the marker exactly when no matrix entry runs
    # it. The expected set used to be a hardcoded list of four, which is the same shape as the defect this row
    # exists to remove - a check whose answer is written next to it rather than read from the thing it checks.
    # It is now derived: contract pages minus PAGES, and a page the matrix runs with no contract line is named
    # here because it would exit 6 at run time with nothing having said so before the run.
    marked = []
    contract_pages = []
    for line in CONTRACT.read_text(encoding="utf-8").splitlines():
        s = line.strip()
        if not s or s.startswith("#"):
            continue
        fields = s.split()
        contract_pages.append(fields[0])
        if len(fields) > 1 and fields[1] == "NOT-RUN":
            marked.append(fields[0])
    workflow = (ROOT / ".github" / "workflows" / "page-artifacts.yml").read_text(encoding="utf-8")
    pages_line = next((l for l in workflow.splitlines() if 'PAGES="' in l), "")
    pages = pages_line.split('PAGES="', 1)[1].split('"', 1)[0].split() if pages_line else []
    if not pages:
        failures.append("could not read PAGES= from .github/workflows/page-artifacts.yml")
    expected = [p for p in contract_pages if p not in pages]
    if sorted(marked) != sorted(expected):
        failures.append("the marked pages are %s; the pages no matrix entry runs are %s"
                        % (sorted(marked), sorted(expected)))
    undeclared = [p for p in pages if p not in contract_pages]
    if undeclared:
        failures.append("the matrix runs pages with no contract line (exit 6 at run time): %s" % sorted(undeclared))

    # The hole in "marked == contract - PAGES": it is satisfied by a page that is in neither file. The app owns
    # one enumerable set of design pages - the modules its own hub draws - so that set is asked here: every
    # DesignModuleItem in HomeScreen.kt must have a contract line, which is what makes a new module cost a line
    # rather than nothing. It does not close the hole for pages reached from somewhere other than the hub
    # (wind_load, concrete_mix, the plan screens, the beam variants), and nothing in the app enumerates those.
    hub = (ROOT / "app/src/main/java/com/civileg/app/ui/compose/screens/HomeScreen.kt").read_text(encoding="utf-8")
    hub_ids = re.findall(r"DesignModuleItem\(\s*AppScreen\.\w+,\s*R\.string\.home_([a-z0-9_]+)", hub)
    if not hub_ids:
        failures.append("could not read the hub's design modules from HomeScreen.kt")
    # home_stair is the one hub id whose page id differs: the page is "stairs".
    alias = {"stair": "stairs"}
    hub_pages = [alias.get(h, h) for h in hub_ids]
    hub_undeclared = [p for p in hub_pages if p not in contract_pages]
    if hub_undeclared:
        failures.append("the app's hub draws design modules with no contract line: %s" % sorted(hub_undeclared))

    for f in failures:
        print("FAIL " + f)
    print("page contract NOT-RUN case test: " + ("OK" if not failures else "%d failed" % len(failures)))
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
