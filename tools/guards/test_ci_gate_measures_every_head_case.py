#!/usr/bin/env python3
"""Case test for ci_gate_measures_every_head.py - every way a green can stop meaning the jobs ran.

The guard reads a workflow file as text, so the thing worth testing is not that it parses YAML but
that each defect it claims to catch actually trips it, and that it fails when it cannot read what it
was pointed at. A guard that passes over a file it did not understand is the defect it exists for,
one level up.

The fixture is a small workflow with the same shape as android.yml: a pull_request trigger whose only
ignored path is .gitignore, two required jobs, a summary table, and a gate that needs both, loops over
both and treats anything but success or a replaced cancelled run as a failure. Each case edits one
line of it.

Run: python3 tools/guards/test_ci_gate_measures_every_head_case.py
"""
from pathlib import Path
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
GUARD = HERE / "ci_gate_measures_every_head.py"

WORKFLOW = """name: Fixture CI

on:
  push:
    branches: [ "master" ]
  pull_request:
    paths-ignore:
      - '.gitignore'
  workflow_dispatch:

jobs:
  compile:
    name: Compile (app + androidTest)
    runs-on: ubuntu-latest
    steps:
      - run: echo compile

  test:
    name: Unit Tests
    runs-on: ubuntu-latest
    needs: [compile]
    steps:
      - run: echo test

  summary:
    name: Build Summary
    if: always()
    needs: [compile, test]
    runs-on: ubuntu-latest
    steps:
      - run: echo summary

  gate:
    name: CI Gate
    if: always()
    needs: [compile, test]
    runs-on: ubuntu-latest
    steps:
      - name: Fail if any required job did not succeed
        run: |
          failed=""
          for entry in \\
            "compile|Compile (app + androidTest)|$COMPILE_RESULT" \\
            "test|Unit Tests|$TEST_RESULT"; do
            key="${entry%%|*}"
            rest="${entry#*|}"
            label="${rest%|*}"
            result="${rest##*|}"
            case "$result" in
              success) ;;
              cancelled)
                twin=$(gh api "repos/x/commits/$GITHUB_SHA/check-runs" 2>/dev/null | jq 'length' || echo "unknown")
                case "$twin" in
                  0) failed="$failed $key(cancelled with no green run of it on this head)" ;;
                  unknown) failed="$failed $key(cancelled; unreadable)" ;;
                  *) : ;;
                esac
                ;;
              *) failed="$failed $key=$result" ;;
            esac
          done
          if [ -n "$failed" ]; then
            exit 1
          fi
"""


def run_guard(root):
    return subprocess.run([sys.executable, str(GUARD), "--root", str(root)],
                          capture_output=True, text=True)


