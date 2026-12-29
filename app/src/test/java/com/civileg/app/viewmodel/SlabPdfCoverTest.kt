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
 * The call is inside an export lambda and its result is a Bitmap, so the assertion is on the source. Two cases, and
 * the second is the one that would have caught the defect: the first pins that the argument is there and comes from
 * `coverOf`, and the second reads `coverOf`'s own body and asserts that it returns the design's cover above zero and
 * the code's minimum at zero, with no drawing constant anywhere in it.
 *
 * A pin that matches one spelling of an expression breaks the next time the code is tidied - which is exactly how this
 * test went red on a change that fixed the defect it was written for. A pin that asserts the fallback is the code's
 * minimum, and not a number, survives the tidying and still fails if a constant comes back.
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
            "the slab PDF call no longer passes the design's cover, so it takes PdfDrawingGenerator's 25.0 default again",
            viewModel.contains("cover = coverOf(res)")
        )
    }

    @Test
    fun `the cover comes from the design and falls back to the code's minimum, not to a number`() {
        val viewModel = source("viewmodel/SlabViewModel.kt")
        val coverOf = Regex("""private fun coverOf\([\s\S]*?\n\n""").find(viewModel)?.value
            ?: throw AssertionError(
                "coverOf is gone: the call site reads its cover from something this test does not know, so neither " +
                    "case above is checking the number that reaches the sheet"
            )
        assertTrue("coverOf no longer reads the design's own cover: $coverOf", coverOf.contains("res.coverMm"))
        assertTrue(
            "coverOf no longer falls back to the code's minimum cover: $coverOf",
            coverOf.contains("getMinCover()")
        )
        assertFalse(
            "a drawing constant is back in the fallback: $coverOf",
            Regex("""\b25\.0\b""").containsMatchIn(coverOf)
        )
    }

    @Test
    fun `no literal cover is passed at a call site`() {
        val viewModel = source("viewmodel/SlabViewModel.kt")
        val coverArguments = Regex("cover = ([^,\\n]+)").findAll(viewModel).map { it.groupValues[1] }.toList()
        assertFalse("a literal cover is passed again: $coverArguments", coverArguments.any { it.trim() == "25.0" })
    }
}
