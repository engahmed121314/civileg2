#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""Case test for the failed_steps line in result.txt.

Run 4e3d13f0f on the retaining wall failed, and result.txt still said failed_steps=none. The failure was in
failures.txt ("PDF: not a readable PDF (bytes=8191, pages=0)") while the summary the gate reads reported no
failed step at all, with test_exit=1 and exit=2 sitting beside it. The exit code knew and the summary did not,
which is the fake green in its other direction: a reader who opens result.txt without the exit code is told the
page passed every step.

The cause is that failed_steps was taken only from the FAILED-<step>.txt files a thrown step writes. A case can
record a failure with k.failures += "..." after its step has returned - PageArtifactTest does exactly that for the
PDF check - and then nothing threw, no FAILED- file exists, and the summary says none.

So the subjects come from failures.txt as well. This test runs the real block out of run-page-artifacts.sh rather
than a copy of its logic: it cuts the text from the FAILED_STEPS assignment to the clocks section and sources it
with OUT set. If that block is edited, this test reads the edit.

Run: python3 tools/ci/test_page_result_failed_steps_case.py
"""

from pathlib import Path
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
RUNNER = HERE / "run-page-artifacts.sh"


def failed_steps_block() -> str:
    """The failed-steps section of the runner, from the FAILED_STEPS assignment to the clocks section."""
    text = RUNNER.read_text(encoding="utf-8")
    start = text.index('FAILED_STEPS=""')
    end = text.index("# The device's own clocks", start)
    block = text[start:end]
    if "FAILURE_SUBJECTS" not in block:
        raise AssertionError("the block no longer reads failures.txt: failed_steps can say none over a real failure")
    return block


def run(block: str, files: dict) -> tuple:
    """failed_steps and the failure count for one artifact directory holding `files`."""
    with tempfile.TemporaryDirectory() as out:
        for name, body in files.items():
            (Path(out) / name).write_text(body, encoding="utf-8")
        script = "set -e\nOUT=%s\n%s\necho \"RESULT=${FAILED_STEPS:-none}|${FAILURE_COUNT}\"\n" % (out, block)
        done = subprocess.run(["bash", "-c", script], capture_output=True, text=True)
        if done.returncode != 0:
            raise AssertionError("the block exited %d: %s" % (done.returncode, done.stderr))
        line = [l for l in done.stdout.splitlines() if l.startswith("RESULT=")][-1]
        steps, count = line[len("RESULT="):].split("|")
        return steps or "none", count


def main() -> int:
    block = failed_steps_block()
    failures = []
    cases = [
        (
            "a failure recorded after its step returned",
            {"failures.txt": "PDF: not a readable PDF (bytes=8191, pages=0)\n"},
            "PDF",
            "1",
        ),
        (
            "a thrown step and a separate failure",
            {
                "failures.txt": "STEP 2-design: AssertionError: nope\nPDF: not a readable PDF (bytes=1, pages=0)\n",
                "FAILED-2-design.txt": "x",
                "FAILED-2-design.png": "x",
            },
            "2-design,PDF",
            "2",
        ),
        (
            "a thrown step that also wrote its failure line, named once",
            {"failures.txt": "STEP 2-design: AssertionError: nope\n", "FAILED-2-design.txt": "x"},
            "2-design",
            "1",
        ),
        (
            "a page that failed nothing",
            {"failures.txt": "none\n"},
            "none",
            "0",
        ),
        (
            # The beam run 51926507982, as it was: six header lines, three entries. The count read 9 and failed_steps
            # began with "# artifact=failures.txt", because every non-empty line was counted and read as a subject.
            "three entries under the file's own header block",
            {
                "failures.txt": (
                    "# sha=ea46c6682ce0c6e49c10ada5ee0da4d18868fafa\n"
                    "# sha_source=instrumentation argument pageArtifactSha\n"
                    "# artifact=failures.txt\n"
                    "# folder=page/beam\n"
                    "# captured_ms=1798277132217\n"
                    "# device=Google sdk_gphone64_x86_64 sdk=33 density=420\n"
                    "HEAL: the heal ran 1 time(s) on beam and the case is no longer on that page\n"
                    "INPUT CHANGE: the row 'x' unchanged when span went 5.0 -> 6.0 (before=2\u00d812, after=2\u00d812)\n"
                    "INPUT CHANGE: the row 'y' unchanged when span went 5.0 -> 6.0 (before=a, after=a)\n"
                ),
            },
            "HEAL,INPUT CHANGE",
            "3",
        ),
        (
            # A header block and nothing else: the file was written, no failure was recorded, and the count must be 0
            # rather than the six lines of its own provenance.
            "a header block with no entries",
            {"failures.txt": "# sha=abc\n# folder=page/beam\n"},
            "none",
            "0",
        ),
    ]
    for name, files, want_steps, want_count in cases:
        steps, count = run(block, files)
        if steps != want_steps:
            failures.append("%s: failed_steps=%s, expected %s" % (name, steps, want_steps))
        if count != want_count:
            failures.append("%s: failures=%s, expected %s" % (name, count, want_count))

    for f in failures:
        print("FAIL " + f)
    print("page result failed_steps case test: " + ("OK" if not failures else "%d failed" % len(failures)))
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
