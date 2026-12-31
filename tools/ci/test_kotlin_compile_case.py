#!/usr/bin/env python3
"""The compile gate's own cases: it compiles, it fails on a compile error, and it refuses with no toolchain.

A gate that reports success without compiling is the defect this one exists to close, so the three outcomes are
held here rather than trusted: a tree whose wrapper succeeds passes, a tree whose wrapper prints a Kotlin error
fails, and a tree with no wrapper refuses instead of passing. Each tree is a throwaway directory with a stub
`gradlew`, which is also why the gate takes --root.

usage: python3 tools/ci/test_kotlin_compile_case.py
"""
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
GATE = ROOT / "tools/guards/kotlin_compile.py"


def tree(wrapper_body):
    """A throwaway tree with the given stub wrapper, or no wrapper when the body is None."""
    path = Path(tempfile.mkdtemp(prefix="kotlin-compile-case-"))
    if wrapper_body is not None:
        wrapper = path / "gradlew"
        wrapper.write_text("#!/bin/sh\n" + wrapper_body, encoding="utf-8")
        wrapper.chmod(0o755)
    return path


def run(root):
    result = subprocess.run([sys.executable, str(GATE), "--root", str(root)],
                            capture_output=True, text=True)
    return result.returncode, (result.stdout or "") + (result.stderr or "")


def main():
    cases = []
    root = tree('echo "BUILD SUCCESSFUL"\nexit 0\n')
    cases.append(("a tree that compiles passes", run(root), 0, "kotlin compiles"))
    root = tree('echo "e: file:///x/App.kt:1:1 expecting a declaration"\nexit 1\n')
    cases.append(("a compile error fails the gate", run(root), 1, "does not compile"))
    root = tree('echo "Unable to download toolchain matching the requirements"\nexit 1\n')
    cases.append(("a missing toolchain refuses rather than passes", run(root), 1, "cannot prove"))
    root = tree(None)
    cases.append(("no wrapper refuses rather than passes", run(root), 1, "no gradlew"))

    failed = 0
    for name, (code, output), want_code, want_text in cases:
        ok = code == want_code and want_text in output
        print(f"{'ok  ' if ok else 'FAIL'}  {name}")
        if not ok:
            failed += 1
            print(f"      exit {code} (wanted {want_code}), output: {output.strip()[:400]}")
    if failed:
        print(f"kotlin-compile case: {failed} of {len(cases)} failed")
        return 1
    print(f"kotlin-compile case: {len(cases)} cases, all as expected")
    return 0


if __name__ == "__main__":
    sys.exit(main())
