#!/usr/bin/env python3
"""no_arabic_in_exports must fail on a discovered writer that carries an Arabic string literal.

The guard this tests exists because a hardcoded list of nine paths could not fail on a file
nobody had listed. A test that only ever sees the guard pass would repeat that defect one
level up, so this plants the failure and asserts the exit code, the file name and the line.

Run: python3 tools/guards/test_no_arabic_in_exports_case.py
"""
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

GUARD = Path(__file__).with_name("no_arabic_in_exports.py")

# Written with escapes so this test file itself carries no Arabic text.
ARABIC = "\u062a\u0642\u0631\u064a\u0631"

PDF_WRITER = """package com.civileg.app.utils

import android.graphics.pdf.PdfDocument

class ProbePdfExporter {
    fun title() = "Beam report"          // clean line
    fun arabic() = "%s"                  // planted violation
}
""" % ARABIC

DXF_WRITER = """package com.civileg.app.utils

class ProbeDxfWriter {
    private val sink = DxfWriter()
    fun note() = "%s"
}
""" % ARABIC

CLEAN_WRITER = """package com.civileg.app.utils

import android.graphics.pdf.PdfDocument

class ProbePdfExporter {
    fun title() = "Beam report"
}
"""

COMMENT_ONLY = """package com.civileg.app.utils

import android.graphics.pdf.PdfDocument

class ProbePdfExporter {
    // %s  (a comment is not printed output)
    fun title() = "Beam report"
}
""" % ARABIC

NOT_A_WRITER = """package com.civileg.app.domain

class ProbeModel {
    fun label() = "%s"
}
""" % ARABIC

TEST_SOURCE = """package com.civileg.app.utils

import org.junit.Test

class ProbePdfExporterTest {
    @Test fun `arabic is allowed in a test`() { val s = "%s" }
}
""" % ARABIC


def run_guard(files):
    """Write files into a throwaway repo tree, copy the guard in, run it, return the result."""
    tree = Path(tempfile.mkdtemp(prefix="no-arabic-exports-"))
    try:
        for rel, text in files.items():
            path = tree / rel
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding="utf-8")
        dest = tree / "tools" / "guards" / "no_arabic_in_exports.py"
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy(GUARD, dest)
        return subprocess.run(
            [sys.executable, str(dest)], capture_output=True, text=True, cwd=str(tree)
        )
    finally:
        shutil.rmtree(tree, ignore_errors=True)


def line_of(text, needle):
    for idx, line in enumerate(text.splitlines(), 1):
        if needle in line:
            return idx
    raise AssertionError("planted line not found in the fixture")


def main():
    failures = []
    checks = []

    def check(name, condition, detail=""):
        checks.append(name)
        print(("ok   " if condition else "FAIL ") + name + (("  [" + detail + "]") if not condition and detail else ""))
        if not condition:
            failures.append(name)

    # 1. An Arabic literal in a discovered PDF writer fails, and the output names the file and line.
    writer = "app/src/main/java/com/civileg/app/utils/ProbePdfExporter.kt"
    expected_line = line_of(PDF_WRITER, ARABIC)
    result = run_guard({writer: PDF_WRITER})
    check("arabic in a PDF writer exits non-zero", result.returncode != 0, "exit %d" % result.returncode)
    check("the failure names the file", "ProbePdfExporter.kt" in result.stdout, result.stdout[-200:])
    check("the failure names the line", "Line %d" % expected_line in result.stdout, result.stdout[-200:])
    check("the failure counts the violation", "TOTAL VIOLATIONS: 1" in result.stdout, result.stdout[-200:])

    # 2. The same defect in a DXF writer is caught too, so the guard is not PDF-only.
    result = run_guard({"app/src/main/java/com/civileg/app/utils/ProbeDxfWriter.kt": DXF_WRITER})
    check("arabic in a DXF writer exits non-zero", result.returncode != 0, "exit %d" % result.returncode)

    # 3. A clean writer passes, and the guard says how many writers it discovered.
    result = run_guard({writer: CLEAN_WRITER})
    check("a clean writer exits zero", result.returncode == 0, "exit %d" % result.returncode)
    check("a clean writer is still discovered", "Checked 1 export writer(s)" in result.stdout, result.stdout[-200:])

    # 4. Arabic in a comment is not printed output, so it passes.
    result = run_guard({writer: COMMENT_ONLY})
    check("arabic in a comment exits zero", result.returncode == 0, "exit %d" % result.returncode)

    # 5. A file that is neither named as output nor writes output is not a writer.
    result = run_guard({"app/src/main/java/com/civileg/app/domain/ProbeModel.kt": NOT_A_WRITER})
    check("a non-writer exits zero", result.returncode == 0, "exit %d" % result.returncode)
    check("a non-writer is not discovered", "Checked 0 export writer(s)" in result.stdout, result.stdout[-200:])

    # 6. Test sources are allowed to name Arabic.
    result = run_guard({"app/src/test/java/com/civileg/app/utils/ProbePdfExporterTest.kt": TEST_SOURCE})
    check("a test source exits zero", result.returncode == 0, "exit %d" % result.returncode)

    # 7. A floor that the discovery does not reach fails, and says why in one line. A writer that
    #    stops being discovered is the failure this guard cannot see on its own: it still passes,
    #    and only the count moves.
    floor = '{"writers": 2}'
    tree_floor = {"tools/guards/export_writers_floor.json": floor,
                  writer: CLEAN_WRITER}
    result = run_guard(tree_floor)
    check("a discovery below the floor exits non-zero", result.returncode != 0, "exit %d" % result.returncode)
    check("the floor failure names the count and the floor",
          "below the floor of 2" in result.stdout, result.stdout[-300:])
    check("the floor failure says what a missing writer means",
          "a PDF path is now unchecked" in result.stdout, result.stdout[-300:])

    # 8. Reaching the floor exactly is fine, and exceeding it is fine too: a floor, not an exact count.
    result = run_guard({"tools/guards/export_writers_floor.json": '{"writers": 1}', writer: CLEAN_WRITER})
    check("meeting the floor exits zero", result.returncode == 0, "exit %d" % result.returncode)
    result = run_guard({"tools/guards/export_writers_floor.json": '{"writers": 0}', writer: CLEAN_WRITER})
    check("exceeding the floor exits zero", result.returncode == 0, "exit %d" % result.returncode)

    # 9. A tree that looks like this repository but has no floor file fails. Without this, deleting
    #    the floor file turns the tripwire off and the guard goes green - the same silent pass the
    #    floor exists to catch, one step removed.
    result = run_guard({"settings.gradle.kts": "", writer: CLEAN_WRITER})
    check("a repo-like tree with no floor file exits non-zero", result.returncode != 0, "exit %d" % result.returncode)
    check("the missing floor file is named",
          "export writer floor file is missing" in result.stdout, result.stdout[-300:])
    # 10. The same tree with the floor file present is back to normal.
    result = run_guard({"settings.gradle.kts": "", "tools/guards/export_writers_floor.json": '{"writers": 1}', writer: CLEAN_WRITER})
    check("a repo-like tree with a floor file exits zero", result.returncode == 0, "exit %d" % result.returncode)





    if failures:
        print("\nFAILED: %d case(s): %s" % (len(failures), ", ".join(failures)))
        return 1
    print("\nAll %d checks pass." % len(checks))
    return 0


if __name__ == "__main__":
    sys.exit(main())
