#!/usr/bin/env python3
"""The DXF lint-case coverage check must name a sheet builder no case lints, and must not be silenced by a name.

DxfLintCases is a list a page owner appends to by hand, so a page that gains a drawing and nobody remembers
to add a case is a page DxfLayoutLintTest has never seen. The check in dxf_validate.py discovers the sheet
builders instead, and it has to fail in both directions:

  a builder no case calls            -> must FAIL, naming the builder and the file it lives in
  the same builder with a case       -> must PASS
  a builder recorded in the baseline -> must PASS, and say so when it becomes covered
  a case whose body builds nothing   -> must FAIL, because appending a name would otherwise silence the check
  a private helper                   -> must not be required to carry a case

Run: python3 tools/guards/test_dxf_lint_cases_case.py
"""
import contextlib
import importlib.util
import io
import json
import sys
import tempfile
from pathlib import Path

spec = importlib.util.spec_from_file_location("g", Path(__file__).with_name("dxf_validate.py"))
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)

SHEET = '''package com.civileg.app.utils

object Drawings {
    fun stairSheet(title: String): DxfDrawable = DxfDrawable { ex -> ex.sheetFrame(297.0, 210.0) }
    private fun helper(): DxfDrawable = DxfDrawable { ex -> ex.sheetFrame(1.0, 1.0) }
    fun planBuilder(widthMm: Double): DxfDrawable? = null
}
'''

CASES_HEAD = '''package com.civileg.app.utils

object DxfLintCases {
    private val all = listOf(
%s
    )
}
'''


def write_tree(root, entries):
    src = root / "app/src/main/java/com/civileg/app/utils/Drawings.kt"
    src.parent.mkdir(parents=True, exist_ok=True)
    src.write_text(SHEET, encoding="utf-8")
    cases = root / "app/src/test/java/com/civileg/app/utils/DxfLintCases.kt"
    cases.parent.mkdir(parents=True, exist_ok=True)
    cases.write_text(CASES_HEAD % "\n".join("        " + e for e in entries), encoding="utf-8")
    return src, cases


def run(root, entries, baseline=None):
    src, cases = write_tree(root, entries)
    base = root / "dxf_lint_cases_baseline.json"
    base.write_text(json.dumps(baseline or {}), encoding="utf-8")
    old_repo, old_cases, old_base = g.REPO, g.LINT_CASES, g.LINT_BASELINE
    out = io.StringIO()
    try:
        g.REPO, g.LINT_CASES, g.LINT_BASELINE = root, cases, base
        with contextlib.redirect_stdout(out):
            code = g._main_lint([])
    finally:
        g.REPO, g.LINT_CASES, g.LINT_BASELINE = old_repo, old_cases, old_base
    return code, out.getvalue()


BUILDS_PLAN = 'LintCase("empty") { Drawings.planBuilder(1.0) },'
BUILDS_STAIR = 'LintCase("one") { Drawings.stairSheet("STAIR") },'
BUILDS_NOTHING = 'LintCase("name only") { },'


def main():
    failures = []

    with tempfile.TemporaryDirectory() as tmp:
        # 1. a sheet builder no case calls, no baseline: fail, and name the builder and its file.
        code, out = run(Path(tmp), [BUILDS_PLAN])
        if code != 1 or "stairSheet" not in out:
            failures.append("a sheet builder no case lints must fail and be named: %s" % out.strip()[:300])
        elif "Drawings.kt" not in out:
            failures.append("the failure must name the file the builder lives in: %s" % out.strip()[:300])
        elif "helper" in out:
            failures.append("a private helper must not be required to carry a case: %s" % out.strip()[:300])

        # 2. the same builder, with a case that calls it: pass.
        code, out = run(Path(tmp), [BUILDS_STAIR])
        if code != 0:
            failures.append("a sheet builder a case lints must pass: %s" % out.strip()[:300])

        # 3. a builder recorded in the baseline: pass, and the burn-down is printed once it is covered.
        code, out = run(Path(tmp), [BUILDS_STAIR], baseline={"stairSheet": "known, no case yet"})
        if code != 0 or "now covered" not in out:
            failures.append("a baselined builder that is now covered must pass and print the burn-down: %s"
                            % out.strip()[:300])

        # 4. a case whose body builds nothing: fail. Appending a name must not silence the check.
        code, out = run(Path(tmp), [BUILDS_NOTHING], baseline={"stairSheet": "known, no case yet"})
        if code != 1 or "name is not a case" not in out:
            failures.append("a case that builds nothing must fail: %s" % out.strip()[:300])

    # The walk: a directory with no drawing in it must say so, not pass in silence. This is the shape the
    # guard had for months - tools/ holds no DXF, so it walked nothing and printed nothing, and a silent exit 0
    # read as "the drawings are fine".
    import subprocess
    with tempfile.TemporaryDirectory() as tmp:
        empty = Path(tmp) / "no-drawings"
        empty.mkdir()
        proc = subprocess.run([sys.executable, str(Path(__file__).with_name("dxf_validate.py")), str(empty)],
                              capture_output=True, text=True, check=False)
        if "NOTHING TO AUDIT" not in (proc.stdout + proc.stderr):
            failures.append("a directory with no drawing must say it examined nothing: %s"
                            % (proc.stdout + proc.stderr).strip()[:300])
        if proc.returncode != 0:
            failures.append("a directory with no drawing must not fail the step: exit %d" % proc.returncode)

    if failures:
        print("dxf lint-case coverage case test: FAILED")
        for f in failures:
            print("  " + f)
        return 1
    print("dxf lint-case coverage case test: OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
