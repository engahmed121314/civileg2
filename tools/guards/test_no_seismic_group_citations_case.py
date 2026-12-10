#!/usr/bin/env python3
"""no_seismic_group_citations must catch every shape of the wrong-group citation
and must not touch the correct one.

Run: python3 tools/guards/test_no_seismic_group_citations_case.py
"""
import importlib.util
import sys
import tempfile
from pathlib import Path

spec = importlib.util.spec_from_file_location("g", Path(__file__).with_name("no_seismic_group_citations.py"))
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)

hit = lambda s: any(p.search(s) for p in g.PATTERNS)

MUST_CATCH = {
    "rigidity gate": "ECP 203-2025 6-7-5-2 selects the method",
    "elastic foundation": "needs an elastic-foundation analysis (6-7-5-3)",
    "group itself": "ECP 203-2025 6-7-5 covers combined footings and rafts",
    "relative stiffness": "6-7-5-1: design follows the relative stiffness",
    "spaced separators": "6 - 7 - 5 - 2 in the print",
    "Arabic-Indic digits": "\u0666-\u0667-\u0665-\u0662",
}
MUST_NOT = {
    "rigidity, correct group": "ECP 203-2025 6-7-3-2 selects the method",
    "elastic foundation, correct group": "an elastic-foundation analysis (6-7-3-3)",
    "relative stiffness, correct group": "6-7-3-1: design follows the relative stiffness",
    "a different clause": "6-7-2-2 moments at the face",
    "a seismic page that has not arrived yet": "6-7-4-1 cap minimum steel",
    "a date": "2025-06-07-05",
}

failures = []
for name, text in MUST_CATCH.items():
    if not hit(text):
        failures.append(f"missed ({name}): {text}")
for name, text in MUST_NOT.items():
    if hit(text):
        failures.append(f"false positive ({name}): {text}")

# End to end: a file under app/src carrying the wrong group fails the scan, the
# same file carrying the right group passes it.
with tempfile.TemporaryDirectory() as tmp:
    root = Path(tmp)
    target = root / "app/src/main/java/Sample.kt"
    target.parent.mkdir(parents=True)
    target.write_text("// ECP 203-2025 6-7-5-2 selects the method\n", encoding="utf-8")
    if not g.scan(root):
        failures.append("scan() did not see a wrong-group citation in a file")
    target.write_text("// ECP 203-2025 6-7-3-2 selects the method\n", encoding="utf-8")
    if g.scan(root):
        failures.append("scan() flagged the correct group")

if failures:
    print("FAIL")
    for f in failures:
        print("  " + f)
    sys.exit(1)
print(f"ok: {len(MUST_CATCH)} shapes caught, {len(MUST_NOT)} shapes left alone")
