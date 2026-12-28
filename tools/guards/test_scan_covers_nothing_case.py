#!/usr/bin/env python3
"""Every guard that scans a tree must fail when the tree is not there.

Three of these guards used to answer a missing root with a clean result - "0 named argument(s)", "no new
duplicates", "no construction passes a description..." - and exit 0. Nothing downstream can tell that from a pass,
so a renamed folder or a moved module would turn the check off and leave the green behind. The fourth,
note_rule_coverage, failed instead, but for the wrong reason: with no engine files every rule reads as DEAD, so it
reported twenty broken rules and sent a reader to fix rules that were fine. Both are the same defect seen from two
sides - a guard that cannot distinguish "nothing found" from "nothing looked".

Each case here sets the guard's own path constant to a directory that does not exist, calls its main(), and
requires exit 1 with a message naming the path. The last case in each group runs the guard against the real tree
and requires it to pass, so the check cannot be satisfied by failing always.

Run: python3 tools/guards/test_scan_covers_nothing_case.py
"""
import contextlib
import importlib.util
import io
import pathlib
import sys

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parents[1]


def load(name):
    spec = importlib.util.spec_from_file_location(name, HERE / (name + ".py"))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def run(call):
    out = io.StringIO()
    with contextlib.redirect_stdout(out):
        code = call()
    return code, out.getvalue()


def main():
    failures = []
    gone = str(HERE / "no-such-directory-for-the-case-test")

    guard = load("named_argument_parity")
    guard.DEFAULT_PATHS = [gone]
    code, out = run(lambda: guard.main([]))
    if code != 1 or gone not in out:
        failures.append("named_argument_parity: a missing path must fail and name it; exit %s: %s" % (code, out.strip()[:200]))
    guard = load("named_argument_parity")
    code, out = run(lambda: guard.main([]))
    if code != 0:
        failures.append("named_argument_parity: the real tree must still pass; exit %s: %s" % (code, out.strip()[:200]))

    guard = load("no_duplicate_engines")
    guard.APP_TREE = pathlib.Path(gone)
    code, out = run(lambda: guard.main())
    if code != 1 or gone not in out:
        failures.append("no_duplicate_engines: a missing tree must fail and name it; exit %s: %s" % (code, out.strip()[:200]))
    guard = load("no_duplicate_engines")
    code, out = run(lambda: guard.main())
    if code != 0:
        failures.append("no_duplicate_engines: the real tree must still pass; exit %s: %s" % (code, out.strip()[:200]))

    guard = load("no_description_only_bar")
    guard.ROOTS = (gone,)
    code, out = run(lambda: guard.main())
    if code != 1 or gone not in out:
        failures.append("no_description_only_bar: a missing root must fail and name it; exit %s: %s" % (code, out.strip()[:200]))
    guard = load("no_description_only_bar")
    code, out = run(lambda: guard.main())
    if code != 0:
        failures.append("no_description_only_bar: the real tree must still pass; exit %s: %s" % (code, out.strip()[:200]))

    # The fourth fails either way today, and the point is WHAT it says: with no engine files every rule reads as
    # DEAD, which sends a reader to fix rules that are fine. It has to say the scan covered nothing instead.
    guard = load("note_rule_coverage")
    guard.ROOTS = (gone,)
    code, out = run(lambda: guard.main())
    if code != 1 or gone not in out:
        failures.append("note_rule_coverage: a missing root must fail and name it; exit %s: %s" % (code, out.strip()[:200]))
    if "DEAD" in out:
        failures.append("note_rule_coverage: a missing root must not report rules as DEAD; %s" % out.strip()[:200])
    guard = load("note_rule_coverage")
    code, out = run(lambda: guard.main())
    if code != 0:
        failures.append("note_rule_coverage: the real tree must still pass; exit %s: %s" % (code, out.strip()[:200]))

    if failures:
        print("scan-covers-nothing case test: FAILED")
        for f in failures:
            print("  " + f)
        return 1
    print("scan-covers-nothing case test: OK - four guards fail on a root that does not exist and name it, "
          "note_rule_coverage no longer reports rules as DEAD when it read no engine file, and all four still pass "
          "on the real tree")
    return 0


if __name__ == "__main__":
    sys.exit(main())
