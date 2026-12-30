#!/usr/bin/env python3
"""no_page_citations must not be defeated by capitalisation, by the Arabic
word for printed or page, or by the bare "printed <page>" form.

Run: python3 tools/guards/test_no_page_citations_case.py
"""
import importlib.util, json, subprocess, sys, tempfile
from pathlib import Path

spec = importlib.util.spec_from_file_location("g", Path(__file__).with_name("no_page_citations.py"))
g = importlib.util.module_from_spec(spec); spec.loader.exec_module(g)
hit = g.matches

# Dec 30: the rule cases below run the guard as a program - --root and --baseline - instead of calling main() on an
# imported module with its globals patched. An import-only case proves the matcher and never the program CI starts:
# its argument handling, the baseline file it reads and the exit code were all untested. The pattern tables above
# stay in process because matches() is a pure function with no program surface; the rules that CI depends on now go
# through the program.
GUARD = Path(__file__).with_name("no_page_citations.py")

MUST_CATCH = {
    "capital P, page, range": "Printed page 4-58, clause c",
    "capital P, range": " *  - Printed 6-61: tension min",
    "capital P with dot": "ECP 6-8-1-3 (W) P. 6-80; SO",
    "upper case": "PRINTED P.49 of the code",
    "lower case still caught": "printed pp.6-61/6-62",
    "PDF capitalised": "Pdf Page 79",
    # Dec 22: the PDF's own page number with no page word in front of it. The two PDF patterns both wanted a page
    # word after "PDF", so these three shapes were outside the guard.
    "PDF bare page": " * ECP 203-2025 6-4-7 (\u0648) (PDF 246): a column side of 300 mm or less",
    "PDF bare pages, a list": "// (printed pp.4-27, 4-28; PDF 107, 108): concrete only",
    "PDF chapter-page": "// (PDF 4-6)",
    # Dec 8: the four families that were outside the guard entirely.
    "Arabic printed, dotted page": "// \u062c\u062f\u0648\u0644 21.2.2 (\u0645\u0637\u0628\u0648\u0639 \u0635.169)\u060c",
    "Arabic printed, chapter-page range": "// (\u0645\u0637\u0628\u0648\u0639 \u0664-\u0665\u0660 \u0625\u0644\u0649 \u0664-\u0665\u0663):",
    "Arabic printed, bare page": "// \u0627\u0644\u0628\u0646\u062f 6-2-1-6-3 (\u0645\u0637\u0628\u0648\u0639 6-8):",
    "Arabic sad abbreviation": "// \u062c\u062f\u0648\u0644 7.6.1.1 (\u0635 47) \u0648\u062c\u062f\u0648\u0644 8.6.1.1 (\u0635 61)",
    "Arabic sad with dot": "// (24.4.3.2 \u0635.197)",
    "Arabic page word, Latin digits": "// \u0635\u0641\u062d\u0629 4-10",
    "Arabic page word, Arabic-Indic digits": "// \u0635\u0641\u062d\u0629 \u0664-\u0661\u0660",
    "bare printed page": "// SBC 304-CR-18 Table 7.6.1.1 (printed 48): As,min",
    # Dec 11: the shape that sat in the baseline. A citation string that names the table and then the page, printed
    # to a bar row as "ES 262-2/2021 Table 2, printed 8: area 201 mm2, mass 1.58 kg/m". The pattern caught it; the
    # baseline was what let it through, so this case keeps the pattern honest while the baseline is emptied.
    "printed page inside a citation string": "ES 262-2/2021 Table 2, printed 8: area 201 mm2, mass 1.58 kg/m",
    "printed page with words between": "// as printed on page 6-46.",
    "printed dotted page range": "// (Table B4.1b case 10, printed 16.1-18)",
    "printed page of a translation": "// 24.4.3.3 (printed 636 of the supplied translation).",
    "printed page over a slash": "// (printed 197/194): per metre of flight",
    # Dec 22: a full stop after the number ends a sentence, it does not start a clause number. Both of these were
    # invisible to the guard before, because it refused any dot after the digits to keep "printed 8.3.1.1" out.
    "printed page, sentence period": "// Table 20.6.1.3.1, printed 165. Not exposed to weather: beams 40 mm.",
    "printed page, sentence period, table first": "// Table 24.4.3.2, printed 636. h = 200: fy 360 and 400",
    # Dec 10: the Arabic word order the guard was blind to.
    "Arabic page word before printed word": "// (\u0627\u0644\u062c\u062f\u0648\u0644 8-3، \u0635\u0641\u062d\u0629 \u0645\u0637\u0628\u0648\u0639\u0629 123)",
    "Arabic page word with the article": "// \u0627\u0644\u062c\u062f\u0648\u0644 8-3، \u0627\u0644\u0635\u0641\u062d\u0629 \u0627\u0644\u0645\u0637\u0628\u0648\u0639\u0629 123",
    "Arabic page word, Arabic-Indic digits": "// \u0627\u0644\u0635\u0641\u062d\u0629 \u0627\u0644\u0645\u0637\u0628\u0648\u0639\u0629 \u0661\u0662\u0663",
    # Dec 16: the plural. "printed pages 4-18" put one letter between the printed
    # word and the number, so the "printed page <digit>" pattern never saw it and
    # three files carried it.
    "printed pages, plural with a range": " * Shear design of a column section to ECP 203/2025 4-2-2-1, printed pages 4-17 to 4-21.",
    "printed pages, plural joined by and": " * ECP 203/2025 6-8-1-3 (\u0648) and 6-8-2-2-6 (\u0623), printed pages 6-80 and 6-84.",
    # Dec 11: the shapes that shipped inside values-ar because an invisible mark
    # sat between the page word and the number. These are the three column notes
    # as they were written before the fix, with their LRM / RLM characters intact.
    "Arabic sad, LRM before the number": "    <string name=\"note_col_rho_min_ref\">\u200f\u200eECP 203-2025\u200e \u0627\u0644\u0628\u0646\u062f \u200e6-4-7\u200e (\u0623)\u060c \u0635 \u200e6-55\u200e: \u200e\u03c1min\u200e = \u200e0.80%\u200e</string>",
    "Arabic sad, RLM before the number": "    <string name=\"x\">\u200f\u0635 \u200f47</string>",
    "printed page, LRM before the number": "// printed \u200e4-58 in the code",
    "bare p. with LRM": "// (P.\u200e 6-80)",
    # Dec 17: the locator shapes a note actually writes. Every one of these was
    # green before the widening, and none of them adds a line to the tree today -
    # which is why the guard was blind to them, not why they were safe.
    "see page": "// see page 42 for the table",
    "on page": "// as noted on page 42",
    "page of": "// page 42 of the supplied code",
    "see the page": "// see the page 42 note",
    "pages, plural, no printed word": "// pages 4-17 to 4-21",
    "printed pp, no dot": "// SBC 304-CR-18 (printed pp 42): As,min",
    "printed p, no dot": "// (printed p 42)",
    "p with Arabic-Indic digits, no dot": "// (p \u0664\u0662)",
    # Dec 17: the other half of the bar-size fix. A bare page number after the printed
    # word is still a citation; only a bar size is not.
    "Arabic printed, bare page number": "// \u0645\u0637\u0628\u0648\u0639 47",
    # Dec 24: the other direction of the same change. These are the lines in the tree that only the bare
    # "printed <n>" form catches, and they are real citations - so widening the subject test must not take any of
    # them, and each is named here rather than left to the tree to notice.
    "bare printed page, a table's diameters": "// 12, 16, 20 and 25 mm are ES 262-2/2021 Table 2 diameters (printed 8) and 18",
    "bare printed page, twice in a test name": "fun `printed 56 geometry and printed 197 temperature minima`()",
    "bare printed page, a translation": "// 24.4.3.3 (printed 636 of the supplied translation).",
    "bare printed page, a table then a sentence period": "// Table 20.6.1.3.1, printed 165. Not exposed to weather: beams 40 mm.",
    "bare printed page, a table then a sentence period, second": "// Table 24.4.3.2, printed 636. h = 200: fy 360 and 400",
    # Dec 27: the pair for the narrowing below. A bare integer range after the printed word is still a page.
    "printed page range, the real shape": "// printed 129-131",
    "printed page range in a note": "// Eq 4-29 (printed 4-19)",
}
MUST_NOT = {
    "bare clause number": "ECP 6-8-1-3 (W)",
    "table reference": "Table 4-9 (permitted alternative)",
    "clause with item": "4-2-5-4-1 clause c: a splice",
    "year": "ECP 203-2025: lb from Eq. [4-66]",
    "variable p.depth": "val d = P.depth",
    "the verb, capitalised": "Printed copies are kept in the office",
    # Dec 8: the shapes the wider patterns must still leave alone.
    "the verb, decimal": "// formats \"%.2f\", so they printed 0.00 / 0.00.",
    "the verb, with a letter": "// the old fallback kept 16 mm and printed 13T16.",
    "the verb, underscore": "fun `compression controlled rib takes the printed 0_65 and fails`()",
    "the verb, percent": "fun `a marked ratio, not a printed 200 percent`()",
    "the verb, unit": "// The sheet printed 60 db, which no clause gives.",
    # Dec 22: the verb has a subject, and that is what tells it from the citation. The footing lane's comment
    # counted bars and was read as a citation of page 19.
    "the verb, a list of counts": "// the drawing printed 19 and 28 and the engine stored 18 and 28",
    "the verb, one count of a list": "// the sheet printed 18 and 28 on the same row",
    "the verb, a sentence period after the count": "// under a callout that printed 105.",
    "a dotted clause number after the printed word": "// for a slab without drop panels or 100 mm with them (printed 8.3.1.1 (a) and (b)).",
    "the verb, year": "// every value cited to the printed 2018 text.",
    "Arabic prose, as printed": "// (Table 22.6.6.2 \u0643\u0645\u0627 \u0647\u0648 \u0645\u0637\u0628\u0648\u0639 \u064a\u0630\u0643\u0631 22.6.4.2 \u0641\u0642\u0637)",
    "Arabic prose, the printed limit": "// \u0623\u0642\u0644 \u062a\u0633\u0644\u064a\u062d\u0627\u064b \u0645\u0646 \u0627\u0644\u062d\u062f \u0627\u0644\u0645\u0637\u0628\u0648\u0639.",
    "plate girder section name": "plateGirder(\"PG 600x250x12x8\", 600.0, 250.0, 12.0, 8.0),",
    "a load called P": " * Case A: P 600, D 600, 3.5 D, embedment 15 m",
    "PDF layout comment": "// === Page 1: Frame Geometry + Drawing ===",
    # A version is dotted and a page is not: the number after PDF must not run into a decimal.
    "PDF format version": "// the header reads %PDF 1.7 and the body starts at once",
    "PDF file name": "// exportPdf(\"beam-sheet.pdf\")",
    # Dec 17: the two boundaries the widening stops at, each measured on the tree.
    # A bare "page <n>" added three lines and all three were these shapes; a bare
    # Latin "p <n>" added 356, every one a variable or a load. Both stay out.
    "bare page number, page-layout note": "// forced break left page 2 mostly blank.",
    "bare page number, load description": "// beam page 15.0 dead and 10.0 live kN/m",
    "bare p, a point variable": "// val p1 = Offset(centerX - dx/2, centerY + dy/2)",
    # Dec 17: a bar size after the printed word is not a page number. These are the lines
    # that made an Arabic note reword itself to satisfy the guard: the note says "the
    # printed limit 5\u00d88 mm/m" and the pattern read the 5 as a page.
    "the printed limit, a bar size": "\u0627\u0644\u062d\u062f \u0627\u0644\u0645\u0637\u0628\u0648\u0639 5\u00d88 \u0645\u0645/\u0645",
    "the printed limit, a D bar": "\u0627\u0644\u062d\u062f \u0627\u0644\u0645\u0637\u0628\u0648\u0639 5D8 \u0645\u0645/\u0645",
    "the printed limit, a spaced bar": "\u0627\u0644\u062d\u062f \u0627\u0644\u0645\u0637\u0628\u0648\u0639 5 \u00d88 \u0645\u0645/\u0645",
    # Dec 24: the verb has a subject, and a subject that is a call or an expression does not end in a letter. The
    # lookbehind asked only for "a letter and a space", so the three lines below - all arithmetic reported in words -
    # were read as citations of page 7 and failed a PR. The fix widens the subject test to the characters a subject
    # can end in: a digit, a closing bracket, a quote or a backtick.
    "the verb, a call result": "// ceil(6.2) printed 7",
    "the verb, an expression": "// floor(450/75) + 1 printed 7",
    "the verb, a call result with a division": "// ceil(465/75) printed 7",
    # Dec 10: the new pattern must leave the app's own page alone.
    "Arabic, this page": "// \u0648\u0647\u0630\u0647 \u0627\u0644\u0635\u0641\u062d\u0629 \u0644\u0627 \u062a\u062a\u062d\u0642\u0642 \u0645\u0646 \u0647\u0630\u0627 \u0627\u0644\u062a\u0641\u0635\u064a\u0644",
    "Arabic, the same row in the table": "// \u0645\u0623\u062e\u0648\u0630\u0629 \u0645\u0646 \u0627\u0644\u0635\u0641 \u0646\u0641\u0633\u0647 \u0641\u064a \u0627\u0644\u062c\u062f\u0648\u0644.",
    # Dec 16: the plural pattern must still leave prose and a table number alone.
    "the plural with no number after it": " * chapter 3 is six printed pages of load tables",
    "a table number after the printed word": " * one printed row of Table 4-1",
    # Dec 27: a clause reference is not a page reference, and the word "printed" does not change that.
    # Two test names in a lane failed CI as if they carried page numbers: "printed 6-24b" is ECP 203 clause
    # 6-24 item b. The rule now: a letter, or a further dash group, directly after the second number makes it
    # a clause; a bare integer range is a page.
    "a clause item after the printed word": "fun `C_AB is the printed 6-24b value`()",
    "a clause item, the other spelling": "fun `J_cy edge is the printed 6-24a, term by term`()",
    "a clause five groups deep after the printed word": "// (printed 6-2-1-1-1)",
    "a dotted clause with a dash after it": "// printed 18.7.5.4-1",
    # Dec 11: stripping the bidi marks must not turn ordinary Arabic prose into a citation.
    "Arabic note with marks, no page": "    <string name=\"note_col_ties\">\u200f\u0643\u0627\u0646\u0627\u062a \u0642\u0637\u0631 %1$s \u0645\u0645 \u0643\u0644 %2$s \u0645\u0645</string>",
    "Arabic clause with marks, no page": "    <string name=\"n\">\u200f\u200eECP 203-2025\u200e \u0627\u0644\u0628\u0646\u062f \u200e6-4-7\u200e (\u0623): \u200e\u03c1min\u200e = \u200e0.80%\u200e</string>",
}
# ── Dec 27: a guard that measured nothing is not a guard that found nothing ──────────────
# With ROOTS pointing at a directory that does not exist, the guard used to print "none new" and exit 0 having
# read no file at all. Nothing downstream can tell that from a pass, which is the one failure a guard cannot
# survive: a renamed folder or a typo in ROOTS turns the check off and leaves the green behind.
#
# ── Dec 27: the two cases the mutation probe found missing ─────────────────
# The `files` form runs main() over a scan root of its own: one case is the ceiling's boundary, the other is a
# file the scan must not read at all. The `roots` form is the zero-scan case above.

