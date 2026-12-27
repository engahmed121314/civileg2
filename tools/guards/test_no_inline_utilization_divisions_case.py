#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""no_inline_utilization_divisions must count a utilization written as a division
in a val/var initializer, including the multi-line forms, and must not count a
division inside a string, a commented-out declaration, a ratio that is not named
"util", or a utilization assembled from other utilizations.

Run: python3 tools/guards/test_no_inline_utilization_divisions_case.py
"""
import importlib.util
from pathlib import Path

spec = importlib.util.spec_from_file_location(
    "g", Path(__file__).with_name("no_inline_utilization_divisions.py")
)
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)


def count(source):
    return len(g.sites_in_source(source))


MUST_CATCH = {
    "one line": "    val flexUtil = m / mr",
    "var, with a type": "    var punchUtil: Double = vu / phiVc",
    "name contains util mid-word": "    val axialUtilization = pu / phiPn",
    "util as a whole name": "    val util = demand / capacity",
    "util with a trailing word": "    val minThkUtil = t / tMin",
    "else 2.0 fallback": "    val shearUtil = if (phiVc > 0) vu / phiVc else 2.0",
    "divisor floored": "    val util = vu / phiVc.coerceAtLeast(1e-9)",
    "multi-line if body": "    val boltUtil = if (capacity > 0) {\n        required / capacity\n    } else 2.0",
    "multi-line maxOf": "    val utilization = maxOf(\n        if (soil > 0) maxOf(q1, q2) / soil else 0.0,\n        0.0\n    )",
}

MUST_NOT_CATCH = {
    "division in a string": '    val utilText = "a/b"',
    "commented out": "    // val util = a / b",
    "block comment": "    /*\n    val util = a / b\n    */",
    "no division": "    val util = a * b",
    # A slash inside a char literal is not a division, and a // after a char literal is still a comment.
    "slash inside a char literal": "    val utilFlag = if (c == '/') 1.0 else 2.0",
    "comment after a char literal": '    val utilText = if (c == \'"\') "x" else "y" // val util = a / b',
    "not named util": "    val ratio = a / b",
    "assembled from other utilizations": "    val assessedMaxUtil = listOf(\n        flexUtil,\n        shearUtil\n    )",
    "utilization read off a list, no division": "    val utilization = checks.maxOfOrNull { it.utilization }",
    "function call, not a declaration": "    return demand / capacity",
    "empty": "",
}

SHOULD_COUNT_TWO = {
    "two on one line": "    val utilA = a / b; val utilB = c / d",
    "two declarations, one line apart": "    val flexUtil = m / mr\n    val shearUtil = v / vc",
}


def check_patterns():
    failures = []
    for name, source in MUST_CATCH.items():
        got = count(source)
        if got != 1:
            failures.append(f"did not catch exactly one: {name} -> counted {got}")
    for name, source in MUST_NOT_CATCH.items():
        got = count(source)
        if got != 0:
            failures.append(f"caught something it should not: {name} -> counted {got}")
    for name, source in SHOULD_COUNT_TWO.items():
        got = count(source)
        if got != 2:
            failures.append(f"did not count two: {name} -> counted {got}")
    return failures


def main():
    failures = check_patterns()
    if failures:
        for failure in failures:
            print(f"FAIL {failure}")
        print(f"\n{len(failures)} failure(s)")
        return 1
    total = len(MUST_CATCH) + len(MUST_NOT_CATCH) + len(SHOULD_COUNT_TWO)
    for name in MUST_CATCH:
        print(f"ok   catches  {name}")
    for name in MUST_NOT_CATCH:
        print(f"ok   ignores  {name}")
    for name in SHOULD_COUNT_TWO:
        print(f"ok   counts   {name}")
    print(f"\n{total} case(s) passed")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
