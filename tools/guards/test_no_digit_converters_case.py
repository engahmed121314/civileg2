#!/usr/bin/env python3
"""Case test for no_digit_converters: every spelling of the mapping is caught, and prose is not.

The guard exists because a search for one spelling reported a clean tree that carried five
others. So the test is not "the guard runs" - it is that each spelling, written the way a person
would actually write it, is caught, and that Arabic prose carrying Arabic-Indic digits in a
sentence is left alone.
"""
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import no_digit_converters as guard  # noqa: E402

SPELLINGS = {
    "escape": 'in \'\\u0660\'..\'\\u0669\' -> \'0\' + (c - \'\\u0660\')',
    "literal_map": '\'٠\' -> \'0\'',
    "code_point": "val base = 0x660",
    "numeric_api": "Character.getNumericValue(c)",
    "class_in_regex": 'Regex("[\\u0660-\\u0669]")',
    "arabic_decimal": "replace('\\u066B', '.')",
}

PROSE = [
    '// مقاومة الخرسانة للقص — البند ٤-٢-٢-١-٣',
    '"حديد عادي أملس (حد أدنى ٠٫١٥٪)"',
    "val crossColor = Color(0x6600897B)",
]


class DigitConverterGuardTest(unittest.TestCase):

    def _scan(self, sources: dict) -> dict:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            target = root / "app/src/main/java/probe"
            target.mkdir(parents=True)
            for name, body in sources.items():
                (target / name).write_text(body + "\n", encoding="utf-8")
            return guard.scan(root)

    def test_every_spelling_is_caught(self):
        for name, body in SPELLINGS.items():
            with self.subTest(name):
                found = self._scan({f"{name}.kt": body})
                self.assertTrue(found, f"{name} was not caught: {body}")

    def test_arabic_prose_is_not_a_converter(self):
        for body in PROSE:
            with self.subTest(body):
                self.assertEqual({}, self._scan({"prose.kt": body}), f"prose flagged: {body}")

    def test_the_one_home_is_allowed(self):
        found = self._scan({"NumericText.kt": SPELLINGS["escape"]})
        self.assertEqual({}, found, "NumericText.kt must be allowed to hold the mapping")


if __name__ == "__main__":
    unittest.main()