def run_main(files=None, ceiling_delta=0, empty_baseline=False, roots=None, argv=()):
    """Run the guard as a program over a tree of its own: (exit code, output).

    `roots` gives the root to scan - a path that does not exist for the zero-scan case, () for a root that exists and
    holds nothing. `files` writes a tree of its own and, unless `empty_baseline`, ratchets the baseline from it with
    the guard's own --write-baseline, which is the only way to get a baseline that describes the fixture; the
    ceiling_delta then lowers every count to make the file over its ceiling by that many.
    """
    with tempfile.TemporaryDirectory() as tmp:
        tmpd = Path(tmp)
        baseline = tmpd / "baseline.json"
        args = [sys.executable, str(GUARD), "--baseline", str(baseline)]
        if roots is not None:
            if roots:
                root = Path(roots[0])
            else:
                root = tmpd / "empty-root"
                root.mkdir(parents=True, exist_ok=True)
            args += ["--root", str(root)]
            baseline.write_text("{}", encoding="utf-8")
        else:
            root = tmpd / "repo"
            for name, body in (files or {}).items():
                path = root / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(body, encoding="utf-8")
            args += ["--root", str(root)]
            if empty_baseline:
                baseline.write_text("{}", encoding="utf-8")
            else:
                wrote = subprocess.run(args + ["--write-baseline"], capture_output=True, text=True, timeout=120)
                if not baseline.exists():
                    # The guard does not accept --root/--baseline: say so, rather than failing in the JSON read below.
                    return 2, "the guard did not write a baseline from its own tree (exit %d): %s" % (
                        wrote.returncode, (wrote.stdout + wrote.stderr).strip()[:300])
                data = json.loads(baseline.read_text(encoding="utf-8"))
                baseline.write_text(json.dumps({k: max(0, v - ceiling_delta) for k, v in data.items()}),
                                    encoding="utf-8")
        proc = subprocess.run(args + list(argv), capture_output=True, text=True, timeout=120)
        return proc.returncode, proc.stdout + proc.stderr


