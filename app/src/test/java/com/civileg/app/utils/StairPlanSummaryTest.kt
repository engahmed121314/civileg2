package com.civileg.app.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The plan's reinforcement summary and the bar-shape panel state the count the schedule holds for the same bar.
 *
 * The stairs artifact (run 50275316352) printed "MAIN 31Ø12, SPACING 125 mm" while the same sheet's schedule said 10:
 * 31 was the flight run divided by a spacing measured across the width, counting a run the main bars do not occupy.
 *
 * The case is that artifact's: 3.9 m run, 150 mm risers, 1.200 m wide, Ø12 at 125, Ø8 at 250, Ø10 at 200.
 */
class StairPlanSummaryTest {

    private fun sheet(topDia: Double = 10.0, scheduleIssued: Boolean = true): String =
        DxfExporter().renderToString(
            ElementDxfDrawings.stairSection(
                title = "STAIR Single Flight",
                runMm = 3900.0,
                riseMm = 150.0,
                steps = 14,
                treadCount = 13,
                waistThicknessMm = 150.0,
                coverMm = 25.0,
                barDiaMm = 12.0,
                barSpacingMm = 125.0,
                stairWidthMm = 1200.0,
                distBarDiaMm = 8.0,
                distBarSpacingMm = 250.0,
                topBarDiaMm = topDia,
                topBarSpacingMm = if (topDia > 0.0) 200.0 else 0.0,
                scheduleIssued = scheduleIssued
            )
        )

    @Test
    fun theSummaryCountsAreTheSchedulesCounts() {
        val text = sheet()
        // 11 across the 1.200 m width at 125 (1138 mm clear between centre lines over the pitch, both edge
        // lines closed); 19 along the 4429 mm incline at 250 (4371 mm clear); 14 top bars, 2 ends x 7 at 200.
        // The counts are the take-off's: StairQuantityReviewer.barsAcross is the one arithmetic, so the plan,
        // its summary, the schedule and the take-off cannot state three answers to one question again.
        assertTrue("main count", text.contains("11%%c12, SPACING 125 mm"))
        assertTrue("distribution count", text.contains("19%%c8, SPACING 250 mm"))
        assertTrue("top count, both support ends", text.contains("14%%c10, SPACING 200 mm"))
        assertFalse("the flight run is not a bar count", text.contains("31%%c12"))
    }

    @Test
    fun aMissingRowPrintsNoCount() {
        val text = sheet(topDia = 0.0)
        assertFalse("no top row, no top entry", text.contains("TOP "))
        assertTrue("the other two still print", text.contains("11%%c12, SPACING 125 mm"))
    }

    @Test
    fun aWithheldSchedulePrintsNoCount() {
        val text = sheet(scheduleIssued = false)
        assertFalse("no count from a schedule that is not issued", text.contains("11%%c12"))
        assertFalse(text.contains("19%%c8"))
        assertTrue("the diameters and spacings stay", text.contains("%%c12, SPACING 125 mm"))
    }
}
