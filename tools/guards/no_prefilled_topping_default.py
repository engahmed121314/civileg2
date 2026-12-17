#!/usr/bin/env python3
"""A topping thickness field must start empty.

Why this exists: the slab page fixed the hollow-block topping at 50 mm inside the engine, and two screens prefilled the
same 50 mm into the text box. Both are a number the page chose, and in the second case a reader who never touches the
box still designs on it. The field starts empty and the engine refuses an empty entry by name, so the value in the
design is always one the engineer typed.

Run: python3 tools/guards/no_prefilled_topping_default.py
"""
import re
import sys
from pathlib import Path

FIELDS = ("toppingThickness", "hordiTopping")
ROOT = Path(__file__).resolve().parents[2]

PATTERN = re.compile(
    r'var\s+(' + "|".join(FIELDS) + r')\s+by\s+remember\s*\{\s*mutableStateOf\(\s*"([^"]*)"\s*\)'
)


def check_text(text):
    """Return one message per topping field that does not start empty."""
    problems = []
    for m in PATTERN.finditer(text):
        name, value = m.group(1), m.group(2)
        if value.strip():
            line = text[: m.start()].count("\n") + 1
            problems.append(f'line {line}: {name} starts with "{value}" instead of empty')
    return problems


def field_count(text):
    return len(PATTERN.findall(text))


def main():
    failures = []
    checked = 0
    for path in sorted((ROOT / "app/src/main/java").rglob("*.kt")):
        text = path.read_text(encoding="utf-8")
        checked += field_count(text)
        for problem in check_text(text):
            failures.append(f"{path.relative_to(ROOT)}:{problem}")

    if failures:
        print("Topping field guard: FAILED")
        for f in failures:
            print("  " + f)
        print("A prefilled topping is a number the page chose. Start the field empty; the engine names the missing input.")
        return 1

    if checked == 0:
        print("Topping field guard: no topping field found - the guard has lost its subject and must not pass silently")
        return 1

    print(f"Topping field guard: OK - {checked} topping field(s), all start empty")
    return 0


if __name__ == "__main__":
    sys.exit(main())
