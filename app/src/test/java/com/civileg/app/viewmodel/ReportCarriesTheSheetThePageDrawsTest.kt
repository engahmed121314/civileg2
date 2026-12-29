package com.civileg.app.viewmodel

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A page that draws a sheet hands that sheet to the report, not a screen capture in its place.
 *
 * Five pages held a `buildDxfDrawing()` the report never received: the DXF control exported the sheet, and the PDF
 * beside it embedded whatever the screen had captured. On master the export call and the DXF call look alike from a
 * distance - both say `drawing = buildDxfDrawing()` - so this test reads the `exportReportAndDxf(` call itself and
 * requires the argument inside THAT call's parentheses. A whole-file search would pass on master because the DXF call
 * above it already carries the line, which is the same trap the base plate case recorded: an assertion of the wrong
 * shape proves nothing.
 *
 * Post-tensioned is deliberately not here: it never calls `exportReportAndDxf` at all, it calls
 * `PostTensionedExporter.exportPdf` with a capture and keeps `exportDxf` as a separate path. Wiring it is a different
 * change and it is named in the row rather than bent into this one.
 */
class ReportCarriesTheSheetThePageDrawsTest {

    private fun source(name: String): String {
        val candidates = listOf(
            File("src/main/java/com/civileg/app/viewmodel/$name.kt"),
            File("app/src/main/java/com/civileg/app/viewmodel/$name.kt"),
            File("../app/src/main/java/com/civileg/app/viewmodel/$name.kt")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError(
                "the page's view model was not found from " + File(".").absolutePath +
                    "; looked in " + candidates.joinToString { it.absolutePath }
            )
        return file.readText()
    }

    /** The text of every `exportReportAndDxf(` call, by counting parentheses from the call to its close. */
    private fun reportCalls(text: String): List<String> {
        val out = ArrayList<String>()
        var from = 0
        while (true) {
            val at = text.indexOf("exportReportAndDxf(", from)
            if (at < 0) break
            var depth = 0
            var i = at + "exportReportAndDxf".length
            val start = i
            while (i < text.length) {
                val c = text[i]
                if (c == '(') depth++
                if (c == ')') {
                    depth--
                    if (depth == 0) break
                }
                i++
            }
            out.add(text.substring(start, minOf(i + 1, text.length)))
            from = i + 1
        }
        return out
    }

    private fun assertCarriesTheSheet(name: String, marker: String? = null) {
        val calls = reportCalls(source(name))
        assertTrue("$name has no exportReportAndDxf call at all", calls.isNotEmpty())
        // A page may have more than one report call - steel has four, one per design path - so the marker names the one
        // under test rather than letting any call satisfy the assertion. Without it, wiring the base plate would make
        // the member's own case pass.
        val under = if (marker == null) calls else calls.filter { it.contains(marker) }
        assertTrue("$name: no report call carries $marker", under.isNotEmpty())
        val withSheet = under.count { call ->
            call.lines().any { line -> Regex("^\\s+drawing\\s*=\\s*\\S").containsMatchIn(line) }
        }
        assertTrue(
            "$name: the report call must pass drawing = buildDxfDrawing() - the page draws a sheet and the report " +
                "was embedding a capture instead. Calls found: ${calls.size}, matching ${marker ?: "any"}: " +
                "${under.size}, carrying a drawing: $withSheet",
            withSheet > 0
        )
    }

    @Test
    fun `the hordi slab report carries its sheet`() = assertCarriesTheSheet("HordiSlabViewModel")

    @Test
    fun `the steel member report carries its sheet`() = assertCarriesTheSheet("SteelViewModel", marker = "Steel Member Design Report")

    @Test
    fun `the shear wall report carries its sheet`() = assertCarriesTheSheet("ShearWallViewModel")

    @Test
    fun `the stair report carries its sheet`() = assertCarriesTheSheet("StairViewModel")

    /**
     * The wall opening page, added when its two exports were made one: the DXF control exported
     * `ElementDxfDrawings.wallOpeningElevationSheet`, which draws the geometry and prints that the lintel bars, the
     * stirrups, the opening trim and the face mesh are not on it, while the report carried `WallOpeningDxfDrawing` with
     * all of them. Both now call `buildDxfDrawing()`.
     */
    @Test
    fun `the wall opening report carries its sheet`() = assertCarriesTheSheet("WallOpeningViewModel")
}
