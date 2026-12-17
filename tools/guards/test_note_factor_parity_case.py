#!/usr/bin/env python3
"""note_factor_parity must fail when a note loses a factor its engine sentence carries.

The defect it exists for: the column shear note was written from the engine's meaning and lost its strength
reduction factor on both sides at once, so an English/Arabic comparison saw nothing. Each case below builds a
temporary tree with one rule, one engine sentence and the two resources, and runs the guard's own entry point.

Run: python3 tools/guards/test_note_factor_parity_case.py
"""
import contextlib
import importlib.util
import io
import json
import sys
import tempfile
from pathlib import Path

spec = importlib.util.spec_from_file_location("g", Path(__file__).with_name("note_factor_parity.py"))
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)

RULES = '''internal val noteRules: List<NoteRule> = listOf(
    NoteRule(Regex("""^Vu \\(([\\d.]+) kN\\) > (?:\\u03c6)?Vc \\u2192 Stirrups required$"""), R.string.note_stirrups),
)
'''

ENGINE = '''object SBCColumn {
    fun note(vu: Double) {
        codeNotes.add("Vu (${String.format("%.1f", vu)} kN) > \u03c6Vc \u2192 Stirrups required")
    }
}
'''


def tree(root: Path, en: str, ar: str, baseline: dict):
    (root / "app/src/main/java/com/civileg/app/ui/compose/components").mkdir(parents=True)
    (root / "app/src/main/java/com/civileg/app/ui/compose/components/LocalizedEngineNotes.kt").write_text(RULES, encoding="utf-8")
    (root / "app/src/main/java/com/civileg/app/domain").mkdir(parents=True)
    (root / "app/src/main/java/com/civileg/app/domain/SBCColumn.kt").write_text(ENGINE, encoding="utf-8")
    (root / "app/src/main/res/values").mkdir(parents=True)
    (root / "app/src/main/res/values/strings.xml").write_text(
        '<resources>\n    <string name="note_stirrups">%s</string>\n</resources>\n' % en, encoding="utf-8")
    (root / "app/src/main/res/values-ar").mkdir(parents=True)
    (root / "app/src/main/res/values-ar/strings.xml").write_text(
        '<resources>\n    <string name="note_stirrups">%s</string>\n</resources>\n' % ar, encoding="utf-8")
    (root / "tools/guards").mkdir(parents=True)
    (root / "tools/guards/note_factor_parity_baseline.json").write_text(json.dumps(baseline), encoding="utf-8")


def run(en: str, ar: str, baseline=None):
    out = io.StringIO()
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        tree(root, en, ar, baseline or {})
        with contextlib.redirect_stdout(out):
            code = g.main(["--root", str(root)])
    return code, out.getvalue()


def main():
    failures = []

    code, out = run("Vu (%1$s kN) &gt; \u03c6Vc \u2192 Stirrups required",
                    "\u200f\u200eVu (%1$s kN)\u200e \u0623\u0643\u0628\u0631 \u0645\u0646 \u03c6Vc: \u0627\u0644\u0643\u0627\u0646\u0627\u062a \u0645\u0637\u0644\u0648\u0628\u0629")
    if code != 0:
        failures.append("a note that carries its factor in both languages must pass: %s" % out.strip()[:300])

    code, out = run("Vu (%1$s kN) &gt; \u03c6Vc \u2192 Stirrups required",
                    "\u200f\u200eVu (%1$s kN)\u200e \u0623\u0643\u0628\u0631 \u0645\u0646 Vc: \u0627\u0644\u0643\u0627\u0646\u0627\u062a \u0645\u0637\u0644\u0648\u0628\u0629")
    if code != 1 or "values-ar" not in out or "\u03c6" not in out:
        failures.append("the Arabic note dropping the factor must fail and name it: %s" % out.strip()[:300])

    code, out = run("Vu (%1$s kN) &gt; Vc \u2192 Stirrups required",
                    "\u200f\u200eVu (%1$s kN)\u200e \u0623\u0643\u0628\u0631 \u0645\u0646 Vc: \u0627\u0644\u0643\u0627\u0646\u0627\u062a \u0645\u0637\u0644\u0648\u0628\u0629")
    if code != 1 or "values is missing" not in out:
        failures.append("the English note dropping the factor must fail too: %s" % out.strip()[:300])

    baselined = {
        "note_stirrups:values": "known: fixed elsewhere",
        "note_stirrups:values-ar": "known: fixed elsewhere",
    }
    code, out = run("Vu (%1$s kN) &gt; Vc \u2192 Stirrups required",
                    "\u200f\u200eVu (%1$s kN)\u200e \u0623\u0643\u0628\u0631 \u0645\u0646 Vc: \u0627\u0644\u0643\u0627\u0646\u0627\u062a \u0645\u0637\u0644\u0648\u0628\u0629",
                    baselined)
    if code != 0:
        failures.append("a baselined difference must pass: %s" % out.strip()[:300])

    code, out = run("Vu (%1$s kN) &gt; \u03c6Vc \u2192 Stirrups required",
                    "\u200f\u200eVu (%1$s kN)\u200e \u0623\u0643\u0628\u0631 \u0645\u0646 \u03c6Vc: \u0627\u0644\u0643\u0627\u0646\u0627\u062a \u0645\u0637\u0644\u0648\u0628\u0629",
                    baselined)
    # A baselined difference that stopped differing is a repair, not a failure: the
    # guard prints the burn-down and passes, so the lane that fixed the note is not
    # sent to edit the baseline it is trying to empty.
    if code != 0 or "burned down" not in out:
        failures.append("a stale baseline entry must pass and print the burn-down: %s" % out.strip()[:300])

    if failures:
        print("note_factor_parity case test: FAILED")
        for f in failures:
            print("  " + f)
        return 1
    print("note_factor_parity case test: OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
