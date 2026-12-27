// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203/2025 6-8-1-3 (و) and 6-8-2-2-3 (أ), printed pages 6-80 and 6-84. Expected values are worked by hand from the
 * printed terms: L0 = max(Ho/6, larger side, 500) and so = min(8 db or 6 db, 24 dt, half the smaller side, 150).
 */
class InclinedColumnDetailingTest {

    @Test
    fun theLargerSectionSideGovernsTheCriticalLengthOnATypicalColumn() {
        val r = InclinedColumnDetailing.design(
            clearHeightAlongAxisMm = 3000.0, largerSectionMm = 600.0, smallerSectionMm = 300.0,
            smallestBarMm = 16.0, tieDiameterMm = 10.0, fyMpa = 420.0, inclined = true
        )
        // Ho/6 = 500, the larger side = 600, 500 mm -> 600 governs
        assertEquals(600.0, r.criticalLengthMm, 1e-9)
        assertEquals(InclinedColumnDetailing.CriticalBasis.SECTION_SIDE, r.criticalBasis)
        // so = min(8 x 16 = 128, 24 x 10 = 240, 300/2 = 150, 150) = 128
        assertEquals(128.0, r.tieSpacingCriticalMm, 1e-9)
        assertEquals(200.0, r.tieSpacingElsewhereMm, 1e-9)  // min(2 x 128, 200)
        assertEquals(64.0, r.firstTieFromFaceMm, 1e-9)      // so/2
    }

    @Test
    fun aTallColumnPutsHoOverSixInCharge() {
        val r = InclinedColumnDetailing.design(
            clearHeightAlongAxisMm = 4800.0, largerSectionMm = 600.0, smallerSectionMm = 300.0,
            smallestBarMm = 16.0, tieDiameterMm = 10.0, fyMpa = 420.0, inclined = true
        )
        assertEquals(800.0, r.criticalLengthMm, 1e-9)  // 4800/6 = 800 > 600
        assertEquals(InclinedColumnDetailing.CriticalBasis.HO_OVER_SIX, r.criticalBasis)
    }

    @Test
    fun theFiveHundredMillimetreFloorGovernsAShortStockyColumn() {
        val r = InclinedColumnDetailing.design(
            clearHeightAlongAxisMm = 1800.0, largerSectionMm = 400.0, smallerSectionMm = 400.0,
            smallestBarMm = 16.0, tieDiameterMm = 10.0, fyMpa = 420.0, inclined = true
        )
        assertEquals(500.0, r.criticalLengthMm, 1e-9)  // 300, 400, 500 -> 500
        assertEquals(InclinedColumnDetailing.CriticalBasis.FIVE_HUNDRED_MM, r.criticalBasis)
    }

    @Test
    fun fy500TakesSixBarDiameters() {
        val r = InclinedColumnDetailing.design(
            clearHeightAlongAxisMm = 3000.0, largerSectionMm = 600.0, smallerSectionMm = 400.0,
            smallestBarMm = 20.0, tieDiameterMm = 12.0, fyMpa = 500.0, inclined = true
        )
        // min(6 x 20 = 120, 24 x 12 = 288, 400/2 = 200, 150) = 120
        assertEquals(120.0, r.tieSpacingCriticalMm, 1e-9)
    }

    @Test
    fun aGradeBetweenTheTwoInTheClauseTakesTheSmallerCoefficient() {
        // 6-8-2-2-3 (أ) gives 8 db at 420 and 6 db at 500 and says nothing about 460. The smaller coefficient is taken,
        // which is the safe side; the page prints that as a reading.
        val r = InclinedColumnDetailing.design(
            clearHeightAlongAxisMm = 3000.0, largerSectionMm = 600.0, smallerSectionMm = 400.0,
            smallestBarMm = 16.0, tieDiameterMm = 12.0, fyMpa = 460.0, inclined = true
        )
        // min(6 x 16 = 96, 24 x 12 = 288, 400/2 = 200, 150) = 96
        assertEquals(96.0, r.tieSpacingCriticalMm, 1e-9)
    }

    @Test
    fun anInclinedMemberCarriesNoLapSpliceAndAVerticalOneDoes() {
        val inclined = InclinedColumnDetailing.design(
            clearHeightAlongAxisMm = 3000.0, largerSectionMm = 600.0, smallerSectionMm = 300.0,
            smallestBarMm = 16.0, tieDiameterMm = 10.0, fyMpa = 420.0, inclined = true
        )
        assertFalse("an inclined column carries full-length bars, no laps", inclined.lapSplicesPermitted)
        val vertical = InclinedColumnDetailing.design(
            clearHeightAlongAxisMm = 3000.0, largerSectionMm = 600.0, smallerSectionMm = 300.0,
            smallestBarMm = 16.0, tieDiameterMm = 10.0, fyMpa = 420.0, inclined = false
        )
        assertTrue("a vertical column keeps the code's splice rules", vertical.lapSplicesPermitted)
    }
}
