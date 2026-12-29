#!/usr/bin/env python3
"""named_argument_parity must report the defect it exists for, and must not report a library call.

The defect: a call site gains `landingSpanDirection = ...` while the receiver's parameter list never gained it.
The patch applied, the tree matched, the citation guard was clean, and the Kotlin did not compile.

The case that must not fire is the one that made the first run of this check useless on master: this repository
declares its own `fun contains(o: Box, tol: Double)` in the package that also calls String.contains on a property,
so a check that unions declarations by name alone reads `it.name.contains("Thickness", ignoreCase = true)` as a
missing parameter. Two such lines on master, and a guard that blocks on them gets turned off.

Dec 28: this case used to import the guard and call `check(paths)` in process. That is not the program CI runs -
nothing exercised __main__, the argument it is given, or the exit code, so a guard that printed its findings and
returned 0 would have passed this test. Every tree below is now written to disk and the guard is run against it as
a program; what is asserted is its exit code and what it names on stdout.

Run: python3 tools/guards/test_named_argument_parity_case.py
"""
import subprocess
import sys
import tempfile
from pathlib import Path

GUARD = Path(__file__).with_name("named_argument_parity.py")

# The viewmodel declares calculateStairPro without the new parameter; the screen passes it. The name exists on
# another declaration in the tree, which is what makes this the silent kind: nothing at the call site looks wrong.
DEFECT = {
    "domain/StairViewModel.kt": '''package com.civileg.app.domain
class StairViewModel {
    fun calculateStairPro(spanMm: Double, widthMm: Double, useCode: String) {}
}
''',
    "domain/CalculatorEngine.kt": '''package com.civileg.app.domain
object CalculatorEngine {
    fun designStaircase(spanMm: Double, landingSpanDirection: String) {}
}
''',
    "ui/StairScreen.kt": '''package com.civileg.app.ui
import com.civileg.app.domain.StairViewModel
fun screen(vm: StairViewModel) {
    vm.calculateStairPro(spanMm = 3000.0, widthMm = 1200.0, landingSpanDirection = "left")
}
''',
}

# The same call with the parameter declared where it is passed: nothing to report.
CLEAN = {
    "domain/StairViewModel.kt": '''package com.civileg.app.domain
class StairViewModel {
    fun calculateStairPro(spanMm: Double, landingSpanDirection: String? = null) {}
}
''',
    "ui/StairScreen.kt": '''package com.civileg.app.ui
import com.civileg.app.domain.StairViewModel
fun screen(vm: StairViewModel) {
    vm.calculateStairPro(spanMm = 3000.0, landingSpanDirection = "left")
}
''',
}

# String.contains(other, ignoreCase) beside this repo's own contains(o: Box, tol: Double) in the same package.
LIBRARY = {
    "utils/DxfLayoutLint.kt": '''package com.civileg.app.utils
class Box(val w: Double, val h: Double) {
    fun contains(o: Box, tol: Double = 0.0): Boolean = true
}
''',
    "utils/SolidSlabCodeDivergenceTest.kt": '''package com.civileg.app.utils
fun check(rows: List<Row>) {
    val thickness = rows.first { it.name.contains("Thickness", ignoreCase = true) }
}
''',
}

# A named argument inside a comment and inside a string literal is not a call.
NOISE = {
    "ui/Note.kt": '''package com.civileg.app.ui
// calculateStairPro(landingSpanDirection = "left") is what the screen used to pass
fun note() {
    val s = "calculateStairPro(landingSpanDirection = "
}
''',
}

# No Kotlin at all: the guard must say it read nothing rather than report a clean tree.
NO_KOTLIN = {"ui/Notes.txt": "calculateStairPro(landingSpanDirection = \"left\")\n"}


def run(tree, *argv):
    """Run the guard as a program against a tree written to disk."""
    with tempfile.TemporaryDirectory(prefix="nap-") as tmp:
        root = Path(tmp)
        for rel, body in tree.items():
            p = root / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(body, encoding="utf-8")
        args = [str(root)] if not argv else [str(root) if a == "ROOT" else a for a in argv]
        return subprocess.run([sys.executable, str(GUARD), *args],
                              capture_output=True, text=True, timeout=180)


bad = []


def expect(label, tree, want_code, needle=None, absent=None):
    proc = run(tree)
    out = proc.stdout + proc.stderr
    ok = proc.returncode == want_code
    if ok and needle is not None:
        ok = needle in out
    if ok and absent is not None:
        ok = absent not in out
    print(("ok   " if ok else "FAIL ") + label + ("" if ok else " -> exit %d: %s" % (proc.returncode, out.strip()[:300])))
    ok or bad.append(label)


expect("catch   the call site passes a parameter the receiver does not declare", DEFECT, 1,
       needle="landingSpanDirection")
expect("catch   names the file and the line", DEFECT, 1, needle="StairScreen.kt:4")
expect("ignore  the same call with the parameter declared", CLEAN, 0, needle="0 named argument(s)")
expect("ignore  String.contains(ignoreCase = ...) beside the repo's own contains", LIBRARY, 0,
       needle="0 named argument(s)")
expect("ignore  a named argument in a comment or a string", NOISE, 0, needle="0 named argument(s)")

# The program's own refusal: a directory that is not there, and a tree holding no Kotlin file. Both used to be
# reachable only through scan_problems(); run as a program they are the two ways this guard could report clean
# while covering nothing.
proc = subprocess.run([sys.executable, str(GUARD), "/nonexistent-civil-eg-tree"],
                      capture_output=True, text=True, timeout=180)
out = proc.stdout + proc.stderr
if proc.returncode == 1 and "no such directory" in out:
    print("ok   refuse  a path that is not a directory")
else:
    print("FAIL  refuse  a path that is not a directory -> exit %d: %s" % (proc.returncode, out.strip()[:300]))
    bad.append("refuse a path that is not a directory")

expect("refuse  a tree with no Kotlin file in it", NO_KOTLIN, 1, needle="SCAN 0")

sys.exit(1 if bad else 0)
