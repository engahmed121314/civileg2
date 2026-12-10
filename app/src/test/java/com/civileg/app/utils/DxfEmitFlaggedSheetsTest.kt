package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Emits the DXFs of the sheets named in the #1172 layout report, and prints the lint count for each.
 *
 * Test-only fixture: it writes into `build/dxf-emit` and asserts nothing about the counts, because these are
 * the sheets the report says fail today. The inputs come from [DxfLintCases], so what is emitted is the same
 * drawing the detector runs - there is no second copy of the inputs to drift from it.
 *
 * Focused run (the module is flavoured, so the task carries the variant):
 *   ./gradlew :app:testFreeDebugUnitTest --tests '*DxfEmitFlaggedSheetsTest*'
 *
 * Files land in `app/build/dxf-emit/`, inside the build directory and not tracked. The test task's working
 * directory is the :app module, so the path is stable; each run prints the absolute path of every file it
 * writes, so the output can be recovered from the log even when the directory is not archived.
 */
class DxfEmitFlaggedSheetsTest {

    /** The four sheets the report names: three strip cases and the raft case. */
    private val flagged = listOf(
        "strip 6.0 m two columns",
        "strip 5.0 m under wall",
        "strip ECP 20.0 m stock laps",
        "raft 6.0 x 3.0 m with section"
    )

    @Test
    fun emitFlaggedSheets() {
        val outDir = File("build/dxf-emit")
        assertTrue("could not create ${outDir.absolutePath}", outDir.isDirectory || outDir.mkdirs())

        val found = DxfLintCases.all.filter { it.name in flagged }
        val missing = flagged.filter { name -> found.none { it.name == name } }
        assertTrue("flagged sheet(s) not in DxfLintCases: $missing", missing.isEmpty())

        val summary = StringBuilder("DXF emit: ${found.size} sheet(s) into ${outDir.absolutePath}\n")
        for (case in found) {
            val dxf = DxfExporter().renderToString(case.build())
            // A truncated document would still render as an empty sheet, so refuse anything that is not a
            // complete DXF before it reaches a file someone will look at.
            assertTrue("${case.name}: not a complete DXF (${dxf.length} chars)", dxf.length > 1000 && dxf.trimEnd().endsWith("EOF"))

            val file = File(outDir, fileName(case.name))
            file.writeText(dxf, Charsets.US_ASCII)
            summary.append(DxfLayoutLint.report(case.name, DxfLayoutLint.lint(dxf)))
            summary.append("  -> ${file.absolutePath} (${file.length()} bytes)\n")
        }
        println(summary)
    }

    private fun fileName(caseName: String): String =
        caseName.replace(Regex("[^A-Za-z0-9.]+"), "-").trim('-').lowercase() + ".dxf"
}