TWO = "// printed p.4-58\n// printed p.6-61\n"

bad = []
code, out = run_main({"A.kt": TWO})
print(("ok   " if code == 0 else "FAIL ") + "pass   a file exactly at its ceiling")
code == 0 or bad.append("a file exactly at its ceiling must pass: %s" % out.strip()[:200])

code, out = run_main({"A.kt": TWO}, ceiling_delta=1)
print(("ok   " if code == 1 else "FAIL ") + "catch  a file one citation over its ceiling")
code == 1 or bad.append("a file one over its ceiling must fail: %s" % out.strip()[:200])

code, out = run_main({"A.kt": "val a = 1\n", "notes.md": "// printed p.4-58\n"}, empty_baseline=True)
print(("ok   " if code == 0 else "FAIL ") + "ignore a non-source file in a scan root")
code == 0 or bad.append("a .md file inside a scan root must not be read: %s" % out.strip()[:200])

for name, s in MUST_CATCH.items():
    ok = hit(s); print(("ok   " if ok else "FAIL ") + "catch   " + name); ok or bad.append(name)
for name, s in MUST_NOT.items():
    ok = not hit(s); print(("ok   " if ok else "FAIL ") + "ignore  " + name); ok or bad.append(name)
for name, roots in {
    "a scan root that does not exist": ("/nonexistent-root-for-the-case-test",),
    "a scan that reads no source file": (),
}.items():
    code, out = run_main(roots=roots)
    ok = code == 1 and ("ROOT" in out or "SCAN" in out)
    print(("ok   " if ok else "FAIL ") + "catch   " + name)
    ok or bad.append(name)

