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
    # The two families the list was missing. Both print an edition the way the others do, and neither was seen: the
    # guard covered ECP, SBC, ACI and AISC, so an ASCE or an IBC edition on a sheet was invisible.
    "ASCE loading edition": "ASCE 7-16 base shear",
    "IBC edition": "IBC 2021 stair geometry",
    "IBC edition in a sentence": "the stair complies with IBC 2018 1011.5.2",
    "lower case two-digit": "aci 318-14",
    # This one used to sit in the table below, as the shape the guard deliberately ignored.
    "two-digit edition suffix": "ACI 318-19 clause 18.3",
    # The other half of the escape rule: a printed string may spell its Arabic in escapes, and the value is what
    # the reader sees, so the guard has to see it too.
    "Arabic code word spelled in escapes": "\\u0643\\u0648\\u062f 2025",
}

MUST_NOT_CATCH = {
    "code name with no year": "ECP 203 minimum thickness",
    "clause number": "clause 24.2 of the code",
    "table number": "Table 7.3.1.1 l/250",
    "equation number": "Eq 4-9",
    "copyright with no code family": "© 2025 Civil EG. All rights reserved.",
    # The reason EN is not a family: a Eurocode's number is year-shaped, so "EN 1992-1-2" is the code's own name and
    # not an edition. Reading it as one would put a string in the count that prints no edition at all.
    "a Eurocode's own number": "EN 1992-1-2 fire design",
    "an IBC section with no edition": "IBC Section 1011.5.2 stair geometry",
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
    # A Kotlin string literal is not the text it prints. "\\u2069" is a bidi isolate mark, and reading the source
    # text instead of the value counted it as the year 2069 next to the Arabic word for code: two entries in this
    # tree named a string that prints no edition at all, so neither could ever be filled with a document.
    "a bidi isolate read as a year": "\u0643\u0648\u062f\\u2069",
    "a Unicode escape that looks like a year": "ECP \\u2069 section",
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


def check_continuations():
    """An edition assembled from pieces prints a year that no single literal carries.

    "ECP 203-" + "2025", and its cross-line spelling, are one printed string; the guard read a literal at a time,
    so neither counted. Measured before the fix: a tree at 81 strings stayed at 81 with both added.
    """
    failures = []
    kt = """val a = "ECP 203-" + "2025"
val b = "ECP 201-" +
    "2012"
val c = "SBC 304-CR-18"
"""
    with tempfile.TemporaryDirectory() as tmp:
        p = Path(tmp) / "Assembled.kt"
        p.write_text(kt, encoding="utf-8")
        hits = g.scan_file(p)
    if len(hits) != 3:
        failures.append(
            "an edition assembled from two literals must be found: expected 3 hits, found %d (%s)" % (len(hits), hits)
        )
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

    # The escape rule on the real path: a bidi isolate after the code word is not a year, and Arabic spelled in
    # escapes still is the Arabic word. Both are in one file, and only the second is a citation.
    escapes = r"""val a = "\u0643\u0648\u062f\u2069"
val b = "\u0643\u0648\u062f 2025 4-2-1-2"
"""
    with tempfile.TemporaryDirectory() as tmp:
        p = Path(tmp) / "Escapes.kt"
        p.write_text(escapes, encoding="utf-8")
        hits = g.scan_file(p)
        lines = [number for number, _ in hits]
        if lines != [2]:
            failures.append(f"escapes must be read as the text they print: expected only line 2, found {lines}")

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
    """A minimal app tree: one Kotlin file whose string literals are given.

    Both scan roots are created, because the guard now names a root that is not there instead of
    skipping it: a fixture that plants files under app/ and leaves core/ absent is not the shape the
    guard is run against, and testing it as if it were would test the refusal instead of the scan.
    """
    (root / "core" / "calculations" / "src" / "main").mkdir(parents=True, exist_ok=True)
    kt = root / "app" / "src" / "main" / "java" / "Sample.kt"
    kt.parent.mkdir(parents=True, exist_ok=True)
    body = "\n".join(f'val s{i} = "{text}"' for i, text in enumerate(literals))
    kt.write_text(body + "\n", encoding="utf-8")
    return "app/src/main/java/Sample.kt"


def _run(root: Path, allow: dict, argv=None):
    """Run the guard's real entry point with ROOT, ALLOWLIST and HELD_PRINTS pointed at a temp tree.

    The manifest goes with the allowlist: a record now has to name a print the manifest lists, so a fixture that
    writes its own allowlist has to write the print it points at too, or it is testing a rule it did not set up.
    """
    old_root, old_allow, old_prints = g.ROOT, g.ALLOWLIST, g.HELD_PRINTS
    path = root / "allowlist.json"
    path.write_text(json.dumps(allow), encoding="utf-8")
    prints = root / "held_prints.json"
    prints.write_text(json.dumps({"prints": [
        {"edition": "ECP 203-2025",
         "title": "Egyptian Code for Design and Construction of Concrete Structures",
         "pages": 269, "path": None, "sha256": SHA, "verified": False}]}), encoding="utf-8")
    out = io.StringIO()
    try:
        g.ROOT, g.ALLOWLIST, g.HELD_PRINTS = root, path, prints
        with contextlib.redirect_stdout(out):
            code = g.main(list(argv or []))
    finally:
        g.ROOT, g.ALLOWLIST, g.HELD_PRINTS = old_root, old_allow, old_prints
    return code, out.getvalue()


SHA = "9f2c" + "0" * 60


def _print(title="Egyptian Code for Design and Construction of Concrete Structures",
           edition="ECP 203-2025", pages=269, sha=SHA):
    """A complete held-print record. The codes are not in the tree, so the record is what a citation points at."""
    return {"title": title, "edition": edition, "pages": pages, "sha256": sha}


def _entry(rel: str, fragment: str, count: int = 1, document=None):
    return {"file": rel, "fragment": fragment, "count": count, "document": document}


def check_allowlist_rules():
    """The rules CI relies on, through main() rather than around it."""
    failures = []
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        rel = _tree(root, ["ECP 203-2025 4-2-2-1"])
        frag = "ECP 203-2025"

        # Unlisted: the shape that made a human the only control. It fails and names the string.
        code, out = _run(root, {"uncovered_ceiling": 0, "entries": []})
        if code != 1 or "UNLISTED" not in out or frag not in out or rel not in out:
            failures.append(f"an unlisted printed year should fail with UNLISTED and name it; exit {code}: {out.strip()[:220]}")

        # Listed with the held print that supports it: the only way a citation earns its year. The record names
        # the document, its edition, its length and the copy - the codes are copyrighted and public repositories
        # cannot carry them, so a path in the tree could never be the answer.
        code, out = _run(root, {"uncovered_ceiling": 0, "entries": [_entry(rel, frag, document=_print())]})
        if code != 0:
            failures.append(f"a listed citation with a complete held-print record should pass; exit {code}: {out.strip()[:220]}")

        # Each way a record can fail to say which print was read. A bare path is the shape this field used to
        # hold, and it is now refused by name rather than silently ignored.
        bad_records = {
            "a path instead of a record": "docs/ECP-203-2025.pdf",
            "a record with no hash": {"title": "ECP 203", "edition": "ECP 203-2025", "pages": 269},
            "a record with a short hash": _print(sha="9f2c"),
            "a record with no page count": {"title": "ECP 203", "edition": "ECP 203-2025", "pages": 0, "sha256": SHA},
            "a record with no title": _print(title="   "),
        }
        for name, record in bad_records.items():
            code, out = _run(root, {"uncovered_ceiling": 0, "entries": [_entry(rel, frag, document=record)]})
            if code != 1 or "DOCUMENT" not in out:
                failures.append(f"{name} should fail with DOCUMENT; exit {code}: {out.strip()[:220]}")

        # Listed but uncovered, with no ceiling left: the debt is visible and it fails.
        code, out = _run(root, {"uncovered_ceiling": 0, "entries": [_entry(rel, frag)]})
        if code != 1 or "UNCOVERED" not in out:
            failures.append(f"an uncovered entry above a zero ceiling should fail with UNCOVERED; exit {code}: {out.strip()[:220]}")

        # The same entry inside the ceiling passes: that is the tree as it stands today.
        code, out = _run(root, {"uncovered_ceiling": 1, "entries": [_entry(rel, frag)]})
        if code != 0:
            failures.append(f"an uncovered entry within the ceiling should pass; exit {code}: {out.strip()[:220]}")

        # A second uncovered string in the same file is growth: the count is per entry, not per file.
        _tree(root, ["ECP 203-2025 4-2-2-1", "SBC 304-CR-18 25.5.2.1"])
        code, out = _run(root, {"uncovered_ceiling": 1, "entries": [_entry(rel, frag)]})
        if code != 1 or "UNLISTED" not in out or "SBC 304-CR-18" not in out:
            failures.append(f"a second unlisted string should fail and be named; exit {code}: {out.strip()[:220]}")

        # The same fragment printed twice is a count rise, not a new entry.
        _tree(root, ["ECP 203-2025 4-2-2-1", "ECP 203-2025 6-8-1-3"])
        code, out = _run(root, {"uncovered_ceiling": 1, "entries": [_entry(rel, frag, count=1)]})
        if code != 1 or "GREW" not in out:
            failures.append(f"a fragment printed more often than its count should fail with GREW; exit {code}: {out.strip()[:220]}")

        # Fragment identity, not literal identity: the sentence around it is edited and the entry still holds.
        _tree(root, ["ECP 203-2025 6-8-1-3, as revised"])
        code, out = _run(root, {"uncovered_ceiling": 1, "entries": [_entry(rel, frag)]})
        if code != 0:
            failures.append(f"an edited sentence should not orphan the entry; exit {code}: {out.strip()[:220]}")

        # The hole the allowlist closes and the per-file count could not: one year swapped for another in a file whose
        # count did not change. Under a count ceiling that is invisible; here the old fragment is listed and the new
        # one is not, so the swap is named.
        _tree(root, ["SBC 304-CR-2018 25.5.2.1"])
        code, out = _run(root, {"uncovered_ceiling": 1, "entries": [_entry(rel, frag)]})
        if code != 1 or "UNLISTED" not in out or "SBC 304-CR-2018" not in out:
            failures.append(f"a year swapped for another at the same count should fail and name the new one; exit {code}: {out.strip()[:220]}")

        # A burn-down: the entry gained its document, the uncovered total fell, and the run says so.
        _tree(root, ["ECP 203-2025 4-2-2-1"])
        code, out = _run(root, {"uncovered_ceiling": 2,
                                "entries": [_entry(rel, frag, document=_print())]})
        if code != 0 or "covered since the last ratchet" not in out:
            failures.append(f"a covered entry below the ceiling should pass and be reported; exit {code}: {out.strip()[:220]}")

        # Every printed year gone: the entry is dropped by the ratchet, and until then the run is clean.
        _tree(root, ["ECP 203 minimum thickness"])
        code, out = _run(root, {"uncovered_ceiling": 1, "entries": [_entry(rel, frag)]})
        if code != 0:
            failures.append(f"a file that no longer prints a year should pass; exit {code}: {out.strip()[:220]}")

        # The ratchet is deliberate: it keeps the documents, drops what is gone, and sets the ceiling as it stands.
        _tree(root, ["ECP 203-2025 4-2-2-1", "SBC 304-CR-18 25.5.2.1"])
        code, out = _run(root, {"uncovered_ceiling": 1, "entries": [_entry(rel, frag, document=_print())]},
                         ["--write-allowlist"])
        if code != 0 or "wrote" not in out:
            failures.append(f"the ratchet should rewrite the allowlist; exit {code}: {out.strip()[:220]}")
        written = json.loads((root / "allowlist.json").read_text(encoding="utf-8"))
        if written.get("uncovered_ceiling") != 1:
            failures.append(f"the ratchet should set the ceiling to the uncovered total (1); got {written.get('uncovered_ceiling')}")
        kept = [e for e in written.get("entries", []) if e["fragment"] == frag]
        if not kept or kept[0].get("document") != _print():
            failures.append(f"the ratchet should keep the document on the entry it already had: {kept}")
        added = [e for e in written.get("entries", []) if e["fragment"] == "SBC 304-CR-18"]
        if not added or added[0].get("document") is not None:
            failures.append(f"a new entry should be added uncovered: {added}")

        # A tree with no edition year passes with an empty allowlist.
        _tree(root, ["ECP 203 minimum thickness"])
        code, out = _run(root, {"uncovered_ceiling": 0, "entries": []})
        if code != 0:
            failures.append(f"a tree with no edition year should pass; exit {code}: {out.strip()[:220]}")

    # Dec 28: a tree that is not there, and a tree in which the guard read no file, are failures. Both
    # used to be answered with "OK - 0 strings in 0 files, all on the allowlist", which is a green that
    # a renamed folder leaves behind.
    with tempfile.TemporaryDirectory() as tmp:
        empty = Path(tmp) / "empty-root"
        empty.mkdir()
        code, out = _run(empty, {"uncovered_ceiling": 0, "entries": []})
        if code != 1 or str(empty) not in out or "ROOT" not in out:
            failures.append(f"a missing scan root should fail and name it; exit {code}: {out.strip()[:220]}")

        code, out = _run(empty, {"uncovered_ceiling": 0, "entries": []}, argv=["--root", str(empty)])
        if code != 1 or "ROOT" not in out:
            failures.append(f"--root at an empty tree should fail and name it; exit {code}: {out.strip()[:220]}")

        # Both roots present and neither holding a file: the scan read nothing, which is not a clean tree.
        bare = Path(tmp) / "bare-root"
        (bare / "app" / "src" / "main").mkdir(parents=True)
        (bare / "core" / "calculations" / "src" / "main").mkdir(parents=True)
        code, out = _run(bare, {"uncovered_ceiling": 0, "entries": []})
        if code != 1 or "SCAN 0" not in out:
            failures.append(f"a scan that read no file should fail with SCAN 0; exit {code}: {out.strip()[:220]}")
    return failures


def main():
    failures = check_patterns() + check_continuations() + check_extraction() + check_allowlist_rules()
    if failures:
        print("no_printed_edition_year case test: FAILED")
        for f in failures:
            print("  " + f)
        return 1
    print("no_printed_edition_year case test: OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
