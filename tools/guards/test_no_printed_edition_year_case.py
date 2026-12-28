#!/usr/bin/env python3
"""no_printed_edition_year must catch a printed edition year in either language, in a Kotlin string or an
Android string resource, and must not fire on a clause number, on a two-digit edition suffix, or on a quoted
phrase inside a comment. It must then hold the allowlist rules CI depends on: an unlisted year fails and is
named, a year whose count grew fails, a year that burned down passes without the allowlist being edited, and
the ratchet rewrites the file on purpose.

Dec 28: this case used to import the guard and call its functions in process, with ROOT and ALLOWLIST patched
on the module object. That is not the program CI runs. Nothing exercised __main__, the --root argument, the
allowlist file it actually reads, or the exit code - a guard that printed its findings and returned 0 would
have passed every case below. Each case now writes a whole miniature repository (the guard copied into
<tree>/tools/guards/ with the fixture allowlist beside it, and both scan roots created), and runs the guard
as a program. What is asserted is its exit code and what it names on stdout.

Run: python3 tools/guards/test_no_printed_edition_year_case.py
"""
import json
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

GUARD = Path(__file__).with_name("no_printed_edition_year.py")
ALLOWLIST_NAME = "edition_year_allowlist.json"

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
}

KT = "app/src/main/java/Sample.kt"


def program(root: Path, allow: dict) -> Path:
    """A miniature repository: the guard, the allowlist beside it, and both scan roots."""
    gdir = root / "tools" / "guards"
    gdir.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(GUARD, gdir / GUARD.name)
    (gdir / ALLOWLIST_NAME).write_text(json.dumps(allow, ensure_ascii=False), encoding="utf-8")
    (root / "app" / "src" / "main").mkdir(parents=True, exist_ok=True)
    (root / "core" / "calculations" / "src" / "main").mkdir(parents=True, exist_ok=True)
    return gdir / GUARD.name


def run(files: dict, allow=None, argv=(), drop=None, inspect=None):
    """Write the files into a fresh tree and run the guard as a program. Returns (exit code, output)."""
    with tempfile.TemporaryDirectory(prefix="npey-") as tmp:
        root = Path(tmp)
        prog = program(root, allow or {"uncovered_ceiling": 0, "entries": []})
        for rel, body in files.items():
            p = root / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(body, encoding="utf-8")
        if drop:
            shutil.rmtree(root / drop, ignore_errors=True)
        proc = subprocess.run([sys.executable, str(prog), *argv],
                              capture_output=True, text=True, timeout=180)
        out = proc.stdout + proc.stderr
        if inspect is not None:
            inspect(root, proc.returncode, out)
        return proc.returncode, out


def literals(*texts):
    """One Kotlin file whose string literals are the given texts."""
    return "\n".join('val s%d = "%s"' % (i, t) for i, t in enumerate(texts)) + "\n"


bad = []


def report(label, ok, detail=""):
    print(("ok   " if ok else "FAIL ") + label + ("" if ok else " -> " + detail))
    ok or bad.append(label)


def unlisted(out):
    return re.findall(r"UNLISTED\s+(\S+):", out)


# ── the patterns, through the program ────────────────────────────────────────
for name, text in MUST_CATCH.items():
    code, out = run({KT: literals(text)})
    report("catch   " + name, code == 1 and KT in out, "exit %d: %s" % (code, out.strip()[:260]))

negatives = {("app/src/main/java/Case%02d.kt" % i): literals(text)
             for i, text in enumerate(MUST_NOT_CATCH.values())}
code, out = run(negatives)
report("ignore  %d strings that print no edition" % len(negatives), code == 0,
       "exit %d: %s" % (code, out.strip()[:400]))

# ── extraction: strings, not comments; Kotlin and XML both read ──────────────
code, out = run({KT: '''val a = "ECP 203 minimum thickness"
// "SBC 304-CR-2018 7.3.2" is quoted inside a comment and must not count
/* "ACI 318-2019" in a block comment must not count either */
'''})
report("ignore  a year quoted only inside comments", code == 0, "exit %d: %s" % (code, out.strip()[:260]))

# A char literal may hold a quote - s.contains('"') is ordinary Kotlin - and a scanner that read that quote as
# the start of a string swallowed the rest of the line: the edition-year string after it was never seen, and this
# guard was green over it. Both spellings of the char literal are here.
code, out = run({KT: """fun a(s: String) = if (s.contains('"')) "ECP 203-2025 4-2-1-2" else s
fun b(s: String) = if (s.contains('\\'')) "SBC 304-CR-2018 7.3.2" else s
"""})
report("catch   a year printed after a char literal", code == 1 and "ECP 203-2025" in out and "SBC 304-CR-2018" in out,
       "exit %d: %s" % (code, out.strip()[:260]))

