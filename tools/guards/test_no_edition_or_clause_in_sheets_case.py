#!/usr/bin/env python3
"""no_edition_or_clause_in_sheets must catch a bare clause number, an edition year (four digits
or the two-digit suffix of a code designation), the Arabic-Indic spelling of the same numbers
and a year hidden behind a Kotlin escape. It must pass a clause number whose code is named in
the same string, which is the wording the sheets use, and leave a date, a decimal, a unit and a
comment alone.

Two halves. The first is the pattern table: every shape below is a string literal or a
resource string, exactly as the guard reads it. The second plants a violation in a scratch
tree and runs the guard against it, because a pattern test proves the regex and only a run
proves the guard - that it discovers the file, names the line and exits non-zero, and that
the baseline it carries can only shrink.

Run: python3 tools/guards/test_no_edition_or_clause_in_sheets_case.py
"""
import importlib.util
import json
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("g", HERE / "no_edition_or_clause_in_sheets.py")
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)

hit = lambda s: bool(g.violations_in(s))

MUST_CATCH = {
    "bare dotted clause, no code in front of it": '"Minimum steel is 7.7.3.3 in the print"',
    "bare dashed clause, no code in front of it": '"Punching per 4-2-2-3 at the drop edge"',
    "bare clause in parentheses": '"Equivalent-frame analysis (6-2-5-4; not implemented)"',
    "bare table number": '"vu exceeds 0.66 sqrt(fc) (Table 22.6.6.2)"',
    "code with a four-digit edition year": '"ECP 203-2025 6-2-1-1-1(a)"',
    "edition year alone": '"ECP 203-2025"',
    "code designation with a two-digit edition": '"SBC 304-CR-18 25.5.5.1"',
    "another code designation": '"ACI 318M-14 25.2.3"',
    "edition year of an older print": '"SBC 301-CR-2007"',
    "Arabic-Indic clause digits, no code": '"\u0627\u0644\u0628\u0646\u062f \u0664-\u0662-\u0662-\u0663"',
    "Arabic-Indic dotted clause, no code": '"\u062c\u062f\u0648\u0644 \u0662\u0661.\u0662.\u0662"',
    "Arabic-Indic edition year": '"ECP \u0662\u0660\u0662\u0665"',
    "year behind a Kotlin escape": '"\\u2066Shear \\u2067ECP 203-2025\\u2069"',
    "clause in a resource string, no code": "Minimum steel is 25.5.1.1",
    "ASCE with an edition": '"ASCE 7-16 ' + chr(167) + '12.8.1.1"',
    "ASCE table with an edition": '"ASCE 7-16 Table 12.12-1"',
    "AISC with an edition": '"AISC 360-16 Chapter D"',
    "AISC with the other edition": '"AISC 360-22 ' + chr(167) + 'J3.3"',
    # The hyphen trap. A clause written with the code's own designation hyphen - "ACI 318-22.4"
    # for clause 22.4 of ACI 318 - has the shape of an edition suffix, and the dotted part alone
    # is two groups, which the clause shapes do not reach. It is caught by shape, not by the
    # four-digit year rule, and it has to stay caught: the repair is to write the clause with a
    # space, and a guard that let it through would leave a reader with "ACI 318-22.4" on a sheet.
    "clause wearing the code designation's hyphen": '"ACI 318-22.4 25.2.3"',
    "clause wearing the hyphen, ECP spelling": '"SBC 304-22.4 at the joint"',
    "edition suffix on a string whose clause is otherwise allowed": '"SBC 304-CR-18 7.7.3.8.1-2"',
}

KINDS = {
    "a four-digit year is a year": ('"ECP 203-2025 6-2-1-1-1(a)"', ["year"]),
    "a two-digit code edition is a year": ('"SBC 304-CR-18 25.5.5.1"', ["year"]),
    "a bare clause is a bare clause": ('"Minimum steel is 7.7.3.3"', ["bare-clause"]),
    "a code with its clause is nothing": ('"ECP 6-2-1-1-1(a)"', []),
    "the hyphen form is a year, not a bare clause": ('"ACI 318-22.4 25.2.3"', ["year"]),
    "an ASCE edition is a year": ('"ASCE 7-16 ' + chr(167) + '12.8.1.1"', ["year"]),
    "an AISC edition is a year": ('"AISC 360-16 Chapter D"', ["year"]),
}

