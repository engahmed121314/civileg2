#!/usr/bin/env python3
"""note_factor_parity must fail when a note loses a factor its engine sentence carries.

The defect it exists for: the column shear note was written from the engine's meaning and lost its strength
reduction factor on both sides at once, so an English/Arabic comparison saw nothing. Each case below builds a
temporary tree with one rule, one engine sentence and the two resources, and runs the guard's own entry point.

Dec 28: that entry point used to be called in process, on an imported module - so the program CI runs was
never started, and its exit code, its --root argument and its `if __name__` wiring were untested. The guard is
now run as a program against each tree; what is asserted is its exit code and what it prints.

Run: python3 tools/guards/test_note_factor_parity_case.py
"""
import json
import subprocess
import sys
import tempfile
from pathlib import Path

GUARD = Path(__file__).with_name("note_factor_parity.py")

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


def tree(root: Path, en: str, ar: str, baseline: dict, rules: str = None, engine: str = None,
         omit: str = None):
    (root / "app/src/main/java/com/civileg/app/ui/compose/components").mkdir(parents=True)
    (root / "app/src/main/java/com/civileg/app/ui/compose/components/LocalizedEngineNotes.kt").write_text(
        rules or RULES, encoding="utf-8")
    (root / "app/src/main/java/com/civileg/app/domain").mkdir(parents=True)
    # Both engine roots exist in the repository, and the guard now names one that is not there instead of
    # skipping it: the fixture plants sentences under app/ and creates the core root empty, which is the
    # shape the guard is run against.
    (root / "core/calculations/src/main/kotlin").mkdir(parents=True)
    (root / "app/src/main/java/com/civileg/app/domain/SBCColumn.kt").write_text(engine or ENGINE, encoding="utf-8")
    # omit drops the string element, not the file: a tree without values-ar/strings.xml makes the guard
    # raise instead of report, and this case is about the report.
    (root / "app/src/main/res/values").mkdir(parents=True)
    (root / "app/src/main/res/values/strings.xml").write_text(
        '<resources>\n</resources>\n' if omit == "en" else
        '<resources>\n    <string name="note_stirrups">%s</string>\n</resources>\n' % en, encoding="utf-8")
    (root / "app/src/main/res/values-ar").mkdir(parents=True)
    (root / "app/src/main/res/values-ar/strings.xml").write_text(
        '<resources>\n</resources>\n' if omit == "ar" else
        '<resources>\n    <string name="note_stirrups">%s</string>\n</resources>\n' % ar, encoding="utf-8")
    (root / "tools/guards").mkdir(parents=True)
    (root / "tools/guards/note_factor_parity_baseline.json").write_text(json.dumps(baseline), encoding="utf-8")


