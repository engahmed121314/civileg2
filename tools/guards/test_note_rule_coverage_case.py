#!/usr/bin/env python3
"""The note-rule guard's own test: a rule that matches nothing must fail, and one that matches must not.

Both cases run the real guard in a temporary repo layout, so this test fails if the guard is ever made to
pass over a dead rule or to fail over a live one.

It also pins the scanner shapes that decide whether a rule is even looked at, because a scanner that loses
the quote pairing reports a live rule as dead - which is what turned a valid pull request red:

  - a quoted literal inside an interpolation: "He = ${if (b) "6-33" else "6-34"} with Ho = ...";
  - a comment carrying a quotation before it, which used to open a phantom literal;
  - a char literal holding a quote, s.contains('"'), which used to open a phantom literal too;
  - a file whose ordinary literal is never closed, which must be reported as UNPARSED rather than as a dead
    rule - the difference between "go and fix the guard" and "go and fix the code".
"""
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
GUARD = os.path.join(HERE, "note_rule_coverage.py")
RULES = "app/src/main/java/com/civileg/app/ui/compose/components/LocalizedEngineNotes.kt"
ENGINE = "core/calculations/src/main/kotlin/Engine.kt"

LIVE_NOTE = "a note an engine writes"

# Each entry is the body of an engine file that puts the awkward shape BEFORE the live note. If the scanner
# loses the pairing, the literal holding the live note is never read and the rule is reported dead.
AWKWARD_SOURCES = {
    "a quoted literal inside an interpolation": (
        'fun a(b: Boolean) = "He = ${if (b) "6-33 (braced)" else "6-34 (unbraced)"} with Ho = 1 mm"\n'
        'fun z() = "%s"\n' % LIVE_NOTE
    ),
    "a comment carrying a quotation": (
        '// the page printed "DID NOT RUN" beside the row\n'
        'fun z() = "%s"\n' % LIVE_NOTE
    ),
    "a char literal holding a quote": (
        "fun z(s: String) = if (s.contains('\"')) \"%s\" else s\n" % LIVE_NOTE
    ),
    "an interpolation with braces inside its quoted alternatives": (
        'fun a(b: Boolean) = "x ${if (b) "a{b}" else "c{d}"} y"\n'
        'fun z() = "%s"\n' % LIVE_NOTE
    ),
}

# The shape that broke pull request #1667: a concatenation whose closing quote was left doubled, so the
# last literal opens and never closes on its line.
UNTERMINATED = 'fun z() = "text " + (if (x) "a" else "b")"\n'


def build(tmp, pattern, note_literal):
    rules = os.path.join(tmp, RULES)
    os.makedirs(os.path.dirname(rules), exist_ok=True)
    with open(rules, "w", encoding="utf-8") as f:
        f.write('package x\n\ninternal class NoteRule(val regex: Regex, val resId: Int)\n\n'
                'internal val noteRules: List<NoteRule> = listOf(\n'
                '    NoteRule(Regex("""%s"""), R.string.note_case),\n)\n' % pattern)
    engine = os.path.join(tmp, ENGINE)
    os.makedirs(os.path.dirname(engine), exist_ok=True)
    with open(engine, "w", encoding="utf-8") as f:
        f.write('package y\n\nfun n() { val a = "%s" }\n' % note_literal)


def build_engine_body(tmp, body):
    engine = os.path.join(tmp, ENGINE)
    os.makedirs(os.path.dirname(engine), exist_ok=True)
    with open(engine, "w", encoding="utf-8") as f:
        f.write("package y\n\n" + body)


def run(tmp):
    return subprocess.run([sys.executable, GUARD], cwd=tmp, capture_output=True, text=True)


