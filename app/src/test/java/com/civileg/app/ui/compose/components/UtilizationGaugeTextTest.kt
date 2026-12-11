package com.civileg.app.ui.compose.components

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The utilization gauge prints a percentage only for a ratio the engine assessed. An unassessed result carries a
 * stand-in 0.0, and printing "0%" for it read as a measured utilization of zero - the defect the wall-opening row
 * showed on screen.
 */
class UtilizationGaugeTextTest {

    @Test
    fun anUnassessedRatioPrintsNoNumber() {
        assertEquals("ratio not computed", utilizationGaugeText(0.0, ratioAssessed = false, arabic = false))
        assertEquals("لم تُحسب النسبة", utilizationGaugeText(0.0, ratioAssessed = false, arabic = true))
    }

    @Test
    fun anAssessedRatioPrintsItsPercentage() {
        assertEquals("42%", utilizationGaugeText(0.42, ratioAssessed = true, arabic = false))
        assertEquals("42%", utilizationGaugeText(0.42, ratioAssessed = true, arabic = true))
    }

    @Test
    fun aNonFiniteRatioNeverPrintsANumber() {
        assertEquals("ratio not computed", utilizationGaugeText(Double.NaN, ratioAssessed = true, arabic = false))
        assertEquals("لم تُحسب النسبة", utilizationGaugeText(Double.POSITIVE_INFINITY, ratioAssessed = true, arabic = true))
    }
}
