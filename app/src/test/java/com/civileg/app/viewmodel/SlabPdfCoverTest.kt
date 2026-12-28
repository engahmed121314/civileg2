package com.civileg.app.viewmodel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The slab's PDF drawing is given the cover the design ran on.
 *
 * `PdfDrawingGenerator.generateSlabDrawingByType` takes `cover: Double = 25.0`, and the export path simply omitted the
 * argument, so every slab report was drawn at 25 mm whatever the design used - 20 mm on the waffle and hordi engines,
 * or whatever the user entered - while the DXF sheet beside it printed `res.coverMm`. `SlabResult.coverMm` documents
 * itself as "Clear cover used by the engine for d; 0 = not recorded (legacy). The drawing must use this value."
 *
 * The call is inside an export lambda and its result is a Bitmap, so the assertion is on the call site itself: the
 * argument is there, it comes from the result, and the 25.0 survives only as the fallback for a record that carries no
 * cover.
 */
class SlabPdfCoverTest {

    private fun source(path: String): String {
        val candidates = listOf(File("src/main/java/com/civileg/app/$path"), File("app/src/main/java/com/civileg/app/$path"))
        return (candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("not found from " + File(".").absolutePath + ": $path")).readText()
    }

    @Test
    fun `the report is given the design's cover, not the generator's default`() {
        val viewModel = source("viewmodel/SlabViewModel.kt")
        assertTrue(
            "the slab PDF call no longer passes the result's cover, so it takes PdfDrawingGenerator's 25.0 default again",
            viewModel.contains("cover = if (res.coverMm > 0.0) res.coverMm else 25.0")
        )
    }

    @Test
    fun `the default survives only as the fallback for a record with no cover`() {
        val viewModel = source("viewmodel/SlabViewModel.kt")
        val coverArguments = Regex("cover = ([^,\\n]+)").findAll(viewModel).map { it.groupValues[1] }.toList()
        assertFalse("a literal cover is passed again: $coverArguments", coverArguments.any { it.trim() == "25.0" })
    }
}