# The guard still reads the repository it lives in when no --root is given, which is what CI runs.
proc = subprocess.run([sys.executable, str(GUARD)], capture_output=True, text=True, timeout=300)
out = proc.stdout + proc.stderr
ok = proc.returncode == 0 and "no such directory" not in out and "none new" in out
print(("ok   " if ok else "FAIL ") + "pass   the real source tree is still scanned" + ("" if ok else " -> " + out.strip()[:200]))
ok or bad.append("the real tree")

# A citation split over two lines or two literals is still a citation a reader sees. Both shapes were invisible:
# the scan read one physical line at a time, so "// printed page" followed by "// 4-6", and "printed p." + "4-58",
# printed a page number that nothing counted. Measured on a green tree before the fix: 167 lines in 69 files with
# all four of the shapes below added to it.
SPLIT = """// printed page
// 4-6
val a = "printed p." + "4-58"
val b = "PDF page " +
    "79"
val c = "printed page 4-58"
"""
with tempfile.TemporaryDirectory() as tmp:
    root = Path(tmp) / "src"
    root.mkdir()
    (root / "A.kt").write_text(SPLIT, encoding="utf-8")
    old_roots = g.ROOTS
    try:
        g.ROOTS = [str(root)]
        found = g.cites()
    finally:
        g.ROOTS = old_roots
n = sum(found.values())
ok = n == 4
print(("ok   " if ok else "FAIL ") + "catch   a citation split over two lines or two literals")
ok or bad.append("split citations: expected 4, found %d (%s)" % (n, found))

sys.exit(1 if bad else 0)
