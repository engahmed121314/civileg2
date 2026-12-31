#!/usr/bin/env python3
"""The manifest is the only place a guard becomes a gate, so a guard missing from it is a guard run_gates never runs.

On 28 Dec the page-citation guard was red on master while run_gates reported 12 gates and no failures. The guard ran
as its own step in .github/workflows/guards.yml and was not listed in gates.txt, so the half of CI that reads the
manifest could not see it: ECPBeam.kt had gained a page citation and the manifest's answer was green.

Two halves, the way the compile gate's case test asserts its two:

  1. gates.txt lists the page-citation guard and its case test. This half fails on the tree before the change, which
     is what makes it a test rather than a restatement of the file.
  2. A manifest that omits the guard is run by run_gates.py and reports zero failures without ever naming it, while
     the guard, pointed at a tree that carries a page citation, exits 1. Absence is invisible unless the list is the
     check, and that is why the list is tested here rather than trusted.

Run: python3 tools/guards/test_gates_manifest_case.py
"""
import contextlib
import importlib.util
import io
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
GUARD = "tools/guards/no_page_citations.py"
CASE = "tools/guards/test_no_page_citations_case.py"


def load(name, path):
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def manifest_entries():
    text = (HERE / "gates.txt").read_text(encoding="utf-8")
    return [line.split()[0] for line in text.splitlines() if line.strip() and not line.lstrip().startswith("#")]


def check_listed():
    """Half one: the guard and its case test are gates, not steps that happen to sit in a workflow."""
    failures = []
    listed = manifest_entries()
    for entry in (GUARD, CASE):
        if entry not in listed:
            failures.append("gates.txt does not list %s, so run_gates.py never runs it" % entry)
    return failures


def check_absence_is_invisible():
    """Half two: over a manifest without it, run_gates is green while the guard itself fails."""
    failures = []
    runner = load("run_gates", HERE / "run_gates.py")
    citation = load("no_page_citations", HERE / "no_page_citations.py")

    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)

        # The guard, pointed at a tree that prints a page citation. It has to fail, or the case below proves nothing.
        root = tmp / "src"
        root.mkdir()
        (root / "A.kt").write_text("// printed p.4-58\n", encoding="utf-8")
        old_roots, old_baseline = citation.ROOTS, citation.BASELINE
        try:
            citation.ROOTS = [str(root)]
            citation.BASELINE = tmp / "baseline.json"
            citation.BASELINE.write_text("{}", encoding="utf-8")
            with contextlib.redirect_stdout(io.StringIO()):
                guard_code = citation.main([])
        finally:
            citation.ROOTS, citation.BASELINE = old_roots, old_baseline
        if guard_code == 0:
            failures.append(
                "the page-citation guard passed a tree that prints a page citation, so the absence case proves nothing"
            )

        # A manifest that does not list it. run_gates reports the one gate it ran and says nothing about this one.
        manifest = tmp / "gates.txt"
        manifest.write_text("tools/guards/test_named_argument_parity_case.py\n", encoding="utf-8")
        old_manifest = runner.MANIFEST
        out = io.StringIO()
        try:
            runner.MANIFEST = manifest
            with contextlib.redirect_stdout(out):
                code = runner.main([])
        finally:
            runner.MANIFEST = old_manifest
        text = out.getvalue()
        if code != 0:
            failures.append("run_gates failed on a manifest of one passing script: " + text.strip()[-200:])
        if "no_page_citations" in text:
            failures.append("run_gates named the page-citation guard from a manifest that does not list it")
        if "1 gate(s), 0 failure(s)" not in text:
            failures.append("run_gates did not report the one gate it ran: " + text.strip()[-200:])
    return failures


def main():
    failures = check_listed() + check_absence_is_invisible()
    if failures:
        print("gates manifest case test: FAILED")
        for f in failures:
            print("  " + f)
        return 1
    print("gates manifest case test: OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
