package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * No group on the wall-opening page reports an outcome that was not computed.
 *
 * The opening trim is a detailing rule: 11.7.5.1 sets bars around the opening and their anchorage, not an area. It used to
 * report required = provided, which reads as exactly at its limit on the status banner, and isSafe = true, a verdict for a
 * check that never ran. An absent group (the sill on this lane) reported the same true.
 */
class WallOpeningFabricatedOutcomesTest {

    private fun inputs() = WallOpeningDesign.Inputs(
        wallHeightMm = 3000.0,
        wallThicknessMm = 250.0,
        openingWidthMm = 1200.0,
        openingHeightMm = 1200.0,
        openingFromBaseMm = 900.0,
        wallLengthMm = 5000.0,
        fcu = 25.0,
        fy = 420.0,
        loadAboveOpeningKNm = 30.0,
        loadBasisConfirmed = true
    )

    @Test
    fun theOpeningTrimCarriesNoRequirementAndNoVerdict() {
        val r = SBCWallOpening().design(inputs())
        val trim = r.openingReinforcement
        assertNull("no check ran on the trim", trim.isSafe)
        assertEquals("no area is demanded by a detailing rule", 0.0, trim.areaRequiredMm2, 0.0)
        assertTrue("the bars are still specified", trim.areaProvidedMm2 > 0.0)
        assertTrue(r.calculationSteps.any { it.contains("A detailing rule") })
    }

    @Test
    fun anAbsentGroupCarriesNoVerdictEither() {
        assertNull(SBCWallOpening().design(inputs()).sillReinforcement.isSafe)
    }

    @Test
    fun aComputedGroupStillCarriesItsVerdict() {
        val r = SBCWallOpening().design(inputs())
        assertNotNull("the wall mesh is computed, so it has a verdict", r.verticalReinforcementEachSide.isSafe)
        assertTrue(r.verticalReinforcementEachSide.areaRequiredMm2 > 0.0)
    }

    @Test
    fun theEcpMeshStepStatesItsTwoLayerAssumption() {
        val steps = ECPWallOpening().design(inputs()).calculationSteps
        val statement = steps.first { it.contains("تقسيم الشبكة") }
        assertTrue(statement, statement.contains("بافتراض طبقتين"))
        assertTrue(statement, statement.contains("لم تُقرأ"))
    }
}
