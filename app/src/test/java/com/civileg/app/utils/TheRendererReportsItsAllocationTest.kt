package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The rasteriser's failure message carries the allocation, not only the exception's class name.
 *
 * This is the guard for the 21 Dec column OOM: the run said "OutOfMemoryError" and nothing else, because the catch kept
 * `e.message ?: e.javaClass.simpleName` and an OutOfMemoryError has no message. The next one has to name its own size.
 */
class TheRendererReportsItsAllocationTest {

    private fun renderer(): String {
        val candidates = listOf(
            File("src/main/java/com/civileg/app/utils/DxfBitmapRenderer.kt"),
            File("app/src/main/java/com/civileg/app/utils/DxfBitmapRenderer.kt"),
            File("../app/src/main/java/com/civileg/app/utils/DxfBitmapRenderer.kt")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError(
                "the renderer was not found from " + File(".").absolutePath +
                    "; looked in " + candidates.joinToString { it.absolutePath }
            )
        return file.readText()
    }

    @Test
    fun `the failure message reports the attempted allocation and the heap`() {
        val text = renderer()
        assertTrue(
            "the catch must append bitmapAllocationReport(...) - without it an OutOfMemoryError records only its class name",
            text.contains("bitmapAllocationReport(attemptedWidthPx, attemptedHeightPx")
        )
    }

    @Test
    fun `the size is recorded before the allocation, not after it`() {
        val text = renderer()
        val recorded = text.indexOf("attemptedHeightPx = heightPx")
        val allocated = text.indexOf("Bitmap.createBitmap(widthPx, heightPx")
        assertTrue("both lines are present", recorded > 0 && allocated > 0)
        assertTrue(
            "the size must be recorded BEFORE createBitmap, or a failure there leaves it unset",
            recorded < allocated
        )
    }
}