code, out = run({"app/src/main/res/values/strings.xml": '''<resources>
    <!-- <string name="old">ECP 203-2025</string> -->
    <string name="live">ECP 203-2025 4-2-2-1</string>
    <string name="clean">ECP 203</string>
</resources>
'''})
report("catch   the live resource and not the commented one", code == 1 and len(unlisted(out)) == 1,
       "exit %d: %s" % (code, out.strip()[:260]))

code, out = run({"app/src/main/res/values/strings.xml": '''<resources>
    <string name="wrapped">Minimum thickness per
        ECP 203-2025 6-2-1-2-6-2</string>
    <string name="twice">ECP 203-2025 and SBC 304-CR-2018 in one line</string>
</resources>
'''})
report("catch   a wrapped resource and two strings on one line",
       code == 1 and "ECP 203-2025" in out and "SBC 304-CR-2018" in out,
       "exit %d: %s" % (code, out.strip()[:260]))

# ── the allowlist rules CI depends on ───────────────────────────────────────
SHA = "9f2c" + "0" * 60


def held_print(title="Egyptian Code for Design and Construction of Concrete Structures",
               edition="ECP 203-2025", pages=269, sha=SHA):
    """A complete held-print record: the codes are not in the tree, so the record is what a citation points at."""
    return {"title": title, "edition": edition, "pages": pages, "sha256": sha}


def entry(rel, fragment, count=1, document=None):
    return {"file": rel, "fragment": fragment, "count": count, "document": document}


FRAG = "ECP 203-2025"

# Unlisted: the shape that made a human the only control. It fails and names the string.
code, out = run({KT: literals("ECP 203-2025 4-2-2-1")}, {"uncovered_ceiling": 0, "entries": []})
report("allowlist an unlisted printed year fails and is named",
       code == 1 and "UNLISTED" in out and FRAG in out and KT in out, "exit %d: %s" % (code, out.strip()[:260]))

# Listed with the held print that supports it: the only way a citation earns its year.
code, out = run({KT: literals("ECP 203-2025 4-2-2-1")},
                {"uncovered_ceiling": 0, "entries": [entry(KT, FRAG, document=held_print())]})
report("allowlist a listed citation with a complete held-print record passes", code == 0,
       "exit %d: %s" % (code, out.strip()[:260]))

# Each way a record can fail to say which print was read. A bare path is the shape this field used to hold, and
# it is now refused by name rather than silently ignored.
bad_records = {
    "a path instead of a record": "docs/ECP-203-2025.pdf",
    "a record with no hash": {"title": "ECP 203", "edition": "ECP 203-2025", "pages": 269},
    "a record with a short hash": held_print(sha="9f2c"),
    "a record with no page count": {"title": "ECP 203", "edition": "ECP 203-2025", "pages": 0, "sha256": SHA},
    "a record with no title": held_print(title="   "),
}
for name, record in bad_records.items():
    code, out = run({KT: literals("ECP 203-2025 4-2-2-1")},
                    {"uncovered_ceiling": 0, "entries": [entry(KT, FRAG, document=record)]})
    report("allowlist %s fails with DOCUMENT" % name, code == 1 and "DOCUMENT" in out,
           "exit %d: %s" % (code, out.strip()[:260]))

# Listed but uncovered, with no ceiling left: the debt is visible and it fails.
code, out = run({KT: literals("ECP 203-2025 4-2-2-1")}, {"uncovered_ceiling": 0, "entries": [entry(KT, FRAG)]})
report("allowlist an uncovered entry above a zero ceiling fails", code == 1 and "UNCOVERED" in out,
       "exit %d: %s" % (code, out.strip()[:260]))

# The same entry inside the ceiling passes: that is the tree as it stood when the ceiling was set.
code, out = run({KT: literals("ECP 203-2025 4-2-2-1")}, {"uncovered_ceiling": 1, "entries": [entry(KT, FRAG)]})
report("allowlist an uncovered entry within the ceiling passes", code == 0,
       "exit %d: %s" % (code, out.strip()[:260]))

# A second uncovered string in the same file is growth: the count is per entry, not per file.
code, out = run({KT: literals("ECP 203-2025 4-2-2-1", "SBC 304-CR-18 25.5.2.1")},
                {"uncovered_ceiling": 1, "entries": [entry(KT, FRAG)]})
