#!/usr/bin/env python3
"""Pointed at a tree that holds nothing, a guard names the tree and fails - it does not pass, and it does not crash.

Four guards read the repository they live in and answered a tree that is not there in three different
wrong ways:

  no_arabic_in_exports            had no root parameter at all, so it could not be pointed anywhere and
                                  nobody could ask what it does with an empty tree. It printed
                                  "Checked 0 export writer(s)" and "SUCCESS".
  no_inline_utilization_divisions skipped a missing scan directory with `continue` and reported
                                  "0 site(s) in 0 file(s), none new".
  leading_operator_continuations  skipped a missing root with `continue` and reported "OK: no
                                  leading-operator continuations (0 line(s) ...)".
  contrast_check                  read three theme files with a bare read_text() and raised
                                  FileNotFoundError, so the log carried a stack frame instead of a
                                  finding; and its ratchet counted 0 colours in 0 files, which sits
                                  below the baseline and prints as BURN-DOWN.

Each case points the real script at a directory that is empty and at one that does not exist, and
requires exit 1 or 2 with the path named and no traceback. Each guard is also run against the real
tree and must still pass, so the refusal cannot be bought by failing always.

Run: python3 tools/guards/test_empty_tree_refusals_case.py
"""
import pathlib
import subprocess
import sys
import tempfile

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parents[1]

# name, arguments that point it at DIR, arguments that run it against the real tree
CASES = [
    ("no_arabic_in_exports", lambda d: [str(HERE / "no_arabic_in_exports.py"), "--root", d], []),
    ("no_inline_utilization_divisions", lambda d: [str(HERE / "no_inline_utilization_divisions.py"), "--root", d], []),
    ("leading_operator_continuations", lambda d: [str(HERE / "leading_operator_continuations.py"), d], []),
    ("contrast_check", lambda d: ["-I", str(HERE / "contrast_check.py"), d], ["-I", str(HERE / "contrast_check.py"), "."]),
]


def run(args):
    done = subprocess.run([sys.executable, *args], capture_output=True, text=True, cwd=ROOT)
    return done.returncode, done.stdout + done.stderr


def refuses(name, label, args, path):
    problems = []
    code, out = run(args)
    if code not in (1, 2):
        problems.append(f"{name} on {label}: exit {code}, expected 1 or 2")
    if "Traceback (most recent call last)" in out:
        problems.append(f"{name} on {label}: printed a traceback: {out.strip()[:200]}")
    if path not in out:
        problems.append(f"{name} on {label}: the refusal does not name {path}: {out.strip()[:200]}")
    if "SUCCESS" in out or "OK:" in out or "none new" in out:
        problems.append(f"{name} on {label}: reported a pass: {out.strip()[:200]}")
    return problems


def main():
    failures = []
    with tempfile.TemporaryDirectory() as tmp:
        empty = pathlib.Path(tmp) / "empty-root"
        empty.mkdir()
        missing = pathlib.Path(tmp) / "no-such-root"
        for name, pointed, real in CASES:
            failures += refuses(name, "an empty root", pointed(str(empty)), str(empty))
            failures += refuses(name, "a missing root", pointed(str(missing)), str(missing))
            code, out = run([str(HERE / (name + ".py")), *real] if not real else real)
            if code != 0:
                failures.append(f"{name}: the real tree must still pass; exit {code}: {out.strip()[:200]}")

    if failures:
        print("empty-tree refusals case: FAIL")
        for f in failures:
            print("  " + f)
        return 1
    print("empty-tree refusals case: OK - an empty root and a missing root are each named and refused by "
          "all four guards, and all four still pass on the real tree")
    return 0


if __name__ == "__main__":
    sys.exit(main())
