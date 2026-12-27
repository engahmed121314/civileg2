// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.UtilizationBearing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The slabs page printed `percent(utilizationRatio)` and coloured it, so a ratio the engine had already marked as a
 * stand-in reached the reader as a measurement: a hordi panel whose flexure failed showed a percentage, green when the
 * stand-in happened to be small, and a waffle that was never assessed showed 0%. The report printed the same number.
 *
 * The page and the report now ask these functions, so the ring, the card and the exported row cannot disagree about
 * one result. Each case below is a state the engine really produces.
 */
class SlabUtilizationDisplayTest {

    private class Result(
        override val utilizationRatio: Double,
        override val utilizationIsFailureMarker: Boolean,
        override val utilizationMeasuredRatio: Double?,
        override val utilizationMarkerCheck: String?
    ) : UtilizationBearing

    @Test
    fun `a stand-in with no measured ratio prints n-a and the check the engine named`() {
        val r = Result(
            utilizationRatio = 0.0,
            utilizationIsFailureMarker = true,
            utilizationMeasuredRatio = null,
            utilizationMarkerCheck = "flexure capacity was not formed (ECP 203-2025 6-2-2-6)"
        )
        assertTrue("the stand-in must not be printed as a percentage", UtilizationDisplay.isNotMeasured(r))
        assertEquals("the ring must not be filled to a stand-in", 0f, UtilizationDisplay.ringProgress(r), 0f)
        val row = UtilizationDisplay.reportText(r)
        assertTrue("the report row still prints a number: $row", row.startsWith("n/a"))
        assertTrue("the n/a is anonymous: $row", row.contains("flexure capacity was not formed"))
    }

    @Test
    fun `a stand-in that still carries a real overload keeps its percentage`() {
        val r = Result(
            utilizationRatio = 2.0,
            utilizationIsFailureMarker = true,
            utilizationMeasuredRatio = 1.25,
            utilizationMarkerCheck = "bar layout does not fit the rib"
        )
        assertFalse("a measured overload is a measurement", UtilizationDisplay.isNotMeasured(r))
        assertEquals("125.0%", UtilizationDisplay.reportText(r))
        assertEquals(1f, UtilizationDisplay.ringProgress(r), 0f)
    }

    @Test
    fun `a measured ratio prints as a percentage everywhere`() {
        val r = Result(0.42, utilizationIsFailureMarker = false, utilizationMeasuredRatio = null, utilizationMarkerCheck = null)
        assertFalse(UtilizationDisplay.isNotMeasured(r))
        assertEquals("42.0%", UtilizationDisplay.reportText(r))
        assertEquals(0.42f, UtilizationDisplay.ringProgress(r), 1e-6f)
    }

    @Test
    fun `a marker the engine could not name still says n-a and says the name is missing`() {
        val r = Result(0.0, utilizationIsFailureMarker = true, utilizationMeasuredRatio = null, utilizationMarkerCheck = null)
        assertEquals("n/a - check not named by the engine", UtilizationDisplay.reportText(r))
    }

    @Test
    fun `the surfaces read these functions and no longer format the raw ratio`() {
        val screen = java.io.File("src/main/java/com/civileg/app/ui/compose/screens/SlabScreen.kt").readText()
        assertTrue("the ring does not read the shared decision", screen.contains("UtilizationDisplay.ringProgress(res)"))
        assertTrue("the card does not ask whether the ratio was measured", screen.contains("UtilizationDisplay.isNotMeasured(res)"))
        assertTrue(
            "the ring label does not fall back to the n/a phrase the hordi page uses",
            screen.contains("if (utilizationNotMeasured) stringResource(R.string.hordi_val_util_check_failed)")
        )
        assertTrue(
            "the check the engine named is not printed next to the n/a",
            screen.contains("UtilizationDisplay.markerCheckName(res)")
        )

        val report = java.io.File("src/main/java/com/civileg/app/viewmodel/SlabViewModel.kt").readText()
        assertTrue(
            "the report row still formats the raw ratio",
            !report.contains("\"Utilization\" to com.civileg.app.utils.DesignNumberFormat.percent(res.utilizationRatio)")
        )
        assertTrue("the report row does not read the shared rule", report.contains("UtilizationDisplay.reportText(res)"))
    }
}
