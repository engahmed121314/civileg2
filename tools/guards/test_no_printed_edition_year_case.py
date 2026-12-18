#!/usr/bin/env python3
"""no_printed_edition_year must catch a printed edition year in either language,
in a Kotlin string or an Android string resource, and must not fire on a clause
number, on a two-digit edition suffix, or on a quoted phrase inside a comment.

It also runs the guard's real entry point against a temporary tree, so the
baseline rules that CI depends on are proven, not assumed. Both directions:
a violating file that is not in the baseline fails and is named, a file whose
count grew fails and is named - and a file whose count fell, or whose strings are
all gone, passes WITHOUT the baseline being edited, and the run says how many
burned down. The ratchet mode is proven too: it rewrites the file, on purpose.

Run: python3 tools/guards/test_no_printed_edition_year_case.py
"""
import contextlib
import importlib.util
import io
import json
import sys
import tempfile
from pathlib import Path

spec = importlib.util.spec_from_file_location("g", Path(__file__).with_name("no_printed_edition_year.py"))
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)
hit = g.matches

MUST_CATCH = {
    "ECP with edition year": "ECP 203-2025 4-2-2-1",
    "SBC with edition year": "SBC 304-CR-2018 7.3.2",
    "ACI with edition year": "ACI 318-2019 clause 18.3",
    "code family then a year in words": "the ECP 203-2025 Eq 4-9 governs",
    "Arabic code name, Latin digits": "الكود المصري 2025",
    "Arabic code name, Arabic-Indic digits": "الكود المصري ٢٠٢٥",
    "bare Arabic code word with a year": "كود 2025",
    # The Arabic two-digit edition: the printed cover of a recent revision is named "٢٥" as often as "٢٠٢٥".
    "Arabic code name, two-digit Arabic-Indic edition": "الكود المصري ٢٥",
    "lower case family": "ecp 203-2025",
    # The two-digit edition suffix. This is the shape the guard could not see while a shear wall sheet printed
    # "ACI 318-14 evaluated from SBC 304-CR-18 text" and the guards job stayed green.
    "the shear-wall line": "ACI 318-14 evaluated from SBC 304-CR-18 text",
    "ACI two-digit suffix": "ACI 318-14 22.5",
    "ACI two-digit suffix, older edition": "ACI 318-11 clause 11.2",
    "ACI with the M": "ACI 318M-19 19.2.2",
    "SBC with CR": "SBC 304-CR-18 7.3.2",
    "AISC steel edition": "AISC 360-16 - Chapter H",
    "lower case two-digit": "aci 318-14",
    # This one used to sit in the table below, as the shape the guard deliberately ignored.
    "two-digit edition suffix": "ACI 318-19 clause 18.3",
}

MUST_NOT_CATCH = {
    "code name with no year": "ECP 203 minimum thickness",
    "clause number": "clause 24.2 of the code",
    "table number": "Table 7.3.1.1 l/250",
    "equation number": "Eq 4-9",
    "copyright with no code family": "© 2025 Civil EG. All rights reserved.",
    "a year in a load value": "live load 2025 N/m2",
    # The refinement that keeps the new shape honest: a section number that follows the code number is not an
    # edition, and neither is a table number or a clause id.
    "a section number after the code number": "ACI 318-22.4: slenderness ratio",
    "a table number": "ECP 203 Table 4-12",
    # What keeps the two-digit Arabic edition honest: a clause, table or equation number after the code word is
    # a reference inside the code, not the edition of it.
    "an Arabic clause number after the code name": "الكود المصري البند ٢٤",
    "an Arabic table number after the code name": "الكود المصري جدول ٢١",
    "a bare Arabic code word and a clause number": "كود ٢٤",
    "a clause id with dashes": "clause 6-4-5",
    "a one-digit suffix": "ACI 318-1",
    "empty": "",
}


def check_patterns():
    failures = []
    for name, text in MUST_CATCH.items():
        if not hit(text):
            failures.append(f"did not catch: {name} -> {text!r}")
    for name, text in MUST_NOT_CATCH.items():
        if hit(text):
            failures.append(f"caught something it should not: {name} -> {text!r}")
    return failures