MUST_NOT = {
    "code and clause, no year": '"ECP 6-2-1-1-1(a)"',
    "the approved slab wording": '"SBC 304 Table 7.6.1.1 for one-way, Table 8.6.1.1 for two-way"',
    "the approved termination wording": '"SBC 304 7.7.3.8.1-2"',
    "a bare code number": '"SBC 304 6-8-1-3 (W)"',
    "the Arabic name of the code": '"\u0627\u0644\u0643\u0648\u062f \u0627\u0644\u0645\u0635\u0631\u064a 6-2-1-1-1(a)"',
    "date": '"Generated 2025-12-10"',
    "copyright year": '"Copyright \u00a9 2024-2025 Eng. Ahmed Magdy"',
    "division by a four-digit number": '"Madd = Pu x lambda^2 x t / 2000"',
    "date with slashes": '"10/12/2025"',
    "decimal value": '"0.45 x 400 / 1.15 = 156.5"',
    "two-group range": '"cover 40-50 mm"',
    "three bar diameters": '"3-16-20 ties"',
    "unit": '"lap = 640 mm"',
    "ratio": '"1.3 lb = 1011.2 mm"',
    "key material": '"CivilEngineerPro_2024_AhmedMagdy"',
    "escape that only looks like a year": '"\\u2066Fixed\\u2069"',
    "Arabic bidi marks alone": '"\\u2066\\u2067\\u2069"',
    "equation tag in prose": '"Eq. 4-66 with beta 0.45"',
    # The pass side of the same shape: the code, a space, then the clause. Nothing here is an
    # edition, and the clause is the code's own number.
    "code, space, dotted clause": '"ACI 318 22.4.4.2"',
    "ASCE clause, no edition": '"ASCE 7 ' + chr(167) + '12.8.7"',
    "ASCE table, no edition": '"ASCE 7 Table 12.12-1"',
    "AISC clause, no edition": '"AISC 360 Chapter J3"',
    "AISC clause in brackets, no edition": '"AISC 360 (3.1.1)"',
    "three-part version": '"1.0.0"',
    "v-prefixed version": '"v1.7.0"',
    "version with a build number": '"2.0.0"',
}

Q = chr(34)

# Source-level cases. These go through check_kotlin rather than violations_in because the marker
# and the placeholder are facts about the source line, not about the rendered text.
def kinds_of(src):
    return [kinds for _line, _rendered, kinds in g.check_kotlin(src)]

MARKED_OK = 'val note = ' + Q + 'Minimum wall thickness 120 mm (6-5-1-1)' + Q + '  // no-citation: a regex, never printed'
MARKED_NO_REASON = 'val note = ' + Q + 'Minimum wall thickness 120 mm (6-5-1-1)' + Q + '  // no-citation:'
MARKED_TWO = 'val pair = ' + Q + 'Minimum thickness (6-5-1-1)' + Q + ' to ' + Q + 'the (6-5-2-2-2) limit' + Q + '  // no-citation: a regex'
MARKED_NEXT_LINE = '// no-citation: a regex\nval note = ' + Q + 'Minimum wall thickness (6-5-1-1)' + Q
LEADING_PLACEHOLDER = 'val note = ' + Q + '$codeName 25.4.2 with Table 25.4.2.2' + Q
MIDDLE_PLACEHOLDER = 'val note = ' + Q + 'not satisfied within $MAX_STUD_LINES lines (22.6.4.2)' + Q

SOURCE_CASES = {
    "a marked pattern with a reason is excused": (MARKED_OK, []),
    "a marker with no reason is itself a failure": (MARKED_NO_REASON, [["exclusion-without-reason"]]),
    "a marker on a line with two strings excuses neither": (MARKED_TWO, [["ambiguous-exclusion"], ["ambiguous-exclusion"]]),
    "a marker on the line above excuses nothing": (MARKED_NEXT_LINE, [["bare-clause"]]),
    "a code supplied by a leading placeholder is not bare": (LEADING_PLACEHOLDER, []),
    "a placeholder in the middle does not excuse the clause": (MIDDLE_PLACEHOLDER, [["bare-clause"]]),
}

bad = []
for name, s in MUST_CATCH.items():
    ok = hit(s)
    print(("ok   " if ok else "FAIL ") + "catch   " + name)
    ok or bad.append(name)
for name, s in MUST_NOT.items():
    ok = not hit(s)
    print(("ok   " if ok else "FAIL ") + "ignore  " + name)
    ok or bad.append(name)
for name, (src, expected) in SOURCE_CASES.items():
    got = kinds_of(src)
    ok = got == expected
    print(("ok   " if ok else "FAIL ") + "source  " + name + ("" if ok else " - got %r" % (got,)))
    ok or bad.append(name)
