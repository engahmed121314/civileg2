#!/usr/bin/env python3
"""no_description_only_bar must catch the shape that printed, and must not flag a designed or a refused row.

Run: python3 tools/guards/test_no_description_only_bar_case.py
"""
import importlib.util
import subprocess
import sys
import tempfile
from pathlib import Path

spec = importlib.util.spec_from_file_location("g", Path(__file__).with_name("no_description_only_bar.py"))
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)

GUARD = Path(__file__).with_name("no_description_only_bar.py")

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

    # Dec 30: the two scan-root cases run the guard as a program with --root, instead of calling main() on an
    # imported module with its globals patched. The zero-scan rule is the one this guard could not survive - it was
    # dead code with a passing test once already - so it has to be exercised through the program CI starts.
    for label, needle in (
        # Both scan roots present and holding no Kotlin file: the count of files read is the only thing that can
        # tell this from a clean tree, which is the rule the guard was once dead on.
        ("an empty scan root", "SCAN 0"),
        # A root that is not there at all.
        ("a missing scan root", "ROOT"),
    ):
        with tempfile.TemporaryDirectory() as tmp:
            if needle == "SCAN 0":
                target = Path(tmp) / "empty-root"
                (target / "app/src/main").mkdir(parents=True)
                (target / "core").mkdir(parents=True)
            else:
                target = Path(tmp) / "no-such-directory"
            proc = subprocess.run([sys.executable, str(GUARD), "--root", str(target)],
                                  capture_output=True, text=True, timeout=120)
            said = proc.stdout + proc.stderr
            if proc.returncode != 1 or needle not in said:
                print("FAILED: %s must fail with %s; exit %s: %s"
                      % (label, needle, proc.returncode, said.strip()[:300]))
                failed += 1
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
