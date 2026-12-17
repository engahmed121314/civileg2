#!/usr/bin/env python3
"""Every wording rule in ShearWallNoteArabic.kt must have an engine note behind it.

The wall page prints Arabic, and the wording lives in ShearWallNoteArabic.kt rather than in the engines. That
separation has a failure the coverage test cannot see: a rule whose note no longer exists. Nothing breaks, no
test goes red, and the rule sits there looking like coverage. The pairing that produced eleven of those was a
rule and a test exemption hiding each other, which is why this guard exists next to the test rather than
inside it.

What it proves: for every rule, the literal opening of the note it words appears in one of the three wall
engines. A rule whose opening words are nowhere in the engines cannot match anything an engine writes.

What it does not prove: that the rule matches the whole note - the coverage test proves that direction, from
the engine string to the rule. Nor that the note is reachable at runtime: a literal inside a dead branch is
still a literal. This guard is the cheap half, and it is the half nothing else checked.

What counts as evidence: a run of literal text at least MIN_ANCHOR long, taken from the pattern with its
escapes unescaped. A rule made only of captures and single characters is not verifiable this way and has to be
listed in UNVERIFIABLE with the reason, so a new rule of that shape cannot slip past by being unreadable.

usage: python3 tools/guards/shear_wall_note_rules.py [--list]
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RULES_FILE = ROOT / "app/src/main/java/com/civileg/app/domain/calculations/shearwall/ShearWallNoteArabic.kt"
# The engines write some notes through a constant - CodeReference.SBC.SW_SHEAR is the SBC in-plane shear line -
# so the constants module is part of the text a rule can be backed by.
CONSTANTS = ROOT / "core/calculations/src/main/kotlin"
ENGINES = [
    ROOT / "app/src/main/java/com/civileg/app/domain/calculations/ecp/ECPShearWall.kt",
    ROOT / "app/src/main/java/com/civileg/app/domain/calculations/aci/ACIShearWall.kt",
    ROOT / "app/src/main/java/com/civileg/app/domain/calculations/sbc/SBCShearWall.kt",
]

MIN_ANCHOR = 6

# Rules whose opening is a regex group or a single short word: the anchor cannot be derived, so each is named
# here with the reason. An entry that becomes verifiable again is reported as stale and must be removed.
UNVERIFIABLE = {
    # The note is a bar line - "BE: 4Φ16 @ 200 mm" - built almost entirely from captures, so no run of
    # literal text survives to look for. The line is worded; this guard simply cannot prove the engine
    # writes it. If the rule is ever rewritten with words in it, this entry goes stale and the guard fails.
    r"^\s*BE( rebar)?: (\d+)Φ(\d+) @ (\d+) mm$":
        "a bar line made of captures and single characters; nothing literal to search for",
}

STOP = set("([{|+*?^$.")


def rule_patterns(text):
    """Every rule(...) pattern in the file, in file order."""
    return [chunk.split('"""', 1)[0] for chunk in text.split('rule("""')[1:]]


def literal_runs(pattern):
    """The runs of literal text a rule pattern words, with escapes unescaped.

    A rule is built from literal text and captures: "^Lw = (\S+) mm, bw = (\S+) mm$" words the text
    "Lw = ", " mm, bw = " and " mm". The runs are what the engine has to contain for the rule to be able to
    match anything; a capture is where the engine puts a number.
    """
    p = pattern[1:] if pattern.startswith("^") else pattern
    if p.endswith("$"):
        p = p[:-1]
    runs, cur = [], []
    i = 0
    while i < len(p):
        ch = p[i]
        if ch == "\\" and i + 1 < len(p):
            cur.append(p[i + 1])
            i += 2
            continue
        if ch in "([){|+*?^$.":
            runs.append("".join(cur))
            cur = []
            i += 1
            continue
        cur.append(ch)
        i += 1
    runs.append("".join(cur))
    return [r for r in runs if len(r.strip()) >= MIN_ANCHOR]


def main(argv):
    if not RULES_FILE.is_file():
        print("guard: %s is missing" % RULES_FILE)
        return 1
    corpus = [p for p in ENGINES if p.is_file()]
    if CONSTANTS.is_dir():
        corpus += sorted(CONSTANTS.rglob("*.kt"))
    raw = "\n".join(p.read_text(encoding="utf-8") for p in corpus)
    # A note is often built as "..." + "..." across lines; joining the pieces first means a rule's literal run
    # is looked for in the note the engine writes, not in the way the source happens to wrap it.
    engine_text = re.sub(r'"\s*\+\s*"', "", raw)
    patterns = rule_patterns(RULES_FILE.read_text(encoding="utf-8"))

    dead, unverifiable = [], []
    for p in patterns:
        runs = literal_runs(p)
        if not runs:
            unverifiable.append(p)
        elif not any(r in engine_text for r in runs):
            dead.append((runs, p))

    if argv and "--list" in argv:
        for p in patterns:
            runs = literal_runs(p)
            print(("RUNS %-70s <- %s" % (" | ".join(runs)[:70], p[:50])) if runs else "NORUNS %s" % p[:80])

    failed = False
    if dead:
        failed = True
        print("Rules with no engine note behind them (the opening words appear in no wall engine):")
        for runs, p in dead:
            print("  rule words %s" % (" / ".join('"%s"' % r for r in runs)))
            print("    none of that text appears in any wall engine; pattern: %s" % p[:110])
    for p in unverifiable:
        if p not in UNVERIFIABLE:
            failed = True
            print("Rule whose opening cannot be checked, and is not listed as unverifiable:")
            print("  %s" % p[:120])
    listed = [p for p in unverifiable if p in UNVERIFIABLE]
    if listed:
        print("Unverifiable by construction, listed with a reason: %d rule(s)" % len(listed))
        for p in listed:
            print("  %s\n    %s" % (p[:100], UNVERIFIABLE[p]))
    stale = [p for p in UNVERIFIABLE if p not in unverifiable]
    if stale:
        failed = True
        print("Listed as unverifiable but now carries literal text - remove the entry:")
        for p in stale:
            print("  %s" % p[:120])

    if failed:
        return 1
    print("shear-wall note rules: %d rule(s), every one has an engine note behind it." % len(patterns))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