for name, (s, expected) in KINDS.items():
    got = g.violations_in(s)
    ok = got == expected
    print(("ok   " if ok else "FAIL ") + "kind    " + name + ("" if ok else " - got %r" % (got,)))
    ok or bad.append(name)


# ── The planted violation: a scratch tree, the guard run against it, restored afterwards. ──
PLANTED = """package com.civileg.app.domain.calculations

object PlantedSheet {
    val note = "Punching per 4-2-2-3 at the drop edge"
}
"""
CLEAN = """package com.civileg.app.domain.calculations

object PlantedSheet {
    val note = "Punching at the drop edge"
}
"""
REL = "app/src/main/java/com/civileg/app/domain/calculations/PlantedSheet.kt"
BASELINE_REL = "tools/guards/edition_or_clause_baseline.json"


def run(root):
    return subprocess.run(
        [sys.executable, str(HERE / "no_edition_or_clause_in_sheets.py"), "--root", str(root)],
        capture_output=True, text=True,
    )


def case(name, ok, detail=""):
    print(("ok   " if ok else "FAIL ") + "run     " + name + ((" - " + detail) if detail and not ok else ""))
    ok or bad.append(name)


with tempfile.TemporaryDirectory() as tmp:
    root = Path(tmp)
    target = root / REL
    target.parent.mkdir(parents=True)
    (root / "tools/guards").mkdir(parents=True)

    target.write_text(PLANTED, encoding="utf-8")
    first = run(root)
    case("a planted clause number fails", first.returncode == 1, first.stdout + first.stderr)
    case("the failure names the file", "PlantedSheet.kt" in first.stdout, first.stdout)
    case("the failure names the line", "Line 4" in first.stdout, first.stdout)
    case("the failure names the kind", "[bare-clause]" in first.stdout, first.stdout)

    # The baseline can absorb today's violations, but not one more.
    (root / BASELINE_REL).write_text(json.dumps({REL: 1}), encoding="utf-8")
    baselined = run(root)
    case("a baselined violation passes", baselined.returncode == 0, baselined.stdout + baselined.stderr)

    target.write_text(PLANTED.replace("}", '    val also = "ECP 203-2025"\n}'), encoding="utf-8")
    grown = run(root)
    case("a second violation in a baselined file fails", grown.returncode == 1, grown.stdout)
    case("the growth is reported as a count", "1 -> 2" in grown.stdout, grown.stdout)

    target.write_text(CLEAN, encoding="utf-8")
    shrunk = run(root)
    case("a fixed baselined file asks for the baseline to shrink",
         shrunk.returncode == 1 and ("lower the baseline" in shrunk.stdout or "remove them" in shrunk.stdout),
         shrunk.stdout)

    # A comment citing the same clause is how the code is traced to its source, and is not printed.
    target.write_text(CLEAN.replace("object PlantedSheet {",
        "// ECP 203-2025 4-2-5-4-1 item \u062f: the print gives the lap as the bond length\nobject PlantedSheet {"), encoding="utf-8")
    (root / BASELINE_REL).unlink()
    commented = run(root)
    case("a comment citing the clause passes", commented.returncode == 0, commented.stdout + commented.stderr)

    # A block comment and a KDoc block are comments too, and neither reaches a reader.
    target.write_text(CLEAN.replace("object PlantedSheet {",
        "/* ECP 203-2025 4-2-5-4-1 item \u062f: the lap is the bond length, read on the page */\nobject PlantedSheet {"), encoding="utf-8")
    block = run(root)
    case("a literal inside a block comment passes", block.returncode == 0, block.stdout + block.stderr)

    target.write_text(CLEAN.replace("object PlantedSheet {",
        "/**\n * The sheet used to print \"4-2-5-4-1\" and \"ECP 203-2025\" here; both are gone.\n */\nobject PlantedSheet {"), encoding="utf-8")
    kdoc = run(root)
    case("a literal inside a KDoc block passes", kdoc.returncode == 0, kdoc.stdout + kdoc.stderr)

    # The comment ends where it ends: a literal after it on the same line is printed.
    target.write_text(CLEAN.replace("object PlantedSheet {",
        "/* reviewed */ object PlantedSheet {\n    val also = \"4-2-5-4-1\"\n}"), encoding="utf-8")
    after = run(root)
    case("a literal after a block comment on the same line is caught", after.returncode == 1, after.stdout)

    # A comment marker inside a string does not open a comment, or it would hide the rest of the file.
    target.write_text(CLEAN.replace("object PlantedSheet {",
        "object PlantedSheet {\n    val also = \"/* 4-2-5-4-1\"\n}"), encoding="utf-8")
    in_string = run(root)
    case("a comment marker inside a string does not open a comment", in_string.returncode == 1, in_string.stdout)

    # A line comment containing a block opener must not open a phantom block that runs to the
    # next real block comment and excuses every literal in between - the failure direction that
    # lets a guard look away.
    target.write_text(CLEAN.replace("object PlantedSheet {",
        "object PlantedSheet {\n    // the print puts the lap note /* here, in the column note\n    val also = \"4-2-5-4-1\"\n    /* reviewed against the print */\n}"), encoding="utf-8")
    phantom = run(root)
    case("a line comment containing a block opener excuses nothing", phantom.returncode == 1, phantom.stdout)

    # The same shape from the other side: a string containing // is a string, not a comment.
    target.write_text(CLEAN.replace("object PlantedSheet {",
        "object PlantedSheet {\n    val also = \"// 4-2-5-4-1\"\n}"), encoding="utf-8")
    string_slash = run(root)
    case("a literal inside a string that contains // is still caught", string_slash.returncode == 1, string_slash.stdout)

    # A string template is read whole: a clause number that sits next to an interpolation is not
    # bare because the interpolation happens to end the literal. The nested quotes below are what
    # used to split one printed string into three, and the third piece looked bare.
    target.write_text(CLEAN.replace("object PlantedSheet {",
        "object PlantedSheet {\n    fun fmt(x: Double) = x\n    val also = \"SBC 304 22.5: Vc = ${String.format(\"%.1f\", fmt(1.0))} kN, limit 22.5.5.1\"\n}"), encoding="utf-8")
    template_ok = run(root)
    case("a template that names the code before an interpolation passes", template_ok.returncode == 0, template_ok.stdout + template_ok.stderr)

    target.write_text(CLEAN.replace("object PlantedSheet {",
        "object PlantedSheet {\n    fun fmt(x: Double) = x\n    val also = \"Vc = ${fmt(1.0)} kN at the 22.5.5.1 limit\"\n}"), encoding="utf-8")
    template_bare = run(root)
    case("a bare clause next to an interpolation is still caught", template_bare.returncode == 1, template_bare.stdout)

    # The hyphen trap through the whole guard, not only through the pattern: a clause written
    # with the code designation's hyphen must fail the run, and the message must say which half
    # of the rule it broke, because the two halves have different repairs.
    target.write_text(CLEAN.replace("object PlantedSheet {",
        "object PlantedSheet {\n    val also = \"ACI 318-22.4 25.2.3\"\n}"), encoding="utf-8")
    hyphen = run(root)
    case("a clause wearing the code designation's hyphen fails the run", hyphen.returncode == 1, hyphen.stdout)
    case("the hyphen form is reported as a year", "[year]" in hyphen.stdout, hyphen.stdout)

    # The marker is a fact the run has to honour: a marked pattern with a reason passes, and the
    # same line without a reason fails on its own kind.
    target.write_text(CLEAN.replace("object PlantedSheet {",
        "object PlantedSheet {\n    val pattern = \"^(6-5-1-1)$\"  // no-citation: a regex, never printed\n}"), encoding="utf-8")
    marked = run(root)
    case("a marked pattern with a reason passes the run", marked.returncode == 0, marked.stdout + marked.stderr)

    target.write_text(CLEAN.replace("object PlantedSheet {",
        "object PlantedSheet {\n    val pattern = \"^(6-5-1-1)$\"  // no-citation:\n}"), encoding="utf-8")
    unmarked = run(root)
    case("a marker with no reason fails the run", unmarked.returncode == 1, unmarked.stdout)
    case("the missing reason is named", "[exclusion-without-reason]" in unmarked.stdout, unmarked.stdout)

    target.write_text(CLEAN, encoding="utf-8")
    clean = run(root)
    case("a clean tree passes", clean.returncode == 0, clean.stdout + clean.stderr)

# A baselined entry that is not a citation must explain itself, or the next person "fixes" it.
held = g.baseline_note("app/src/main/java/com/civileg/app/utils/exporters/ProfessionalEnglishPdfReporter.kt")
case("the held entry names its owner and what happens when it goes",
     "beam report lane" in held and "must fall" in held, held)
substituted = g.baseline_note("app/src/main/java/com/civileg/app/utils/exporters/SteelWarehouseProPdfExporter.kt")
case("the substituted-code entry explains itself",
     "interpolated value" in substituted and "not to delete" in substituted, substituted)
case("an ordinary entry carries no note", g.baseline_note("some/other/File.kt") == "", g.baseline_note("some/other/File.kt"))

sys.exit(1 if bad else 0)
