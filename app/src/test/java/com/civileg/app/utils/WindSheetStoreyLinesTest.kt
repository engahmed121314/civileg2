package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The wind sheet's storey lines.
 *
 * The sheet drew the elevation as one bare rectangle whatever the floor count, and the pressure profile as a single
 * triangle to the top value, so its drawing said nothing about the floors the pressure was applied at - while the
 * page's own canvas draws a line and a pressure per floor. A drawing that shows a different building from the one the
 * numbers came from is the same class of fault as a fabricated input: it is the sheet saying something the calc did
 * not compute.
 *
 * These pin the rule that decides how many lines the sheet draws: one per floor level the calc applied, none for the
 * base and none for the roof, since those are the bottom and top of the elevation itself.
 */
class WindSheetStoreyLinesTest {

    @Test
    fun fiveFloorsDrawFourInteriorStoreyLines() {
        val heights = listOf(3.0, 6.0, 9.0, 12.0, 15.0)
        assertEquals(listOf(3.0, 6.0, 9.0, 12.0), windStoreyHeights(heights, 15.0))
    }

    @Test
    fun theRoofIsTheTopOfTheElevationNotAStoreyLine() {
        val heights = listOf(2.9, 5.8, 8.7)
        val lines = windStoreyHeights(heights, 8.7)
        assertEquals(listOf(2.9, 5.8), lines)
        assertTrue("no line may sit on the roof", lines.none { it == 8.7 })
    }

    @Test
    fun aSingleStoreyBuildingDrawsNoInteriorLine() {
        assertEquals(emptyList<Double>(), windStoreyHeights(listOf(4.0), 4.0))
    }

    @Test
    fun anEmptyProfileDrawsNothing() {
        assertEquals(emptyList<Double>(), windStoreyHeights(emptyList(), 15.0))
    }

    @Test
    fun heightsAtOrBelowTheBaseAndDuplicateLevelsAreDropped() {
        val heights = listOf(0.0, 3.0, 3.0, 6.0, 6.0)
        assertEquals(listOf(3.0, 6.0), windStoreyHeights(heights, 12.0))
    }

    @Test
    fun theLinesAreDrawnBottomUpWhateverOrderTheProfileArrivesIn() {
        assertEquals(listOf(3.0, 6.0, 9.0), windStoreyHeights(listOf(9.0, 3.0, 6.0), 12.0))
    }
}
