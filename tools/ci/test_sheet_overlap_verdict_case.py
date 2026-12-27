#!/usr/bin/env python3
"""Case test for the sheet-overlap verdict in run-page-artifacts.sh.

The checker answers a question about a file the page wrote: does any text land on other text. Its exit 1
used to turn a page red only when that page's contract line asked for 03-drawing.dxf, so a page that owes
only a report - plan2d today - had its stacks printed into 04-overlaps.txt and nothing failed. A file the
page wrote and a reader reads gets a verdict, whatever the contract line says about a drawing.

This runs the real block out of run-page-artifacts.sh rather than a copy of its logic: it cuts the text from
the `if [ "$EXIT_CODE" -eq 0 ]` that judges OVERLAP_EXIT to its closing `fi`, and sources it with the
variables the runner would have set. If that block is edited, this test reads the edit.

Run: python3 tools/ci/test_sheet_overlap_verdict_case.py
"""

from pathlib import Path
import subprocess
import sys

HERE = Path(__file__).resolve().parent
RUNNER = HERE / "run-page-artifacts.sh"


def verdict_block() -> str:
    """The OVERLAP_EXIT judgement in the runner, from its guard to its closing fi."""
    text = RUNNER.read_text(encoding="utf-8")
    start = text.index('if [ "$EXIT_CODE" -eq 0 ]; then\n  case "$OVERLAP_EXIT" in')
    end = text.index("\n  esac\nfi\n", start) + len("\n  esac\nfi\n")
    block = text[start:end]
    if "SHEET_VERDICT_PAGES" in block:
        raise AssertionError(
            "the verdict still reads SHEET_VERDICT_PAGES: a page that owes no drawing is excused its stacks again"
        )
    if 'case "$OVERLAP_EXIT" in' not in block:
        raise AssertionError("the block no longer judges OVERLAP_EXIT")
    return block


def run(block: str, page: str, overlap: str, excused: int = 0, control: str = "absent") -> int:
    script = (
        'EXIT_CODE=0\n'
        'PAGE=%s\n'
        'OVERLAP_EXIT=%s\n'
        'REPORT_EXCUSED=%d\n'
        'REPORT_CONTROL=%s\n'
        'GLYPH_EXIT=not-run\n'
        '%s\n'
        'echo "RESULT=${EXIT_CODE}"\n'
    ) % (page, overlap, excused, control, block)
    done = subprocess.run(["bash", "-c", script], capture_output=True, text=True)
    if done.returncode != 0:
        raise AssertionError("the block exited %d: %s" % (done.returncode, done.stderr))
    line = [l for l in done.stdout.splitlines() if l.startswith("RESULT=")][-1]
    return int(line[len("RESULT="):])


def main() -> int:
    block = verdict_block()
    failures = []
    cases = [
        # The defect this test exists for: plan2d owes a report and no drawing, and its stacks were a warning.
        ("a page that owes only a report, with text stacked on it", "plan2d", "1", 1, "absent", 4),
        ("a page that owes a drawing, with text stacked on it", "beam", "1", 0, "not-stated", 4),
        ("a clean sheet", "beam", "0", 0, "not-stated", 0),
        ("a file nobody could read", "beam", "2", 0, "not-stated", 5),
        ("a code that is not a verdict", "beam", "not-run", 0, "not-stated", 5),
        # Unchanged: a page whose case proved it has no report control is not the "nobody read it" case.
        ("no file to check, and the page proved its excuse", "plan2d", "not-run", 1, "absent", 0),
    ]
    for name, page, overlap, excused, control, want in cases:
        got = run(block, page, overlap, excused, control)
        if got != want:
            failures.append("%s: expected exit %d, got %d" % (name, want, got))
    if failures:
        for f in failures:
            print("FAIL: " + f)
        return 1
    print("sheet overlap verdict case test: OK (%d cases)" % len(cases))
    return 0


if __name__ == "__main__":
    sys.exit(main())
