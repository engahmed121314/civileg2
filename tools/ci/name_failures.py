#!/usr/bin/env python3
"""Name what failed in a red unit-test run, in the log and on the check run.

A red Unit Tests job used to carry one line: "Process completed with exit code 1".
A lane that cannot build locally - which is every lane - had to ask someone with
artifact access which test failed, and when the failure was a compile error there
was no test to name at all, only a Kotlin file and a line.

This reads two things and prints them in the order a reader needs them:

  1. compile errors, as "file:line:col  message", taken from the Gradle log
     ("e: file:///home/runner/work/<repo>/<repo>/app/src/...kt:898:20 message");
  2. failing tests, as "Class#test  message", taken from the JUnit XML Gradle
     writes to app/build/test-results/**/TEST-*.xml.

Every finding is printed as a plain line first, because annotations are easy to
miss in a long log, and then as one ::error:: annotation so it lands on the check
run itself. When GITHUB_STEP_SUMMARY is set the same list goes to the run summary.

Reporting only. It never decides the job's verdict: the workflow runs it with
if: failure() and continue-on-error, and this script exits 0 whatever it finds.
"""

import glob
import os
import re
import sys
import xml.etree.ElementTree as ET

MAX_ANNOTATIONS = 50

# e: file:///home/runner/work/civileg2/civileg2/app/src/test/java/.../X.kt:898:20 Unresolved reference 'y'.
COMPILE = re.compile(r"^e: file:///(?:.*?/)?(app/src/[^:]+):(\d+):(\d+) (.*)$")


def compile_errors(log_path):
    out = []
    if not log_path or not os.path.exists(log_path):
        return out
    with open(log_path, errors="replace") as handle:
        for raw in handle:
            line = raw.strip()
            # The log is timestamped and colour-escaped by the runner; strip both.
            line = re.sub(r"^\d{4}-\d{2}-\d{2}T[\d:.]+Z ", "", line)
            line = re.sub(r"\x1b\[[0-9;]*m", "", line)
            m = COMPILE.match(line)
            if m:
                out.append(("%s:%s:%s" % (m.group(1), m.group(2), m.group(3)), m.group(4).strip()))
    return out


def test_failures(results_dir):
    out = []
    for path in sorted(glob.glob(os.path.join(results_dir, "**", "TEST-*.xml"), recursive=True)):
        try:
            root = ET.parse(path).getroot()
        except Exception:
            continue
        for case in root.iter("testcase"):
            for bad in list(case.findall("failure")) + list(case.findall("error")):
                message = (bad.get("message") or bad.text or "").strip()
                first = message.splitlines()[0] if message else "failed"
                out.append(("%s#%s" % (case.get("classname"), case.get("name")), first))
    return out


def emit(title, items, kind):
    if not items:
        return []
    lines = ["", "%s (%d):" % (title, len(items))]
    for where, message in items:
        lines.append("  %s  %s" % (where, message))
    print("\n".join(lines))
    annotations = []
    for where, message in items[:MAX_ANNOTATIONS]:
        text = message.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
        subject = where.replace("%", "%25").replace(",", "%2C").replace(":", "%3A")
        annotations.append("::error title=%s,file=%s::%s" % (kind, subject, text))
    if len(items) > MAX_ANNOTATIONS:
        annotations.append("::notice::%d more not annotated; the log lists all of them" % (len(items) - MAX_ANNOTATIONS))
    return annotations


def main():
    log_path = sys.argv[1] if len(sys.argv) > 1 else "/tmp/unit-tests.log"
    results_dir = sys.argv[2] if len(sys.argv) > 2 else "app/build/test-results"
    compile_out = compile_errors(log_path)
    tests_out = test_failures(results_dir)
    annotations = emit("Compile errors", compile_out, "compile") + emit("Failing tests", tests_out, "test")
    if not compile_out and not tests_out:
        print("No compile error and no failing test case was found in the log or the JUnit XML.")
    for line in annotations:
        print(line)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        try:
            with open(summary, "a") as handle:
                handle.write("## What failed\n\n")
                if not compile_out and not tests_out:
                    handle.write("No compile error and no failing test case was found.\n")
                for title, items in (("Compile errors", compile_out), ("Failing tests", tests_out)):
                    if not items:
                        continue
                    handle.write("**%s (%d)**\n\n```\n" % (title, len(items)))
                    for where, message in items:
                        handle.write("%s  %s\n" % (where, message))
                    handle.write("```\n\n")
        except Exception:
            pass
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as exc:  # never turn a red run into a differently-broken one
        print("name_failures.py could not report: %r" % (exc,))
        sys.exit(0)