def run(en: str, ar: str, baseline=None, rules=None, engine=None, omit=None):
    """Build the tree and run the guard against it as a program: (exit code, stdout and stderr)."""
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        tree(root, en, ar, baseline or {}, rules, engine, omit)
        proc = subprocess.run([sys.executable, str(GUARD), "--root", str(root)],
                              capture_output=True, text=True, timeout=180)
    return proc.returncode, proc.stdout + proc.stderr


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

    # ── Dec 18: a probe is not a value ────────────────────────────────────────
    # The column steel note names the position its ceiling belongs to. A rule that names the three
    # positions EcpColumnRules.positionLabel can return is the better rule - the ceiling is not the
    # same number on every position - and it matched nothing while the position was rebuilt as a "1".
    position_rules = (
        'internal val noteRules: List<NoteRule> = listOf(\n'
        '    NoteRule(Regex("""^Provided steel ([\\d.]+) mm2 exceeds the ([\\d.]+)% limit'
        '(?: of an? (?:interior|edge|corner) column)?: increase the section$"""), R.string.note_stirrups),\n'
        ')\n'
    )
    position_engine = (
        'object ECPColumn {\n'
        '    fun note(ast: Double, position: String) {\n'
        '        failReasons.add("Provided steel ${String.format("%.0f", ast)} mm2 exceeds the '
        '${String.format("%.1f", 4.0)}% limit of ${EcpColumnRules.positionLabel(position)}: increase the section")\n'
        '    }\n'
        '}\n'
    )
    en_steel = "Provided steel %1$s mm2 exceeds the %2$s%% limit of the column: increase the section"
    ar_steel = "\u0627\u0644\u062d\u062f\u064a\u062f \u0627\u0644\u0645\u0648\u0641\u0631 %1$s \u0645\u0645\u0662 \u064a\u062a\u062c\u0627\u0648\u0632 \u062d\u062f %2$s%%: \u0632\u062f \u0627\u0644\u0642\u0637\u0627\u0639"

    code, out = run(en_steel, ar_steel, rules=position_rules, engine=position_engine)
    if code != 0:
        failures.append(
            "a rule that names the position the engine prints must verify against it, not be reported "
            "as a missing engine string: %s" % out.strip()[:300])

    # The same rule with a value no expansion table knows: the guard must say it could not rebuild the
    # sentence, and must not claim that the engine writes nothing that fits the rule.
    # An interpolation the table does not know, in the position the rule names: the guard cannot
    # rebuild the sentence, so it must not claim the engine writes nothing that fits.
    unexpandable_engine = (
        'object ECPColumn {\n'
        '    fun note(ast: Double, position: String) {\n'
        '        failReasons.add("Provided steel ${String.format("%.0f", ast)} mm2 exceeds the '
        '${String.format("%.1f", 4.0)}% limit of ${positionWord(position)}: increase the section")\n'
        '    }\n'
        '}\n'
    )
    names_position = position_rules.replace("(?: of an? (?:interior|edge|corner) column)?",
                                            " of an interior column")
    code, out = run(en_steel, ar_steel, rules=names_position, engine=unexpandable_engine)
    if code != 1 or "interpolation not expandable" not in out:
        failures.append("an unexpandable value must be reported as unverified: %s" % out.strip()[:300])
    if "no engine string matches" in out:
        failures.append("an unexpandable value must not be reported as a missing engine string: %s"
                        % out.strip()[:300])

    # ── Dec 27: two cases the mutation probe found missing ────────────────
    # (a) A rule whose string exists in values but not in values-ar. This guard's subject is three-way
    # parity, and the one-language-missing case had no fixture: with the two tests joined by "and" instead
    # of "or" it passed silently, which is exactly the class of defect the guard exists for.
    code, out = run("Vu (%1$s kN) &gt; \u03c6Vc \u2192 Stirrups required", "", omit="ar")
    if code != 1 or "values-ar" not in out:
        failures.append("a rule with no values-ar string must fail and name the language: %s" % out.strip()[:300])

    code, out = run("", "\u200f\u200eVu (%1$s kN)\u200e \u0623\u0643\u0628\u0631 \u0645\u0646 \u03c6Vc", omit="en")
    if code != 1 or "values" not in out:
        failures.append("a rule with no values string must fail too: %s" % out.strip()[:300])

    # (b) A two-digit number. The docstring's rule is "a symbol or a number of two or more digits", and
    # nothing pinned the boundary: with ">=" changed to ">" a ratio written 1.0 stopped being required
    # (its digits are "10") and every case still passed.
    ratio_rules = (
        'internal val noteRules: List<NoteRule> = listOf(\n'
        '    NoteRule(Regex("""^Provided steel ([\\d.]+) mm2 exceeds the 1.0 ratio limit: increase the section$"""), R.string.note_stirrups),\n'
        ')\n'
    )
    ratio_engine = (
        'object ECPColumn {\n'
        '    fun note(ast: Double) {\n'
        '        failReasons.add("Provided steel ${String.format("%.0f", ast)} mm2 exceeds the 1.0 ratio limit: increase the section")\n'
        '    }\n'
        '}\n'
    )
    ar_ratio = ("\u0627\u0644\u062d\u062f\u064a\u062f %1$s \u0645\u0645\u0662 \u064a\u062a\u062c\u0627\u0648\u0632 "
                "\u0646\u0633\u0628\u0629 1.0: \u0632\u062f \u0627\u0644\u0642\u0637\u0627\u0639")
    code, out = run("Provided steel %1$s mm2 exceeds the 1.0 ratio limit: increase the section",
                    ar_ratio, rules=ratio_rules, engine=ratio_engine)
    if code != 0:
        failures.append("a note that carries its 1.0 ratio in both languages must pass: %s" % out.strip()[:300])

    code, out = run("Provided steel %1$s mm2 exceeds the ratio limit: increase the section",
                    ar_ratio, rules=ratio_rules, engine=ratio_engine)
    if code != 1 or "1.0" not in out:
        failures.append("the English note dropping a two-digit number must fail and name it: %s" % out.strip()[:300])

    # ── the DOT_MATCHES_ALL flag ────────────────────────────
    # Kills the mutant that flips `re.S if option == "DOT_MATCHES_ALL" else 0` to `!=`: the rule below matches a
    # sentence that wraps onto a second line, which it only does with the flag. With the flag inverted the rule
    # matches nothing, the guard reports it as a rule with no engine string, and this case fails.
    dot_rules = (
        'internal val noteRules: List<NoteRule> = listOf(\n'
        '    NoteRule(Regex("""^Limitation: the moment capacity is a screening check.*$""", RegexOption.DOT_MATCHES_ALL), R.string.note_stirrups),\n'
        ')\n'
    )
    dot_engine = (
        'object ECPColumn {\n'
        '    fun note() {\n'
        '        codeNotes.add("""Limitation: the moment capacity is a screening check\n'
        'that does not design the section""")\n'
        '    }\n'
        '}\n'
    )
    code, out = run("Limitation: the moment capacity is a screening check that does not design the section",
                    "\u0627\u0644\u062d\u062f: \u0641\u062d\u0635 \u0645\u0642\u0637\u0639", rules=dot_rules, engine=dot_engine)
    if code != 0:
        failures.append(
            "a DOT_MATCHES_ALL rule over a sentence that wraps two lines must be compared, not reported dead: %s"
            % out.strip()[:300])

    # Dec 28: pointed at a tree that is not the repository, the guard used to raise FileNotFoundError -
    # a stack frame in the log instead of a finding. A tree it cannot read is now named and refused, and
    # a tree whose engine roots hold no sentence is refused rather than reported as 20 unverified rules.
    def run_at(root):
        proc = subprocess.run([sys.executable, str(GUARD), "--root", str(root)],
                              capture_output=True, text=True, timeout=180)
        out = proc.stdout + proc.stderr
        if "Traceback (most recent call last)" in out:  # a raise here is the defect, not a finding
            return "RAISED", out
        return proc.returncode, out

    with tempfile.TemporaryDirectory() as tmp:
        empty = Path(tmp) / "empty-root"
        empty.mkdir()
        code, out = run_at(empty)
        if code != 2 or str(empty) not in out or "ROOT" not in out:
            failures.append(f"an empty root should be refused with ROOT and the path; got {code}: {out.strip()[:240]}")

        no_ar = Path(tmp) / "no-arabic-resources"
        tree(no_ar, "Vu (%1$s kN) &gt; φVc", "\u200f\u200eVu (%1$s kN)\u200e", {})
        (no_ar / "app/src/main/res/values-ar/strings.xml").unlink()
        code, out = run_at(no_ar)
        if code != 2 or "values-ar/strings.xml" not in out:
            failures.append(f"a tree with no values-ar should be refused by name; got {code}: {out.strip()[:240]}")

    if failures:
        print("note_factor_parity case test: FAILED")
        for f in failures:
            print("  " + f)
        return 1
    print("note_factor_parity case test: OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
