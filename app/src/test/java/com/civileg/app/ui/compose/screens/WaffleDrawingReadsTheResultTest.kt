package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The waffle slab drawn from the slab page is drawn at the design's cover and the design's head bars.
 *
 * SlabScreen's waffle branch passed `cover = 25.0` and `headBottomCount = 6` at both of its call sites, while the same
 * file's solid branch already read `res.coverMm`, and the waffle page passes the parsed clear cover and
 * `rib.flexureReinforcement.bars`. So one slab was drawn with two different covers on two pages, and the head's bars were
 * a number no design produced - six, at whatever diameter the rib's main bar happened to be.
 *
 * The call is inside a Composable and its output is a canvas, so the assertion is on the source: both sites read the
 * result, and neither literal is left.
 */
class WaffleDrawingReadsTheResultTest {

    private fun source(path: String): String {
        val candidates = listOf(File("src/main/java/com/civileg/app/$path"), File("app/src/main/java/com/civileg/app/$path"))
        return (candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("not found from " + File(".").absolutePath + ": $path")).readText()
    }

    @Test
    fun `neither waffle call site passes the literal cover or the literal head count`() {
        val screen = source("ui/compose/screens/SlabScreen.kt")
        assertFalse("cover = 25.0 is back on a waffle call site", Regex("cover = 25\\.0,").containsMatchIn(screen))
        assertFalse("headBottomCount = 6 is back on a waffle call site", Regex("headBottomCount = 6,").containsMatchIn(screen))
    }

    @Test
    fun `both waffle call sites read the result`() {
        val screen = source("ui/compose/screens/SlabScreen.kt")
        val covers = Regex("cover = if \\(res\\.coverMm > 0\\.0\\) res\\.coverMm else 25\\.0").findAll(screen).count()
        assertTrue("the waffle branch no longer reads the design's cover (found $covers)", covers >= 2)
        val heads = Regex("headBottomCount = res\\.reinforcementMain\\.numBars").findAll(screen).count()
        assertTrue("the head's bars are not the rib's designed count (found $heads)", heads >= 2)
    }
}
