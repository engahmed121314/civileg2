#!/usr/bin/env python3
"""The duplicate-page-spec guard's own test: it must catch a duplicate and pass a clean table."""
import subprocess
import sys
import tempfile
from pathlib import Path

GUARD = Path(__file__).with_name("no_duplicate_page_specs.py")

CLEAN = '''
    private fun specFor(id: String): PageSpec = when (id) {
        "beam" -> PageSpec(open = "home_beam")
        "column" -> PageSpec(open = "home_column")
        else -> throw AssertionError("no case")
    }
    private fun page() {
        when (page) {
            "beam" -> beam(k)
            "column" -> column(k)
        }
    }
'''

DUPLICATE = '''
    private fun specFor(id: String): PageSpec = when (id) {
        "wind_load" -> PageSpec(open = "home_wind_load")
        "wind_load" -> PageSpec(open = "home_wind_load", via = "tools")
        else -> throw AssertionError("no case")
    }
    private fun page() {
        when (page) {
            "wind_load" -> pageCase(k, page, specFor(page))
        }
    }
'''


def run(body):
    with tempfile.NamedTemporaryFile("w", suffix=".kt", delete=False, encoding="utf-8") as f:
        f.write(body)
        name = f.name
    return subprocess.run([sys.executable, str(GUARD), name], capture_output=True, text=True)


def main():
    clean = run(CLEAN)
    if clean.returncode != 0:
        print("FAILED: a clean table was reported as a problem:\n" + clean.stdout)
        return 1
    dup = run(DUPLICATE)
    if dup.returncode != 1:
        print("FAILED: a duplicate key was not caught (exit %d)\n%s" % (dup.returncode, dup.stdout))
        return 1
    if "listed twice" not in dup.stdout:
        print("FAILED: the duplicate was caught but not named:\n" + dup.stdout)
        return 1
    print("duplicate page spec guard: OK - catches a duplicate and passes a clean table")
    return 0


if __name__ == "__main__":
    sys.exit(main())
