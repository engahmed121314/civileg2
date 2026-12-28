package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A page that draws no sheet says so, and the run is allowed to contradict it.
 *
 * The boxes file counted zero on twelve pages and every one of those zeros was read as a measurement. The declaration
 * fixes the reading; these cases fix the declaration in both directions: a stale line fails, and so does a page that
 * owes a drawing and says nothing at all.
 */
class SheetSurfaceDeclarationTest {

    private val why = "FlatSlabScreen draws a Compose canvas and exports the sheet from a button"

    @Test
    fun aDeclaredNonePageThatRecordsNothingIsConsistent() {
        assertNull(SheetSurfaceDeclaration.verdict(offered = 0, noneWhy = why, owesDxf = true))
    }

    @Test
    fun aDeclaredNonePageThatRecordsTextIsStale() {
        val verdict = SheetSurfaceDeclaration.verdict(offered = 5, noneWhy = why, owesDxf = true)
        assertTrue("expected a stale-declaration sentence, got " + verdict,
            verdict != null && verdict.contains("grown a sheet") && verdict.contains("5 text(s)"))
    }

    @Test
    fun aPageThatOwesADrawingAndSaysNothingFails() {
        val verdict = SheetSurfaceDeclaration.verdict(offered = 0, noneWhy = null, owesDxf = true)
        assertTrue("expected the silence sentence, got " + verdict,
            verdict != null && verdict.contains("silence is not a declaration"))
    }

    @Test
    fun aPageThatDrawsItsSheetIsConsistent() {
        assertNull(SheetSurfaceDeclaration.verdict(offered = 225, noneWhy = null, owesDxf = true))
    }

    @Test
    fun aPageThatOwesNoDrawingMayBeSilent() {
        assertNull(SheetSurfaceDeclaration.verdict(offered = 0, noneWhy = null, owesDxf = false))
    }

    @Test
    fun theHeaderSaysWhichSurfaceAndKeepsTheCounts() {
        val none = SheetSurfaceDeclaration.header(0, 0, 0, 0, 0, emptyList(), why)
        assertTrue(none.startsWith("# sheet surface: none - " + why))
        assertTrue(none.contains("offered=0 written=0"))
        val drawn = SheetSurfaceDeclaration.header(225, 225, 0, 0, 150, listOf("DxfSheetView"), null)
        assertTrue(drawn.startsWith("# sheet surface: drawn by the screen"))
        assertTrue(drawn.contains("paths=DxfSheetView"))
    }
}
