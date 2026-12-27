#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""shear_wall_note_rules must catch a rule with no note behind it, and must not be talked out of it.

Seven cases: a rule whose text the engine writes, a rule whose text no engine writes, a rule that carries
nothing to search for, that same rule listed as unverifiable, and a listed rule that has since become
verifiable - the last one because a list that cannot go stale is a list nobody maintains, and two for the corpus: a
note defined beside the engine rather than in it, and the same note missed by a corpus of named files.

Run: python3 tools/guards/test_shear_wall_note_rules_case.py
"""
import importlib.util
import sys
import tempfile
from pathlib import Path

spec = importlib.util.spec_from_file_location("g", Path(__file__).with_name("shear_wall_note_rules.py"))
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)


RULES_HEAD = '''
object ShearWallNoteArabic {
    private val RULES: List<Rule> = listOf(
'''
RULES_TAIL = '''
    )
}
'''


def build(tmp, rules, engine_text):
    """A throwaway tree with a rules file and one engine that writes `engine_text`."""
    tmp = Path(tmp)
    rules_file = tmp / "app/src/main/java/com/civileg/app/domain/calculations/shearwall/ShearWallNoteArabic.kt"
    engine = tmp / "app/src/main/java/com/civileg/app/domain/calculations/ecp/ECPShearWall.kt"
    rules_file.parent.mkdir(parents=True, exist_ok=True)
    engine.parent.mkdir(parents=True, exist_ok=True)
    rules_file.write_text(RULES_HEAD + rules + RULES_TAIL, encoding="utf-8")
    engine.write_text('codeNotes.add("%s")\n' % engine_text, encoding="utf-8")
    g.RULES_FILE = rules_file
    # The corpus is a package now, and the real repository is a package too: without this the guard reads the real
    # tree and every rule passes on text the throwaway tree does not have. The first run after the widening failed
    # on exactly that, which is why the case at the end exists.
    g.CODE_DIRS = []
    g.ENGINES = [engine]
    g.UNVERIFIABLE = {}
    return tmp


def run(tmp, rules, engine_text, unverifiable=None):
    build(tmp, rules, engine_text)
    g.UNVERIFIABLE = dict(unverifiable or {})
    return g.main([])


def rule(pattern, arabic="عربي"):
    return '        rule("""%s""") { "%s" },\n' % (pattern, arabic)


def main():
    cases = []
    with tempfile.TemporaryDirectory() as tmp:
        # 1. the engine writes the note the rule words
        rc = run(tmp, rule(r"^Coupling beam \(6-8-3-7 أ\): Ln/h = (\S+), at or above 4\.$"),
                 "Coupling beam (6-8-3-7 أ): Ln/h = 1.20, at or above 4.")
        cases.append(("a rule the engine backs", rc == 0, "exit %s" % rc))

        # 2. nothing writes it - the case the guard exists for
        rc = run(tmp, rule(r"^Coupling beam \(6-8-3-7 أ\): Ln/h = (\S+), at or above 4\.$"),
                 "Wall shear, SBC 304-CR-18 11.5.4: d = 0.8 lw")
        cases.append(("a rule with no note behind it fails", rc == 1, "exit %s" % rc))

        # 3. a rule made only of captures has nothing to search for, and is not allowed to pass silently
        rc = run(tmp, rule(r"^\s*BE( rebar)?: (\d+)Φ(\d+) @ (\d+) mm$"), "BE: 4Φ16 @ 200 mm")
        cases.append(("a rule with nothing literal fails", rc == 1, "exit %s" % rc))

        # 4. the same rule, listed with its reason
        listed = r"^\s*BE( rebar)?: (\d+)Φ(\d+) @ (\d+) mm$"
        rc = run(tmp, rule(listed), "BE: 4Φ16 @ 200 mm", {listed: "a bar line made of captures"})
        cases.append(("a listed unverifiable rule passes", rc == 0, "exit %s" % rc))

        # 5. and the list cannot rot: a listed rule that gains words is reported
        rc = run(tmp, rule(r"^Wall Type: (.+)$"), "Wall Type: Ordinary Shear Wall",
                 {r"^Wall Type: (.+)$": "listed by mistake"})
        cases.append(("a stale listing fails", rc == 1, "exit %s" % rc))

    # 6. A note defined beside the engine rather than in it. The package is the corpus, so a constant in a sibling
    # file backs the rule; a corpus of named files does not see it. That is the shape found in real work: a
    # constant under app/.../calculations/ecp the guard could not read until it was moved into core.
    with tempfile.TemporaryDirectory() as tmp:
        pattern = r"^Torsion in the wall: T = (\S+) kNm, at or below the threshold\.$"
        note = "Torsion in the wall: T = 12.0 kNm, at or below the threshold."
        build(tmp, rule(pattern), "something else entirely")
        package = Path(tmp) / "app/src/main/java/com/civileg/app/domain/calculations/ecp"
        (package / "WallNoteConstants.kt").write_text('const val TORSION = "%s"\n' % note, encoding="utf-8")
        g.CODE_DIRS = [package]
        g.ENGINES = []
        rc = g.main([])
        cases.append(("a note in a file beside the engine backs the rule", rc == 0, "exit %s" % rc))
        g.CODE_DIRS = []
        g.ENGINES = [package / "ECPShearWall.kt"]
        rc = g.main([])
        cases.append(("a corpus of named files does not see it", rc == 1, "exit %s" % rc))

    failed = 0
    for name, ok, detail in cases:
        print(("ok   " if ok else "FAIL ") + name + ("" if ok else "  (" + detail + ")"))
        if not ok:
            failed += 1
    print("\nAll %d checks pass." % len(cases) if failed == 0 else "\n%d check(s) failed." % failed)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