def main():
    checks = []
    failures = []

    def check(name, condition, detail=""):
        checks.append(name)
        print(("ok   " if condition else "FAIL ") + name + (("  [" + detail + "]") if not condition and detail else ""))
        if not condition:
            failures.append(name)

    def case(label, text, expect_exit_zero, must_say=None, write=True):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            if write:
                path = root / ".github" / "workflows" / "android.yml"
                path.parent.mkdir(parents=True)
                path.write_text(text, encoding="utf-8")
            done = run_guard(root)
            out = done.stdout + done.stderr
            check(label + ": exit " + ("0" if expect_exit_zero else "non-zero"),
                  (done.returncode == 0) == expect_exit_zero, "exit %d :: %s" % (done.returncode, out[-300:]))
            if must_say:
                check(label + ": the message names it", must_say in out, out[-300:])

    # 1. The shape the repository ships passes, and says what it measured.
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        path = root / ".github" / "workflows" / "android.yml"
        path.parent.mkdir(parents=True)
        path.write_text(WORKFLOW, encoding="utf-8")
        done = run_guard(root)
        check("the shipped shape passes", done.returncode == 0, done.stdout + done.stderr)
        check("it says how many jobs it read", "2 required job(s)" in done.stdout, done.stdout)

    # 2. A markdown-only change kept out of the run: the row that sat open for a month.
    case("a paths-ignore entry for markdown fails", WORKFLOW.replace(
        "      - '.gitignore'", "      - '.gitignore'\n      - '**.md'"), False, "**.md")

    # 3. The same hole through paths: rather than paths-ignore.
    case("a paths: entry fails too", WORKFLOW.replace(
        "    paths-ignore:\n      - '.gitignore'", "    paths:\n      - 'app/**'"), False, "app/**")

    # 5. A job in the file that the gate does not need: it can fail and the gate still passes.
    case("a job missing from needs fails", WORKFLOW.replace(
        "    needs: [compile, test]\n    runs-on: ubuntu-latest\n    steps:\n      - name: Fail if any required job",
        "    needs: [compile]\n    runs-on: ubuntu-latest\n    steps:\n      - name: Fail if any required job"),
         False, "does not need test")

    # 6. A job in needs that the gate never reads: the run reads green on five of six.
    case("a job in needs but not in the gate's loop fails", WORKFLOW.replace(
        '"compile|Compile (app + androidTest)|$COMPILE_RESULT" \\\n', ""), False,
         "never reads its result")

    # 7. A skipped job accepted as a pass.
    case("a skipped job accepted as a pass fails", WORKFLOW.replace(
        "              success) ;;", "              success) ;;\n              skipped) ;;"), False,
         "accepts a skipped job")

    # 8. A gate that only runs when its needs succeeded: a failed job leaves no gate at all.
    case("a gate without if: always() fails", WORKFLOW.replace(
        "    name: CI Gate\n    if: always()\n", "    name: CI Gate\n"), False, "runs only when its needs succeeded")

    # 9. A catch-all that does not set failed.
    case("a catch-all that does not fail fails", WORKFLOW.replace(
        '              *) failed="$failed $key=$result" ;;', "              *) : ;;"), False,
         "catch-all arm does not set failed")

    # 10. Nothing to read is not a pass.
    case("a missing workflow file fails", "", False, "no workflow file", write=False)

    # 11. A workflow with no gate job: nothing decides whether a head is safe to press.
    case("a workflow with no gate job fails", WORKFLOW.replace("    name: CI Gate", "    name: Gate"), False,
         "no job named 'CI Gate'")

    # 12. A workflow that does not trigger on pull_request.
    case("a workflow with no pull_request trigger fails",
         WORKFLOW.replace("  pull_request:\n    paths-ignore:\n      - '.gitignore'\n", ""), False,
         "no pull_request trigger")

    # 13. A reformat is not a failure. Each of these keeps the trigger correct and must pass, because the
    # first person to reformat android.yml deletes a guard that goes red on a comment rather than debug it.
    case("a comment added above and inside the trigger passes",
         WORKFLOW.replace("on:\n", "# a note for the next reader\non:\n", 1)
                 .replace("  pull_request:\n", "  # every PR, including stacked ones\n  pull_request:\n", 1), True)

    case("paths-ignore written as an inline list passes",
         WORKFLOW.replace("    paths-ignore:\n      - '.gitignore'", "    paths-ignore: ['.gitignore']"), True)

    # The whole jobs: block moved two spaces right: the indent is read from the file, not assumed.
    lines = WORKFLOW.splitlines()
    at = lines.index("jobs:")
    reindented = lines[:at + 1] + [("  " + line if line.strip() else line) for line in lines[at + 1:]]
    case("a jobs block reindented by two spaces passes", "\n".join(reindented) + "\n", True)

    case("a gate job id renamed with its name kept passes",
         WORKFLOW.replace("\n  gate:\n    name: CI Gate", "\n  ci-gate:\n    name: CI Gate"), True)

    # 14. The repository's own workflow passes, so the guard is measuring the file it ships with.
    done = run_guard(ROOT)
    check("the repository's android.yml passes", done.returncode == 0, done.stdout + done.stderr)

    print()
    if failures:
        print("%d of %d checks failed: %s" % (len(failures), len(checks), ", ".join(failures)))
        return 1
    print("All %d checks pass." % len(checks))
    return 0


if __name__ == "__main__":
    sys.exit(main())
