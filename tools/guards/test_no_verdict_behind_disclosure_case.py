#!/usr/bin/env python3
"""The verdict-placement guard's own test: the shape that hid a verdict must fail it.

Case 1 is the beam specimen as it stood before the fix on 9 Dec: the sentence saying the
result is not approved for construction sat inside the notes card's expanded body, so a
reader who never opened the card read the verdict as an approval.

Run from the repository root: python tools/guards/test_no_verdict_behind_disclosure_case.py
"""
import subprocess
import sys
import tempfile
from pathlib import Path

GUARD = Path(__file__).resolve().parent / "no_verdict_behind_disclosure.py"
SCREENS = "app/src/main/java/com/civileg/app/ui/compose/screens"

SPECIMEN_BEFORE = '''package com.civileg.app.ui.compose.screens

@Composable
private fun BeamNotesCard(preliminary: Boolean) {
    var expanded by remember { mutableStateOf(false) }
    if (expanded) {
        Column(modifier = Modifier.padding(top = 4.dp)) {
            if (preliminary) {
                AppTextBlock("\\u2022 " + stringResource(R.string.beam_result_not_acceptance))
            }
        }
    }
}
'''

SPECIMEN_AFTER = '''package com.civileg.app.ui.compose.screens

@Composable
private fun BeamNotesCard(preliminary: Boolean) {
    var expanded by remember { mutableStateOf(false) }
    if (preliminary) {
        AppTextBlock(stringResource(R.string.beam_result_not_acceptance))
    }
    Row(modifier = Modifier.clickable { expanded = !expanded }) {
        AppText(stringResource(R.string.beam_notes_title))
    }
    if (expanded) {
        Column(modifier = Modifier.padding(top = 4.dp)) {
            AppTextBlock("\\u2022 note")
        }
    }
}
'''

INSIDE_COLLAPSIBLE = '''package com.civileg.app.ui.compose.screens

@Composable
private fun Notes(result: Result) {
    CollapsibleCard(title = "Notes", subtitle = "${result.notes.size}") {
        result.warnings.forEach { warning ->
            AppText(warning)
        }
        AppText(stringResource(R.string.column_section_unsafe))
    }
}
'''

INSIDE_NOTE_LAMBDA = '''package com.civileg.app.ui.compose.screens

@Composable
private fun Row(result: Result) {
    val axialNote: @Composable () -> Unit = {
        AppText(stringResource(R.string.mix_preliminary_notice))
    }
    ResultDataRow("Pu", result.value, note = axialNote)
}
'''

INSIDE_INLINE_NOTE = '''package com.civileg.app.ui.compose.screens

@Composable
private fun Row(result: Result) {
    ResultDataRow("Pu", result.value, note = {
        AppText(stringResource(R.string.design_status_unsafe))
    })
}
'''

EXPORT_TOAST_HIDDEN = '''package com.civileg.app.ui.compose.screens

@Composable
private fun ExportDetails() {
    CollapsibleCard(title = "Export") {
        AppText(stringResource(R.string.pdf_failed))
        AppText(stringResource(R.string.boq_export_failed))
    }
}
'''

VERDICT_ON_SHEET = '''package com.civileg.app.ui.compose.screens

@Composable
private fun Verdict(result: Result) {
    AppText(stringResource(R.string.frame_result_verdict_unsafe))
    AppText(stringResource(R.string.mix_preliminary_notice))
}
'''

CASES = [
    ("the specimen before the fix (verdict inside the expanded body)", SPECIMEN_BEFORE, 1),
    ("the specimen after the fix (verdict above the arrow)", SPECIMEN_AFTER, 0),
    ("a verdict string inside a collapsible card", INSIDE_COLLAPSIBLE, 1),
    ("a verdict string inside a row's note lambda", INSIDE_NOTE_LAMBDA, 1),
    ("a verdict string inside an inline note block", INSIDE_INLINE_NOTE, 1),
    ("a failed-export toast behind a disclosure (not a verdict)", EXPORT_TOAST_HIDDEN, 0),
    ("verdict strings on the sheet", VERDICT_ON_SHEET, 0),
]


def main():
    failures = 0
    for name, body, expected in CASES:
        with tempfile.TemporaryDirectory() as tmp:
            target = Path(tmp) / SCREENS / "Sample.kt"
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(body, encoding="utf-8")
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
    print("\nAll cases pass: the guard fails the shape that hid the verdict and passes the sheet.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
