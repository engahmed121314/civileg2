#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""named_argument_parity must report the defect it exists for, and must not report a library call.

The defect: a call site gains `landingSpanDirection = ...` while the receiver's parameter list never gained it.
The patch applied, the tree matched, the citation guard was clean, and the Kotlin did not compile.

The case that must not fire is the one that made the first run of this check useless on master: this repository
declares its own `fun contains(o: Box, tol: Double)` in the package that also calls String.contains on a property,
so a check that unions declarations by name alone reads `it.name.contains("Thickness", ignoreCase = true)` as a
missing parameter. Two such lines on master, and a guard that blocks on them gets turned off.

Run: python3 tools/guards/test_named_argument_parity_case.py
"""
import importlib.util, sys, tempfile
from pathlib import Path

spec = importlib.util.spec_from_file_location("g", Path(__file__).with_name("named_argument_parity.py"))
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)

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


def findings(tree):
    root = Path(tempfile.mkdtemp(prefix="nap-"))
    for rel, body in tree.items():
        p = root / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(body, encoding="utf-8")
    return [(Path(f).name, line, name, arg) for f, line, name, arg in g.check([str(root)])]


bad = []


def expect(label, tree, want):
    got = findings(tree)
    ok = len(got) == want and (want == 0 or (got[0][2] == "calculateStairPro" and got[0][3] == "landingSpanDirection"))
    print(("ok   " if ok else "FAIL ") + label + (" -> %r" % (got,) if not ok else ""))
    ok or bad.append(label)


expect("catch   the call site passes a parameter the receiver does not declare", DEFECT, 1)
expect("ignore  the same call with the parameter declared", CLEAN, 0)
expect("ignore  String.contains(ignoreCase = ...) beside the repo's own contains", LIBRARY, 0)
expect("ignore  a named argument in a comment or a string", NOISE, 0)
sys.exit(1 if bad else 0)
