#!/usr/bin/env python3
"""no_description_only_bar must catch the shape that printed, and must not flag a designed or a refused row.

Run: python3 tools/guards/test_no_description_only_bar_case.py
"""
import importlib.util
import sys
from pathlib import Path

spec = importlib.util.spec_from_file_location("g", Path(__file__).with_name("no_description_only_bar.py"))
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)

MUST_CATCH = {
    "tank wall row, bar string in description": 'ReinforcementResult(\n    astRequired = 1.0,\n    description = "V: 5\u00d812@200mm, H: 5\u00d812@200mm"\n)',
    "the retaining wall give-up, one line": 'return ReinforcementBar(description = spec)',
    "spacing only mentioned in a comment is not a spacing": 'ReinforcementBar(\n    // spacing is set elsewhere\n    description = "3\u00d828"\n)',
    # A char literal holding a quote used to open a string inside the argument list, so the parenthesis
    # counter never closed it and this construction read as having no body at all.
    "a char literal inside the argument list": 'ReinforcementBar(description = if (q == \'"\') "d" else "d", placeable = true)',
}

MUST_PASS = {
    "count set": 'ReinforcementBar(numBars = 5, diameter = 12, description = "3\u00d828")',
    "spacing set": 'ReinforcementBar(spacing = 200.0, description = "spec")',
    "refused with a reason": 'ReinforcementBar(placeable = false, placementProblem = "no bars", description = "None")',
    "nothing at all": 'ReinforcementBar()',
    "the class declaration itself": 'data class ReinforcementBar(\n    val numBars: Int = 0,\n    val description: String = ""\n)',
    "a call on a variable is not a construction": 'row.barString',
}


def main():
    failed = 0

    # Dec 28: a root that exists and holds nothing. The guard's own zero-scan check read
    #     not any((root / r).rglob("*.kt") for r in ROOTS)
    # and rglob() returns a generator, which is always truthy - so any() was always True, the branch was
    # dead, and an empty tree was answered with "no construction passes a description without a count".
    # This case is what makes the count real; the mutation that pins it is what makes the case real.
    import contextlib, io, tempfile
    from pathlib import Path
    old_roots = g.ROOTS
    try:
        with tempfile.TemporaryDirectory() as tmp:
            empty = Path(tmp) / "empty-root"
            empty.mkdir()
            g.ROOTS = (str(empty),)
            out = io.StringIO()
            with contextlib.redirect_stdout(out):
                try:
                    code = g.main()
                except BaseException as exc:  # noqa: BLE001 - a raise here is the defect
                    code = "RAISED:" + type(exc).__name__
            said = out.getvalue()
            if code != 1 or "SCAN 0" not in said or str(empty) not in said:
                print("FAILED: an empty scan root must fail with SCAN 0 and name it; exit %s: %s"
                      % (code, said.strip()[:300]))
                failed += 1
            g.ROOTS = (str(Path(tmp) / "no-such-directory"),)
            out = io.StringIO()
            with contextlib.redirect_stdout(out):
                code = g.main()
            if code != 1 or "ROOT" not in out.getvalue():
                print("FAILED: a missing scan root must fail and name it; exit %s: %s"
                      % (code, out.getvalue().strip()[:300]))
                failed += 1
    finally:
        g.ROOTS = old_roots
    for name, text in MUST_CATCH.items():
        if not g.violations(text):
            print("MISSED: %s" % name)
            failed += 1
    for name, text in MUST_PASS.items():
        if g.violations(text):
            print("FALSE POSITIVE: %s -> %s" % (name, g.violations(text)))
            failed += 1
    if failed:
        print("\n%d case(s) wrong." % failed)
        return 1
    print("no_description_only_bar: %d caught, %d passed clean." % (len(MUST_CATCH), len(MUST_PASS)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
