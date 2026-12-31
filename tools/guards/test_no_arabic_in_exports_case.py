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

DRAWING_COMPONENT = """package com.civileg.app.ui.compose.components.drawings

import androidx.compose.runtime.Composable

@Composable
fun ProbeDrawing() {
    val note = "%s"   // planted violation: a label this drawing puts on the sheet
}
""" % ARABIC

DRAWING_COMPONENT_CLEAN = """package com.civileg.app.ui.compose.components.drawings

import androidx.compose.runtime.Composable

@Composable
fun ProbeDrawing() {
    val note = "BEAM #1 - COLUMN"
}
"""

# A sheet's text is composed in a package builder and written by a renderer. The path says "calculations" and no DXF
# or PDF API appears in the file, so nothing but the primitive identifies it - which is the hole this fixture plants.
SHEET_BUILDER = """package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.drawing.Point2D
import com.civileg.app.domain.drawing.Primitive

class ProbeSheetBuilder {
    fun primitives() = listOf(Primitive.Text("%s", Point2D(0.0, 0.0), 3.5))
}
""" % ARABIC

SHEET_BUILDER_CLEAN = """package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.drawing.Point2D
import com.civileg.app.domain.drawing.Primitive

class ProbeSheetBuilder {
    fun primitives() = listOf(Primitive.Text("CODE: ECP 203", Point2D(0.0, 0.0), 3.5))
}
"""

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
        # Both source roots exist in the repository, and the guard now says so before it reports: a
        # root that is not there would be a scan covering nothing. The fixture plants files under
        # app/ only, so it has to create core/ too - an empty tree with one root missing is not the
        # shape the guard is run against, and testing it as if it were would test the refusal instead
        # of the discovery this case is about.
        (tree / "core").mkdir(parents=True, exist_ok=True)
        (tree / "app" / "src" / "main" / "java").mkdir(parents=True, exist_ok=True)
        dest = tree / "tools" / "guards" / "no_arabic_in_exports.py"
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy(GUARD, dest)
        return subprocess.run(
            [sys.executable, str(dest)], capture_output=True, text=True, cwd=str(tree)
        )
    finally:
        shutil.rmtree(tree, ignore_errors=True)


def check_allowance_is_narrow():
    """Kills the mutant that joins the FrameDxfBuilder allowance with "or" instead of "and".

    The allowance exists for the character-table lines, which carry both "to" and a quoted glyph. Under the mutation
    any line with an apostrophe in that file is allowed, so an Arabic sentence with a quote in it passes. The planted
    line below carries real Arabic characters - an earlier version of this case wrote them as Kotlin backslash-u escapes,
    which are not Arabic in the file at all, and the guard correctly saw nothing.
    """
    failures = []
    # The file has to be discovered as a writer as well as hold the line: discovery is by path and by the output
    # API, so the fixture carries a DxfBuilder call. Without it the guard reads the file and checks nothing, which is
    # how the first version of this case passed for the wrong reason.
    planted = 'val label = "ملاحظة الكود: \'min\'"\nval sink = DxfBuilder()\n'
    done = run_guard({"app/src/main/java/com/civileg/app/utils/exporters/FrameDxfBuilder.kt": planted})
    if done.returncode == 0:
        failures.append(
            "a line in FrameDxfBuilder.kt carrying Arabic and an apostrophe but no character-table \"to\" must still "
            "be reported; the allowance is for the table lines, not for the file")
    return failures


def line_of(text, needle):
    for idx, line in enumerate(text.splitlines(), 1):
        if needle in line:
            return idx
    raise AssertionError("planted line not found in the fixture")


