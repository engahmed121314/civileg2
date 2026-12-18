#!/usr/bin/env python3
"""The assertion-over-empty-filter guard must fail on a filtered loop that asserts with no proof it matched
anything, and pass on every shape that does prove it.

Both directions, planted in a temporary tree and run through the guard's real entry point, so the exit codes
CI depends on are proven rather than assumed:

    a filtered loop with an assertion and no guard        -> exit 1, naming the file, the line and the filter
    the same loop with isNotEmpty() beside the filter     -> exit 0
    the same loop after an assertEquals on the collection -> exit 0
    a loop over a literal list                            -> exit 0, because a literal cannot be empty
    a loop with no assertion inside                       -> exit 0, nothing is claimed about its members
    a tree with no test source at all                     -> exit 2, examined nothing is not a pass
    a recorded site in the baseline                       -> exit 0, and the run says one is still standing
    the same site after the guard is added                -> exit 0, and the baseline entry burns down silently

Run: python3 tools/guards/test_no_assertion_over_empty_filter_case.py
"""
import contextlib
import importlib.util
import io
import json
import sys
import tempfile
from pathlib import Path

spec = importlib.util.spec_from_file_location("g", Path(__file__).with_name("no_assertion_over_empty_filter.py"))
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)

FILE = "app/src/test/java/com/example/Sample.kt"
FAILING = """package com.example

import org.junit.Assert.assertTrue
import org.junit.Test

class Sample {
    @Test
    fun `a filtered loop that asserts`() {
        val rows = listOf("a", "b")
        rows.filter { it.startsWith("z") }.forEach { row ->
            assertTrue(row, row.length > 1)
        }
    }
}
"""
GUARDED = FAILING.replace(
    '        rows.filter { it.startsWith("z") }.forEach { row ->',
    '        val z = rows.filter { it.startsWith("z") }\n'
    '        assertTrue("the filter matched nothing", z.isNotEmpty())\n'
    '        z.forEach { row ->'
)
PINNED = FAILING.replace(
    '        rows.filter { it.startsWith("z") }.forEach { row ->',
    '        assertEquals(listOf("a", "b"), rows)\n'
    '        rows.filter { it.startsWith("z") }.forEach { row ->'
).replace(
    "import org.junit.Assert.assertTrue",
    "import org.junit.Assert.assertEquals\nimport org.junit.Assert.assertTrue"
)
LITERAL = """package com.example

import org.junit.Assert.assertTrue
import org.junit.Test

class Sample {
    @Test
    fun `a loop over a literal list`() {
        for (row in listOf("a", "b")) {
            assertTrue(row, row.length > 1)
        }
    }
}
"""
NO_ASSERT = """package com.example

import org.junit.Test

class Sample {
    @Test
    fun `a filtered loop with no assertion`() {
        val rows = listOf("a", "b")
        rows.filter { it.startsWith("z") }.forEach { row ->
            println(row)
        }
    }
}
"""


def run(root: Path, baseline=None):
    old_root, old_baseline = g.ROOT, g.BASELINE
    g.ROOT = root
    if baseline is not None:
        g.BASELINE = baseline
    out = io.StringIO()
    try:
        with contextlib.redirect_stdout(out):
            code = g.main([])
    finally:
        g.ROOT, g.BASELINE = old_root, old_baseline
    return code, out.getvalue()


def main():
    failures = []
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        source = root / FILE
        source.parent.mkdir(parents=True)
        baseline = root / "baseline.json"

        source.write_text(FAILING, encoding="utf-8")
        code, out = run(root, baseline)
        if code != 1:
            failures.append("a filtered loop with no guard must exit 1, got %d\n%s" % (code, out))
        for want in [FILE, ":10", "it.startsWith(\"z\")"]:
            if want not in out:
                failures.append("the failure must name %r, got:\n%s" % (want, out))

        source.write_text(GUARDED, encoding="utf-8")
        code, out = run(root, baseline)
        if code != 0:
            failures.append("an isNotEmpty() beside the filter must pass, got %d\n%s" % (code, out))

        source.write_text(PINNED, encoding="utf-8")
        code, out = run(root, baseline)
        if code != 0:
            failures.append("an assertEquals on the whole collection must pass, got %d\n%s" % (code, out))

        source.write_text(LITERAL, encoding="utf-8")
        code, out = run(root, baseline)
        if code != 0:
            failures.append("a loop over a literal list must pass, got %d\n%s" % (code, out))

        source.write_text(NO_ASSERT, encoding="utf-8")
        code, out = run(root, baseline)
        if code != 0:
            failures.append("a loop that asserts nothing must pass, got %d\n%s" % (code, out))

        # A recorded site passes and says so; once the guard is added it burns down without the baseline moving.
        source.write_text(FAILING, encoding="utf-8")
        baseline.write_text(json.dumps({FILE + ":10": "planted for this case"}), encoding="utf-8")
        code, out = run(root, baseline)
        if code != 0 or "1 recorded site(s) still standing" not in out:
            failures.append("a baselined site must pass and be counted, got %d\n%s" % (code, out))
        source.write_text(GUARDED, encoding="utf-8")
        code, out = run(root, baseline)
        if code != 0 or "still standing" in out:
            failures.append("a burned-down baseline entry must pass quietly, got %d\n%s" % (code, out))

        # Nothing to examine is not a pass.
        source.unlink()
        code, out = run(root, baseline)
        if code != 2:
            failures.append("a tree with no test source must exit 2, got %d\n%s" % (code, out))

    if failures:
        print("assertion-over-empty-filter case test: FAILED")
        for f in failures:
            print("  " + f)
        return 1
    print("assertion-over-empty-filter case test: OK - 8 checks, both directions")
    return 0


if __name__ == "__main__":
    sys.exit(main())
