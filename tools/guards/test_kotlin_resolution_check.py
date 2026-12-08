#!/usr/bin/env python3
"""Test for kotlin_resolution_check.py: the guard must fail when a changed file does not resolve.

A guard nobody has seen fail is a guard nobody has seen work, so every case here drives the guard
against a throwaway repository and asserts the exit code AND the message, including the file and line
for a failure. The cases are the shapes that actually went red on this repo's branches:

  clean              a changed file that resolves passes
  unknown name       a name declared nowhere fails, with file and line
  extra argument     a call with an argument the callee does not declare fails (the shape of the
                     parameter added to a private function and passed from four call sites)
  missing sibling    a reference to a class declared in another package is a BLIND SPOT and passes,
                     which is the stated limit of the guard, printed rather than swallowed
  nothing examined   an empty change list refuses to pass

Run: python3 tools/guards/test_kotlin_resolution_check.py
Needs a kotlinc; set KOTLINC or leave the harness copy at /tmp/kc/kotlinc/bin/kotlinc. No kotlinc is
a test failure, not a skip: a test that skips proves nothing about the guard.
"""
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

GUARD = str(Path(__file__).with_name("kotlin_resolution_check.py"))


def kotlinc():
    for candidate in (os.environ.get("KOTLINC"), "/tmp/kc/kotlinc/bin/kotlinc"):
        if candidate and os.path.isfile(candidate) and os.access(candidate, os.X_OK):
            return candidate
    found = shutil.which("kotlinc")
    if found:
        return found
    raise AssertionError("no kotlinc found: set KOTLINC or run tools/harness/beam-harness.sh setup")


def repo_with(files):
    root = Path(tempfile.mkdtemp(prefix="kotlin-resolution-test-"))
    for rel, body in files.items():
        p = root / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(body, encoding="utf-8")
    return root


def run(repo, changed):
    cmd = [sys.executable, GUARD, "--repo", str(repo), "--kotlinc", kotlinc(),
           "--timeout", "100", "--files"] + list(changed)
    p = subprocess.run(cmd, capture_output=True, text=True)
    return p.returncode, p.stdout + p.stderr


CLEAN = '''package demo

class Engine {
    fun wu(dead: Double, live: Double): Double = 1.4 * dead + 1.6 * live
}
'''


class KotlinResolutionGuardTest(unittest.TestCase):

    def test_clean_change_passes(self):
        repo = repo_with({"app/src/main/java/demo/Engine.kt": CLEAN})
        code, out = run(repo, ["app/src/main/java/demo/Engine.kt"])
        self.assertEqual(0, code, out)
        self.assertIn("kotlin resolution: PASS", out)

    def test_name_declared_nowhere_fails_with_file_and_line(self):
        repo = repo_with({"app/src/main/java/demo/Engine.kt": CLEAN.replace(
            "1.4 * dead + 1.6 * live", "1.4 * dead + gravity.loadFactorLive * live")})
        code, out = run(repo, ["app/src/main/java/demo/Engine.kt"])
        self.assertEqual(1, code, out)
        self.assertIn("FAIL  app/src/main/java/demo/Engine.kt:4:", out)
        self.assertIn("unresolved reference", out)

    def test_extra_argument_fails(self):
        repo = repo_with({
            "app/src/main/java/demo/Engine.kt": CLEAN,
            "app/src/main/java/demo/Caller.kt": '''package demo

object Caller {
    fun run(): Double = Engine().wu(10.0, 5.0, 1.0)
}
''',
        })
        code, out = run(repo, ["app/src/main/java/demo/Caller.kt"])
        self.assertEqual(1, code, out)
        self.assertIn("FAIL  app/src/main/java/demo/Caller.kt:4:", out)

    def test_missing_sibling_is_a_printed_blind_spot(self):
        repo = repo_with({
            "app/src/main/java/far/Far.kt": '''package far

class Far
''',
            "app/src/main/java/demo/Uses.kt": '''package demo

import far.Far

class Uses {
    fun f(): Far = Far()
}
''',
        })
        code, out = run(repo, ["app/src/main/java/demo/Uses.kt"])
        self.assertEqual(0, code, out)
        self.assertIn("BLIND SPOT", out)
        self.assertIn("app/src/main/java/far/Far.kt", out)

    def test_external_dependency_is_a_printed_blind_spot(self):
        repo = repo_with({"app/src/main/java/demo/Reporter.kt": '''package demo

import com.itextpdf.kernel.pdf.PdfDocument

class Reporter {
    fun f(p: PdfDocument) = p.close()
}
'''})
        code, out = run(repo, ["app/src/main/java/demo/Reporter.kt"])
        self.assertEqual(0, code, out)
        self.assertIn("BLIND SPOT", out)
        self.assertIn("com.itextpdf.", out)

    def test_nothing_examined_refuses_to_pass(self):
        repo = repo_with({"app/src/main/java/demo/Engine.kt": CLEAN})
        code, out = run(repo, [])
        self.assertEqual(2, code, out)
        self.assertIn("NOTHING EXAMINED", out)


if __name__ == "__main__":
    unittest.main(verbosity=2)
