// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.exposure

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The wall's cover minimum, read from the printed rows of SBC 304-CR-18 / ACI 318 Table 20.6.1.3.1.
 *
 * Every value here is a literal the app already holds for the slab page (`SBCAdvancedSlab.SbcCoverRow`), so this
 * test pins the wall to the same printed rows and no new number enters the code. The row a wall reads is the one
 * the table prints for "Slabs, joists, and walls": 20 mm for Dia 36 and smaller, 40 mm for Dia 40 and Dia 50. The
 * beam and column row of the same table gives 40 mm for the same interior exposure, which is why taking it would
 * over-design every wall.
 */
class WallCoverRuleTest {

    private fun cover(surface: SurfaceExposure, barMm: Double, severity: EnvironmentSeverity? = null) =
        WallCoverRule.cover(Exposure(surface, severity), barMm)

    private fun mm(outcome: CoverOutcome): Double = (outcome as CoverOutcome.Cover).mm

    @Test
    fun anInteriorWallReadsTheSlabJoistAndWallRow() {
        // Dia 36 and smaller: the 20 mm row, not the beam and column row's 40 mm.
        assertEquals(20.0, mm(cover(SurfaceExposure.INTERIOR, 12.0)), 0.0)
        assertEquals(20.0, mm(cover(SurfaceExposure.INTERIOR, 25.0)), 0.0)
        assertEquals(20.0, mm(cover(SurfaceExposure.INTERIOR, 36.0)), 0.0)
        // Dia 40 and Dia 50: the other printed row of the same condition.
        assertEquals(40.0, mm(cover(SurfaceExposure.INTERIOR, 40.0)), 0.0)
        assertEquals(40.0, mm(cover(SurfaceExposure.INTERIOR, 50.0)), 0.0)
    }

    @Test
    fun theRowIsNamedAsThePrintNamesIt() {
        val outcome = cover(SurfaceExposure.INTERIOR, 16.0) as CoverOutcome.Cover
        assertEquals("Table 20.6.1.3.1", outcome.governingTable)
        assertTrue("the row names its condition: ${outcome.governingRow}",
            outcome.governingRow.contains("Not exposed to weather or in contact with ground"))
        assertTrue("the row names the member a wall belongs to: ${outcome.governingRow}",
            outcome.governingRow.contains("Slabs, joists, and walls"))
        assertTrue("the row names the bars: ${outcome.governingRow}",
            outcome.governingRow.contains("Dia 36 bar and smaller"))
    }

    @Test
    fun exposedAndGroundContactReadTheExposedRows() {
        assertEquals(50.0, mm(cover(SurfaceExposure.EXPOSED_TO_WEATHER, 20.0)), 0.0)
        assertEquals(40.0, mm(cover(SurfaceExposure.EXPOSED_TO_WEATHER, 12.0)), 0.0)
        assertEquals(50.0, mm(cover(SurfaceExposure.IN_CONTACT_WITH_GROUND, 25.0)), 0.0)
        assertEquals(75.0, mm(cover(SurfaceExposure.CAST_AGAINST_GROUND, 25.0)), 0.0)
    }

    @Test
    fun aSeverityTheTableDoesNotPrintIsRefusedRatherThanMapped() {
        val outcome = cover(SurfaceExposure.INTERIOR, 16.0, EnvironmentSeverity.SEVERE)
        assertTrue("a severity has no row in this table", outcome is CoverOutcome.Refused)
        assertTrue((outcome as CoverOutcome.Refused).reasonEn.contains("severity"))
    }

    @Test
    fun aBarSizeTheRowDoesNotListIsRefusedRatherThanBorrowed() {
        // The interior row lists Dia 36 and smaller, and Dia 40 and Dia 50. Dia 38 is in neither.
        assertTrue(cover(SurfaceExposure.INTERIOR, 38.0) is CoverOutcome.Refused)
        // The exposed row lists Dia 18 through Dia 50 and Dia 16 and smaller. Dia 17 is in neither.
        assertTrue(cover(SurfaceExposure.EXPOSED_TO_WEATHER, 17.0) is CoverOutcome.Refused)
    }

    @Test
    fun aNonPositiveBarIsRefused() {
        assertTrue(cover(SurfaceExposure.INTERIOR, 0.0) is CoverOutcome.Refused)
    }
}