def main():
    failures = []

    tmp = tempfile.mkdtemp()
    try:
        build(tmp, r"^a note no engine writes$", LIVE_NOTE)
        r = run(tmp)
        if r.returncode != 1 or "DEAD" not in r.stdout:
            failures.append("a dead rule did not fail the guard (exit %d): %s" % (r.returncode, r.stdout))
    finally:
        shutil.rmtree(tmp, ignore_errors=True)

    tmp = tempfile.mkdtemp()
    try:
        build(tmp, r"^a note an engine writes$", LIVE_NOTE)
        r = run(tmp)
        if r.returncode != 0:
            failures.append("a live rule failed the guard (exit %d): %s" % (r.returncode, r.stdout))
    finally:
        shutil.rmtree(tmp, ignore_errors=True)

    for name, body in AWKWARD_SOURCES.items():
        tmp = tempfile.mkdtemp()
        try:
            build(tmp, r"^a note an engine writes$", "placeholder")
            build_engine_body(tmp, body)
            r = run(tmp)
            if r.returncode != 0:
                failures.append(
                    "the scanner lost the rule that follows %s (exit %d): %s"
                    % (name, r.returncode, r.stdout.strip())
                )
        finally:
            shutil.rmtree(tmp, ignore_errors=True)

    tmp = tempfile.mkdtemp()
    try:
        build(tmp, r"^a note an engine writes$", LIVE_NOTE)
        build_engine_body(tmp, UNTERMINATED)
        r = run(tmp)
        if r.returncode != 1 or "UNPARSED" not in r.stdout:
            failures.append(
                "an unparseable file was not reported as UNPARSED (exit %d): %s" % (r.returncode, r.stdout)
            )
    finally:
        shutil.rmtree(tmp, ignore_errors=True)

    # ── Dec 18: a probe is not a value ────────────────────────────────────────
    # The column steel note names the position its ceiling belongs to, and the position comes from an
    # interpolation. A rule that names the three positions that interpolation can return is the better
    # rule, and it was reported dead because the sentence had been rebuilt with a "1" in its place.
    steel_note = ("Provided steel 1200 mm2 exceeds the 4.0% limit of "
                  "${EcpColumnRules.positionLabel(position)}: increase the section")
    position_rule = (r"^Provided steel ([\d.]+) mm2 exceeds the ([\d.]+)% limit"
                     r"(?: of an? (?:interior|edge|corner) column)?: increase the section$")

    tmp = tempfile.mkdtemp()
    try:
        build(tmp, position_rule, steel_note)
        r = run(tmp)
        if r.returncode != 0:
            failures.append(
                "a rule that names the values an interpolation can take was reported dead (exit %d): %s"
                % (r.returncode, r.stdout.strip()))
    finally:
        shutil.rmtree(tmp, ignore_errors=True)

    # A value the guard cannot expand at all - a format string, not a known label - with a rule that
    # names a value outside it. The guard must say it could not rebuild the sentence, because calling
    # that rule dead is a claim about the engine that the guard is in no position to make.
    steel_note_gap = ("Provided steel ${String.format(\"%.0f\", ast)} mm2 exceeds the 4.0% limit of "
                      "${positionWord(position)}: increase the section")
    tmp = tempfile.mkdtemp()
    try:
        build(tmp, r"^Provided steel ([\d.]+) mm2 exceeds the ([\d.]+)% limit of an interior column: "
                   r"increase the section$", steel_note_gap)
        r = run(tmp)
        if r.returncode != 1 or "UNVERIFIED" not in r.stdout:
            failures.append(
                "a rule blocked only by an unexpandable interpolation was not reported as UNVERIFIED "
                "(exit %d): %s" % (r.returncode, r.stdout.strip()))
        if "  DEAD " in r.stdout:
            failures.append(
                "a rule blocked only by an unexpandable interpolation was still called DEAD: %s"
                % r.stdout.strip())
    finally:
        shutil.rmtree(tmp, ignore_errors=True)

    # ── Dec 19: the axis expansion must not become a pattern that matches anything ────────
    # The biaxial column note names the axis it is about. The guard now expands that axis, so the rule
    # can name the sentence the engine really writes. The two cases below are the other side of it: a
    # note that states a different relation, or drops the "using e_min for design" half, must still be
    # reported dead. Without them the expansion would pass a note the rule does not describe.
    emin_note = ("ECP 203-2025 4-2-1-3 item c, Eq 4-11: actual e about ${governing.axis} = "
                 "${String.format(\"%.1f\", appliedMomentMm / Pu)} mm < e_min=${String.format(\"%.1f\", eMin)} mm"
                 " \u2192 using e_min for design")
    emin_rule = (r"^ECP 203-2025 4-2-1-3 item c, Eq 4-11: actual e about [xy] = [\d.]+ mm < "
                 r"e_min=[\d.]+ mm \u2192 using e_min for design$")

    tmp = tempfile.mkdtemp()
    try:
        build(tmp, emin_rule, emin_note)
        r = run(tmp)
        if r.returncode != 0:
            failures.append(
                "a rule naming the axis expansion was reported dead (exit %d): %s"
                % (r.returncode, r.stdout.strip()))
    finally:
        shutil.rmtree(tmp, ignore_errors=True)

    for label, note in (
        ("drops the using-e_min half",
         "ECP 203-2025 4-2-1-3 item c, Eq 4-11: actual e about ${governing.axis} = "
         "${String.format(\"%.1f\", appliedMomentMm / Pu)} mm < e_min=${String.format(\"%.1f\", eMin)} mm"),
        ("states a different relation",
         "ECP 203-2025 4-2-1-3 item c, Eq 4-11: actual e about ${governing.axis} = "
         "${String.format(\"%.1f\", appliedMomentMm / Pu)} mm > e_min=${String.format(\"%.1f\", eMin)} mm"
         " \u2192 using e_min for design"),
    ):
        tmp = tempfile.mkdtemp()
        try:
            build(tmp, emin_rule, note)
            r = run(tmp)
            if r.returncode == 0:
                failures.append(
                    "a note that %s still passed the axis-expanded rule: %s" % (label, r.stdout.strip()))
        finally:
            shutil.rmtree(tmp, ignore_errors=True)

    for f in failures:
        print("FAIL " + f)
    if failures:
        return 1
    print("note-rule guard case test: dead rule fails, live rule passes, %d scanner shape(s) hold, an "
          "unparseable file is named as such, a rule that names an expandable interpolation passes, and "
          "one blocked by an unexpandable interpolation is UNVERIFIED rather than DEAD, and the axis expansion "
          "does not pass a note that states a different relation"
          % len(AWKWARD_SOURCES))
    return 0


if __name__ == "__main__":
    sys.exit(main())
