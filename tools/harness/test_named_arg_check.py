#!/usr/bin/env python3
"""Tests for named_arg_check: the checker has to fail on the shape that broke CI.

Run with: python3 tools/harness/test_named_arg_check.py
"""
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import named_arg_check  # noqa: E402

FIXTURES = os.path.join(os.path.dirname(os.path.abspath(__file__)), "fixtures", "named_arg_check")


class NamedArgCheckTest(unittest.TestCase):

    def test_the_shape_that_broke_ci_is_reported(self):
        findings = named_arg_check.check(os.path.join(FIXTURES, "broken"))
        self.assertEqual(len(findings), 1, "expected exactly one finding, got %r" % (findings,))
        path, line, function, argument = findings[0]
        self.assertIn("ExportManager.kt", path)
        self.assertEqual(function, "generateReportLegacy")
        self.assertEqual(argument, "calculationNotes")

    def test_the_fixed_shape_is_clean(self):
        self.assertEqual(named_arg_check.check(os.path.join(FIXTURES, "fixed")), [])


if __name__ == "__main__":
    unittest.main(verbosity=2)