def check_extraction():
    """The guard reads strings, not comments, and reads both string files."""
    failures = []
    kt = '''val a = "ECP 203-2025 4-2-2-1"
// "SBC 304-CR-2018 7.3.2" is quoted inside a comment and must not count
/* "ACI 318-2019" in a block comment must not count either */
val b = "ECP 203 minimum thickness"
'''
    with tempfile.TemporaryDirectory() as tmp:
        p = Path(tmp) / "Sample.kt"
        p.write_text(kt, encoding="utf-8")
        hits = g.scan_file(p)
        lines = [number for number, _ in hits]
        if lines != [1]:
            failures.append(f"Kotlin scan should find only line 1, found {lines}")

    # A char literal may hold a quote - s.contains('"') is ordinary Kotlin - and a scanner that read that
    # quote as the start of a string swallowed the rest of the line: the edition-year string after it was
    # never seen, and this guard was green over it. Both spellings of the char literal are here.
    chars = """fun a(s: String) = if (s.contains('"')) "ECP 203-2025 4-2-1-2" else s
fun b(s: String) = if (s.contains('\\'')) "SBC 304-CR-2018 7.3.2" else s
"""
    with tempfile.TemporaryDirectory() as tmp:
        p = Path(tmp) / "Chars.kt"
        p.write_text(chars, encoding="utf-8")
        hits = g.scan_file(p)
        lines = [number for number, _ in hits]
        if lines != [1, 2]:
            failures.append(f"a string after a char literal must still be read, found lines {lines}")

    xml = '''<resources>
    <!-- <string name="old">ECP 203-2025</string> -->
    <string name="live">ECP 203-2025 4-2-2-1</string>
    <string name="clean">ECP 203</string>
</resources>
'''
    with tempfile.TemporaryDirectory() as tmp:
        p = Path(tmp) / "strings.xml"
        p.write_text(xml, encoding="utf-8")
        hits = g.scan_file(p)
        if len(hits) != 1:
            failures.append(f"XML scan should find one live string, found {len(hits)}: {hits}")

    wrapped = '''<resources>
    <string name="wrapped">Minimum thickness per
        ECP 203-2025 6-2-1-2-6-2</string>
    <string name="twice">ECP 203-2025 and SBC 304-CR-2018 in one line</string>
</resources>
'''
    with tempfile.TemporaryDirectory() as tmp:
        p = Path(tmp) / "strings.xml"
        p.write_text(wrapped, encoding="utf-8")
        hits = g.scan_file(p)
        if len(hits) != 2:
            failures.append(
                "XML scan should count the wrapped resource and both strings on one line "
                f"(2 hits), found {len(hits)}: {hits}"
            )
    return failures


def _tree(root: Path, literals):
    """A minimal app tree: one Kotlin file whose string literals are given."""
    kt = root / "app" / "src" / "main" / "java" / "Sample.kt"
    kt.parent.mkdir(parents=True, exist_ok=True)
    body = "\n".join(f'val s{i} = "{text}"' for i, text in enumerate(literals))
    kt.write_text(body + "\n", encoding="utf-8")
    return "app/src/main/java/Sample.kt"


def _run(root: Path, baseline: dict, argv=None):
    """Run the guard's real entry point with ROOT and BASELINE pointed at a temp tree."""
    old_root, old_baseline = g.ROOT, g.BASELINE
    path = root / "baseline.json"
    path.write_text(json.dumps(baseline), encoding="utf-8")
    out = io.StringIO()
    try:
        g.ROOT, g.BASELINE = root, path
        with contextlib.redirect_stdout(out):
            code = g.main(list(argv or []))
    finally:
        g.ROOT, g.BASELINE = old_root, old_baseline
    return code, out.getvalue()


def check_baseline_rules():
    """The three rules CI relies on, through main() rather than around it."""
    failures = []
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        rel = _tree(root, ["ECP 203-2025 4-2-2-1"])

        code, out = _run(root, {})
        if code != 1 or "NEW" not in out or rel not in out:
            failures.append(f"an unlisted violating file should fail with NEW; exit {code}: {out.strip()[:200]}")

        code, out = _run(root, {rel: 1})
        if code != 0:
            failures.append(f"a file at its baseline should pass; exit {code}: {out.strip()[:200]}")

        _tree(root, ["ECP 203-2025 4-2-2-1", "SBC 304-CR-2018 25.5.2.1"])
        code, out = _run(root, {rel: 1})
        if code != 1 or "GREW" not in out:
            failures.append(f"a file above its baseline should fail with GREW; exit {code}: {out.strip()[:200]}")

        # A burn-down lands without touching the baseline: the file's count is below its ceiling, and that passes.
        _tree(root, ["ECP 203-2025 4-2-2-1"])
        code, out = _run(root, {rel: 3})
        if code != 0:
            failures.append(f"a file below its baseline should pass; exit {code}: {out.strip()[:200]}")
        if "burned down" not in out or "baseline allows 3" not in out:
            failures.append(f"a burn-down should be printed, not just tolerated: {out.strip()[:200]}")

        # Every string gone from the file is the extreme burn-down and must pass the same way.
        _tree(root, ["ECP 203 minimum thickness"])
        code, out = _run(root, {rel: 1})
        if code != 0:
            failures.append(f"a file that no longer prints a year should pass; exit {code}: {out.strip()[:200]}")

        code, out = _run(root, {})
        if code != 0:
            failures.append(f"a tree with no edition year should pass; exit {code}: {out.strip()[:200]}")

        # Growth is still caught after a burn-down: the ceiling is per file, not a global average.
        _tree(root, ["ECP 203-2025 4-2-2-1"])
        code, out = _run(root, {rel: 0})
        if code != 1 or "GREW" not in out:
            failures.append(f"a file above a ratcheted-down baseline should fail with GREW; exit {code}: {out.strip()[:200]}")

        # The ratchet is deliberate: it rewrites the file with the count as it stands, and then the run is clean.
        _tree(root, ["ECP 203-2025 4-2-2-1"])
        code, out = _run(root, {rel: 3}, ["--write-baseline"])
        if code != 0 or "ratcheted" not in out:
            failures.append(f"the ratchet should rewrite the baseline; exit {code}: {out.strip()[:200]}")
        if json.loads((root / "baseline.json").read_text(encoding="utf-8")) != {rel: 1}:
            failures.append("the ratchet should record the count as it stands, one per file")
    return failures


def main():
    failures = check_patterns() + check_extraction() + check_baseline_rules()
    if failures:
        print("no_printed_edition_year case test: FAILED")
        for f in failures:
            print("  " + f)
        return 1
    print("no_printed_edition_year case test: OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
