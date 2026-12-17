#!/usr/bin/env python3
"""shear_wall_note_rules must catch a rule with no note behind it, and must not be talked out of it.

Five cases: a rule whose text the engine writes, a rule whose text no engine writes, a rule that carries
nothing to search for, that same rule listed as unverifiable, and a listed rule that has since become
verifiable - the last one because a list that cannot go stale is a list nobody maintains.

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

    failed = 0
    for name, ok, detail in cases:
        print(("ok   " if ok else "FAIL ") + name + ("" if ok else "  (" + detail + ")"))
        if not ok:
            failed += 1
    print("\nAll %d checks pass." % len(cases) if failed == 0 else "\n%d check(s) failed." % failed)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
