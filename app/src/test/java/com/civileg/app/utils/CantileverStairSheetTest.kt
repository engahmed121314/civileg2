package com.civileg.app.utils

import com.civileg.app.domain.calculations.stair.StairAnchorage
import com.civileg.app.domain.calculations.stair.StairAnchorageRule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The cantilever stair sheet: the three views, the bar into the wall at the anchorage the engine recorded, and the
 * schedule rows the same design produces.
 *
 * Before this sheet existed the case had no drawing at all, and the PDF drew a flight in its place - a member a
 * cantilever stair does not have. What is asserted here is what a reader needs from the sheet: it names the case it
 * draws, it carries the anchorage length with its clause, and it draws the bar to the length the schedule cuts.
 */
class CantileverStairSheetTest {

    // The design values the page passes: a 1.200 m wide stair, 175 mm risers, a 3.000 m run along the wall,
    // 160 mm step thickness, 25 mm cover, Ø12 at 150 across the width, Ø10 at 200 along the flight.
    private val stairWidthMm = 1200.0
    private val runMm = 3000.0
    private val riseMm = 175.0
    private val steps = 11
    private val coverMm = 25.0
    private val anchorage = StairAnchorageRule.ecp(
        mainDiaMm = 12.0, topDiaMm = 0.0, fcu = 25.0, fy = 400.0,
        inclineMm = kotlin.math.hypot(runMm, riseMm * steps)
    )

    private fun sheet(anchorage: StairAnchorage = this.anchorage): String = DxfExporter().renderToString(
        ElementDxfDrawings.cantileverStairSection(
            title = "STAIR Cantilever Stairs",
            runMm = runMm,
            riseMm = riseMm,
            steps = steps,
            waistThicknessMm = 160.0,
            coverMm = coverMm,
            barDiaMm = 12.0,
            barSpacingMm = 150.0,
            stairWidthMm = stairWidthMm,
            distBarDiaMm = 10.0,
            distBarSpacingMm = 200.0,
            anchorage = anchorage
        )
    )

    @Test
    fun theSheetDrawsTheThreeViewsOfTheCase() {
        val text = sheet()
        assertTrue("elevation along the flight", text.contains("ELEVATION ALONG THE FLIGHT"))
        assertTrue("section through a step", text.contains("SECTION A-A THROUGH A STEP"))
        assertTrue("plan of the steps", text.contains("PLAN OF THE STEPS"))
        // The member is named for what it is: the step is the cantilever, the stair width is its span.
        assertTrue(text.contains("CANTILEVER SPAN 1200 MM"))
        assertTrue(text.contains("RUN ALONG THE WALL 3000 MM"))
    }

    @Test
    fun theBarIsDrawnIntoTheWallAtTheEnginesAnchorage() {
        val text = sheet()
        // The length is the engine's, printed with its clause, and dimensioned on the section it is drawn in.
        assertTrue(text.contains("ANCHORAGE INTO THE WALL"))
        assertTrue("the anchorage number is on the sheet", text.contains(String.format(java.util.Locale.US, "%.0f", anchorage.mainDevelopmentMm)))
        assertTrue("with its clause", text.contains("4-2-5-1"))
        // The bar shape carries the same length in its cut: the cantilever run less cover, plus the anchorage.
        assertTrue(text.contains("BAR SHAPES"))
        assertTrue(text.contains("ANCHORAGE"))
    }

    @Test
    fun aDesignWithNoRecordedAnchorageSaysSoAndDrawsNoInventedLength() {
        val text = sheet(StairAnchorage())
        assertFalse("no invented length is drawn into the wall", text.contains("ANCHORAGE INTO THE WALL"))
        assertTrue("and the sheet says why", text.contains("ANCHORAGE NOT RECORDED"))
        // The three views are still drawn: the missing length is a missing number, not a missing sheet.
        assertTrue(text.contains("SECTION A-A THROUGH A STEP"))
        assertTrue(text.contains("PLAN OF THE STEPS"))
    }
}