report("allowlist a second unlisted string fails and is named",
       code == 1 and "UNLISTED" in out and "SBC 304-CR-18" in out, "exit %d: %s" % (code, out.strip()[:260]))

# The same fragment printed twice is a count rise, not a new entry.
code, out = run({KT: literals("ECP 203-2025 4-2-2-1", "ECP 203-2025 6-8-1-3")},
                {"uncovered_ceiling": 1, "entries": [entry(KT, FRAG, count=1)]})
report("allowlist a fragment printed more often than its count fails with GREW", code == 1 and "GREW" in out,
       "exit %d: %s" % (code, out.strip()[:260]))

# Fragment identity, not literal identity: the sentence around it is edited and the entry still holds.
code, out = run({KT: literals("ECP 203-2025 6-8-1-3, as revised")},
                {"uncovered_ceiling": 1, "entries": [entry(KT, FRAG)]})
report("allowlist an edited sentence does not orphan the entry", code == 0,
       "exit %d: %s" % (code, out.strip()[:260]))

# The hole the allowlist closes and the per-file count could not: one year swapped for another in a file whose
# count did not change. Under a count ceiling that is invisible; here the old fragment is listed and the new one
# is not, so the swap is named.
code, out = run({KT: literals("SBC 304-CR-2018 25.5.2.1")},
                {"uncovered_ceiling": 1, "entries": [entry(KT, FRAG)]})
report("allowlist a year swapped for another at the same count fails and names the new one",
       code == 1 and "UNLISTED" in out and "SBC 304-CR-2018" in out, "exit %d: %s" % (code, out.strip()[:260]))

# A burn-down: the entry gained its document, the uncovered total fell, and the run says so.
code, out = run({KT: literals("ECP 203-2025 4-2-2-1")},
                {"uncovered_ceiling": 2, "entries": [entry(KT, FRAG, document=held_print())]})
report("allowlist a covered entry below the ceiling passes and is reported",
       code == 0 and "covered since the last ratchet" in out, "exit %d: %s" % (code, out.strip()[:260]))

# Every printed year gone: the entry is dropped by the ratchet, and until then the run is clean.
code, out = run({KT: literals("ECP 203 minimum thickness")},
                {"uncovered_ceiling": 1, "entries": [entry(KT, FRAG)]})
report("allowlist a file that no longer prints a year passes", code == 0,
       "exit %d: %s" % (code, out.strip()[:260]))

# The ratchet is deliberate: it keeps the documents, drops what is gone, and sets the ceiling as it stands.
def ratchet_check(root, code, out):
    written = json.loads((root / "tools" / "guards" / ALLOWLIST_NAME).read_text(encoding="utf-8"))
    report("ratchet sets the ceiling to the uncovered total",
           written.get("uncovered_ceiling") == 1, "ceiling %r" % written.get("uncovered_ceiling"))
    kept = [e for e in written.get("entries", []) if e["fragment"] == FRAG]
    report("ratchet keeps the document on the entry it already had",
           bool(kept) and kept[0].get("document") == held_print(), "%r" % kept)
    added = [e for e in written.get("entries", []) if e["fragment"] == "SBC 304-CR-18"]
    report("ratchet adds a new entry uncovered", bool(added) and added[0].get("document") is None, "%r" % added)


code, out = run({KT: literals("ECP 203-2025 4-2-2-1", "SBC 304-CR-18 25.5.2.1")},
                {"uncovered_ceiling": 1, "entries": [entry(KT, FRAG, document=held_print())]},
                argv=["--write-allowlist"], inspect=ratchet_check)
report("ratchet rewrites the allowlist", code == 0 and "wrote" in out, "exit %d: %s" % (code, out.strip()[:260]))

# ── the two silences: a tree that is not there, and a scan that read no file ──
code, out = run({}, {"uncovered_ceiling": 0, "entries": []}, drop="core")
report("refuse   a scan root that is not there", code == 1 and "ROOT" in out,
       "exit %d: %s" % (code, out.strip()[:260]))

code, out = run({}, {"uncovered_ceiling": 0, "entries": []})
report("refuse   both roots present and no file read", code == 1 and "SCAN 0" in out,
       "exit %d: %s" % (code, out.strip()[:260]))

if bad:
    print("\n%d case(s) failed" % len(bad))
    sys.exit(1)
print("\nall cases passed")
