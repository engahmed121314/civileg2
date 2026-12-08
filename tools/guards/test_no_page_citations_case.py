#!/usr/bin/env python3
"""no_page_citations must not be defeated by capitalisation.

Run: python3 tools/guards/test_no_page_citations_case.py
"""
import importlib.util, sys
from pathlib import Path

spec = importlib.util.spec_from_file_location("g", Path(__file__).with_name("no_page_citations.py"))
g = importlib.util.module_from_spec(spec); spec.loader.exec_module(g)
hit = lambda s: any(p.search(s) for p in g.PATTERNS)

MUST_CATCH = {
    "capital P, page, range": "Printed page 4-58, clause c",
    "capital P, range": " *  - Printed 6-61: tension min",
    "capital P with dot": "ECP 6-8-1-3 (W) P. 6-80; SO",
    "upper case": "PRINTED P.49 of the code",
    "lower case still caught": "printed pp.6-61/6-62",
    "PDF capitalised": "Pdf Page 79",
}
MUST_NOT = {
    "bare clause number": "ECP 6-8-1-3 (W)",
    "table reference": "Table 4-9 (permitted alternative)",
    "clause with item": "4-2-5-4-1 clause c: a splice",
    "year": "ECP 203-2025: lb from Eq. [4-66]",
    "variable p.depth": "val d = P.depth",
    "the verb, capitalised": "Printed copies are kept in the office",
}
bad = []
for name, s in MUST_CATCH.items():
    ok = hit(s); print(("ok   " if ok else "FAIL ") + "catch   " + name); ok or bad.append(name)
for name, s in MUST_NOT.items():
    ok = not hit(s); print(("ok   " if ok else "FAIL ") + "ignore  " + name); ok or bad.append(name)
sys.exit(1 if bad else 0)
