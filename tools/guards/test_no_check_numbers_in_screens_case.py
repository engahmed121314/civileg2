#!/usr/bin/env python3
"""The check-row guard's own test: the shapes the guard exists for must fail it, and a clean page must pass.

Run from the repository root: python tools/guards/test_no_check_numbers_in_screens_case.py
"""
import subprocess
import sys
import tempfile
from pathlib import Path

GUARD = Path(__file__).resolve().parent / "no_check_numbers_in_screens.py"
SCREENS = "app/src/main/java/com/civileg/app/ui/compose/screens"
SHARED = "app/src/main/java/com/civileg/app/ui/compose/components/SharedComponents.kt"

# Every fake tree carries the one check-row renderer, because the guard requires exactly one and it must take the
# model's row. A case that wants to break that rule adds its own renderer beside it.
SHARED_RENDERER = '''package com.civileg.app.ui.compose.components

@Composable
fun SafetyCheckRow(row: CheckCardRow, modifier: Modifier = Modifier) {
}
'''

# The flat-slab page before the row model was adopted: it formats a check's value/limit pair itself and never passes
# the not-assessed state, so a check the engine left unassessed printed numbers and a failure mark.
OLD_FLAT_SLAB = '''package com.civileg.app.ui.compose.screens

fun rows(res: Any) {
    SafetyCheckRow(localizedCheckName(it.name), String.format("%.1f / %.1f %s", it.calculated, it.limit, it.unit), it.passed, it.informational)
}
'''

# The same page after the migration: it maps the engine's checks to the shared row model and renders them.
CLEAN_PAGE = '''package com.civileg.app.ui.compose.screens

fun rows(res: Any) {
    SafetyChecksCard(title = "Safety checks", rows = res.safetyChecks.map { it.cardRow() })
}
'''

CASES = [
    ("the old flat-slab row (formats the pair, drops the third state)", OLD_FLAT_SLAB, 1),
    ("a page that builds a DidNotRun row itself", '''package com.civileg.app.ui.compose.screens

fun row() = CheckCardRow.DidNotRun("Punching Shear", "no reason")
''', 1),
    ("a page that calls the formatter directly", '''package com.civileg.app.ui.compose.screens

fun text(v: Double, l: Double) = checkNumbers(v, l, "kPa")
''', 1),
    ("a migrated page", CLEAN_PAGE, 0),
    ("a page that writes its own check-row renderer", '''package com.civileg.app.ui.compose.screens

@Composable
private fun SafetyCheckRow(check: Any) {
}
''', 1),
    ("a screen that declares its own check type", '''package com.civileg.app.ui.compose.screens

private data class UiCheck(val name: String, val passed: Boolean)
''', 1),
    ("a screen composable that takes a check type", '''package com.civileg.app.ui.compose.screens

@Composable
fun ChecksCard(checks: List<DeepBeamCheck>) {
}
''', 1),
    ("a call site passing the old arguments over several lines", '''package com.civileg.app.ui.compose.screens

fun rows(checks: List<Any>) {
    checks.forEach { check ->
        SafetyCheckRow(
            label = check.name,
            passed = check.passed
        )
    }
}
''', 1),
    ("a call site still passing the old two-state arguments", '''package com.civileg.app.ui.compose.screens

fun rows(checks: List<Any>) {
    checks.forEach { check ->
        SafetyCheckRow(label = check.name, isSafe = check.passed, detail = "")
    }
}
''', 1),
]


def main():
    failures = 0
    for name, body, expected in CASES:
        with tempfile.TemporaryDirectory() as tmp:
            target = Path(tmp) / SCREENS / "Sample.kt"
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(body, encoding="utf-8")
            shared = Path(tmp) / SHARED
            shared.parent.mkdir(parents=True, exist_ok=True)
            shared.write_text(SHARED_RENDERER, encoding="utf-8")
            run = subprocess.run(
                [sys.executable, str(GUARD)], cwd=tmp, capture_output=True, text=True
            )
        if run.returncode != expected:
            failures += 1
            print(f"FAIL: {name}: expected exit {expected}, got {run.returncode}")
            print(run.stdout.strip())
            print(run.stderr.strip())
        else:
            print(f"ok: {name}")
    if failures:
        print(f"\n{failures} case(s) failed.")
        return 1
    print("\nAll cases pass: the guard fails the old shape and passes the migrated one.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
