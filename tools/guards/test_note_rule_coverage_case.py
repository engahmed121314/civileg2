#!/usr/bin/env python3
"""The note-rule guard's own test: a rule that matches nothing must fail, and one that matches must not.

Both cases run the real guard in a temporary repo layout, so this test fails if the guard is ever made to
pass over a dead rule or to fail over a live one.
"""
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
GUARD = os.path.join(HERE, "note_rule_coverage.py")
RULES = "app/src/main/java/com/civileg/app/ui/compose/components/LocalizedEngineNotes.kt"
ENGINE = "core/calculations/src/main/kotlin/Engine.kt"


def build(tmp, pattern, note_literal):
    rules = os.path.join(tmp, RULES)
    os.makedirs(os.path.dirname(rules), exist_ok=True)
    with open(rules, "w", encoding="utf-8") as f:
        f.write('package x\n\ninternal class NoteRule(val regex: Regex, val resId: Int)\n\n'
                'internal val noteRules: List<NoteRule> = listOf(\n'
                '    NoteRule(Regex("""%s"""), R.string.note_case),\n)\n' % pattern)
    engine = os.path.join(tmp, ENGINE)
    os.makedirs(os.path.dirname(engine), exist_ok=True)
    with open(engine, "w", encoding="utf-8") as f:
        f.write('package y\n\nfun n() { val a = "%s" }\n' % note_literal)


def run(tmp):
    return subprocess.run([sys.executable, GUARD], cwd=tmp, capture_output=True, text=True)


def main():
    failures = []
    tmp = tempfile.mkdtemp()
    try:
        build(tmp, r"^a note no engine writes$", "a note an engine writes")
        r = run(tmp)
        if r.returncode != 1 or "DEAD" not in r.stdout:
            failures.append("a dead rule did not fail the guard (exit %d): %s" % (r.returncode, r.stdout))
    finally:
        shutil.rmtree(tmp, ignore_errors=True)

    tmp = tempfile.mkdtemp()
    try:
        build(tmp, r"^a note an engine writes$", "a note an engine writes")
        r = run(tmp)
        if r.returncode != 0:
            failures.append("a live rule failed the guard (exit %d): %s" % (r.returncode, r.stdout))
    finally:
        shutil.rmtree(tmp, ignore_errors=True)

    for f in failures:
        print("FAIL " + f)
    if failures:
        return 1
    print("note-rule guard case test: dead rule fails, live rule passes")
    return 0


if __name__ == "__main__":
    sys.exit(main())
