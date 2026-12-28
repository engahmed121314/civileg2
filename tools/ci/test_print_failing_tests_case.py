#!/usr/bin/env python3
"""print-failing-tests.py must name a failure from any module that runs unit tests.

It read `app/build/test-results` only, so a red test in :core:calculations - the
module that holds the engine tests - printed "(0 failing of N tests)" and named
nothing. This runs the script against a temporary tree with one failing library
test and one passing app test, and requires the library failure to be named.

Run: python3 tools/ci/test_print_failing_tests_case.py
"""
import subprocess
import sys
import tempfile
from pathlib import Path

SCRIPT = Path(__file__).with_name("print-failing-tests.py")

APP_XML = """<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="com.civileg.app.ExampleTest" tests="1" failures="0" errors="0">
  <testcase classname="com.civileg.app.ExampleTest" name="passes"/>
</testsuite>
"""

CORE_XML = """<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="com.civileg.core.calculations.ECPBeamTest" tests="1" failures="1" errors="0">
  <testcase classname="com.civileg.core.calculations.ECPBeamTest" name="goldenVector">
    <failure message="expected:&lt;120.0&gt; but was:&lt;118.4&gt;">java.lang.AssertionError: expected:&lt;120.0&gt; but was:&lt;118.4&gt;
	at com.civileg.core.calculations.ECPBeamTest.goldenVector(ECPBeamTest.kt:42)</failure>
  </testcase>
</testsuite>
"""


def write(root: Path, rel: str, text: str) -> None:
    path = root / rel
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")


def run(root: Path) -> str:
    done = subprocess.run([sys.executable, str(SCRIPT)], cwd=root, capture_output=True, text=True)
    if done.returncode != 0:
        raise SystemExit(f"print-failing-tests.py exited {done.returncode}: {done.stderr.strip()[:300]}")
    return done.stdout


def main():
    failures = []
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        write(root, "app/build/test-results/testFreeDebugUnitTest/TEST-app.xml", APP_XML)
        write(root, "core/calculations/build/test-results/testDebugUnitTest/TEST-core.xml", CORE_XML)
        out = run(root)
        if "FAILED com.civileg.core.calculations.ECPBeamTest.goldenVector" not in out:
            failures.append(f"a failing library test must be named; got: {out.strip()[:300]}")
        if "(1 failing of 2 tests)" not in out:
            failures.append(f"the totals must count both modules; got: {out.strip()[:300]}")

    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        write(root, "core/calculations/build/test-results/testDebugUnitTest/TEST-core.xml", CORE_XML)
        out = run(root)
        if "FAILED com.civileg.core.calculations.ECPBeamTest.goldenVector" not in out:
            failures.append(f"a tree with only library results must be read; got: {out.strip()[:300]}")

    with tempfile.TemporaryDirectory() as tmp:
        # Raw subprocess, not run(): an empty tree is now a failure (see the case below), and run() treats a
        # non-zero exit as a broken case rather than as the thing under test.
        done = subprocess.run([sys.executable, str(SCRIPT)], cwd=tmp, capture_output=True, text=True)
        if "no JUnit XML" not in done.stdout:
            failures.append(f"an empty tree must say so; got: {done.stdout.strip()[:300]}")

    # No result file is not a pass. The step runs with if: always(), so a build that died before the test tasks
    # wrote anything used to print "the test tasks wrote no results" and exit 0 inside a red job.
    with tempfile.TemporaryDirectory() as tmp:
        done = subprocess.run([sys.executable, str(SCRIPT)], cwd=tmp, capture_output=True, text=True)
        if done.returncode != 1:
            failures.append(f"a tree with no results must exit 1, not {done.returncode}; got: {done.stdout.strip()[:300]}")
        if "no evidence the tests ran" not in done.stdout:
            failures.append(f"the no-results message must say what it means; got: {done.stdout.strip()[:300]}")

    if failures:
        print("print-failing-tests case test: FAILED")
        for f in failures:
            print("  " + f)
        return 1
    print("print-failing-tests case test: OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