def main():
    failures = check_allowance_is_narrow()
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

    # 6. A drawing component is a writer too: the label it composes is drawn onto the sheet even though no
    #    DXF or PDF API appears in the file. Two bilingual labels reached a column drawing while this guard
    #    reported every writer clean, which is the hole this case closes.
    drawing = "app/src/main/java/com/civileg/app/ui/compose/components/drawings/ProbeDrawing.kt"
    expected_line = line_of(DRAWING_COMPONENT, ARABIC)
    result = run_guard({drawing: DRAWING_COMPONENT})
    check("arabic in a drawing component exits non-zero", result.returncode != 0, "exit %d" % result.returncode)
    check("the drawing-component failure names the line", "Line %d" % expected_line in result.stdout, result.stdout[-200:])
    result = run_guard({drawing: DRAWING_COMPONENT_CLEAN})
    check("a clean drawing component exits zero", result.returncode == 0, "exit %d" % result.returncode)
    check("a drawing component is discovered", "Checked 1 export writer(s)" in result.stdout, result.stdout[-200:])

    # 8. The denominator. The guard reports "Checked 60 export writer(s) of 784 Kotlin file(s) read", and
    #    the second number is the one that says the scan happened: a report that says 60 of 784 today and 60
    #    of 784 after a new writer lands is the same silent pass in a different place. So the denominator has
    #    to move when the tree grows, and the writer count has to move only when the new file is a writer.
    plain = "app/src/main/java/com/civileg/app/domain/ProbePlainOne.kt"
    plain_two = "app/src/main/java/com/civileg/app/domain/ProbePlainTwo.kt"
    result = run_guard({plain: NOT_A_WRITER})
    check("the denominator counts the file it read", "of 1 Kotlin file(s) read" in result.stdout, result.stdout[-200:])
    result = run_guard({plain: NOT_A_WRITER, plain_two: NOT_A_WRITER})
    check("the denominator moves when a file is added", "of 2 Kotlin file(s) read" in result.stdout, result.stdout[-200:])
    check("a new non-writer does not move the writer count", "Checked 0 export writer(s)" in result.stdout, result.stdout[-200:])
    result = run_guard({plain: NOT_A_WRITER, writer: CLEAN_WRITER})
    check("a new writer moves both counts", "Checked 1 export writer(s) of 2 Kotlin file(s) read" in result.stdout, result.stdout[-200:])

    # 7. Test sources are allowed to name Arabic. The fixture carries an ordinary main source beside
    #    it, because the guard now refuses a tree in which it opened no file at all: a repository has
    #    main sources, and a tree that is only a test source is not one.
    result = run_guard({
        "app/src/test/java/com/civileg/app/utils/ProbePdfExporterTest.kt": TEST_SOURCE,
        "app/src/main/java/com/civileg/app/utils/ProbePlain.kt": "package com.civileg.app.utils\n\ninternal const val X = 1\n",
    })
    check("a test source exits zero", result.returncode == 0, "exit %d" % result.returncode)

    # 9. A composed sheet is a printed surface. The text is built as a primitive in a package builder and written by a
    #    renderer, so the file holds no DXF or PDF API and its path names no export. Four files compose sheet text today
    #    (the beam and column package builders, the inclined-column elevation and SheetComposer) and the guard read none
    #    of them: a label could lose its Arabic half and the guard would still report every writer clean.
    sheet = "app/src/main/java/com/civileg/app/domain/calculations/beam/ProbeSheetBuilder.kt"
    expected_line = line_of(SHEET_BUILDER, ARABIC)
    result = run_guard({sheet: SHEET_BUILDER})
    check("arabic in a composed sheet exits non-zero", result.returncode != 0, "exit %d" % result.returncode)
    check("the composed-sheet failure names the line", "Line %d" % expected_line in result.stdout, result.stdout[-200:])
    result = run_guard({sheet: SHEET_BUILDER_CLEAN})
    check("a clean composed sheet exits zero", result.returncode == 0, "exit %d" % result.returncode)
    check("a composed sheet is discovered", "Checked 1 export writer(s)" in result.stdout, result.stdout[-200:])

    if failures:
        print("\nFAILED: %d case(s): %s" % (len(failures), ", ".join(failures)))
        return 1
    print("\nAll %d checks pass." % len(checks))
    return 0


if __name__ == "__main__":
    sys.exit(main())
