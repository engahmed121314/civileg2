package com.civileg.app.domain.calculations.soilstructure

import com.civileg.app.domain.calculations.base.SoilStructureInteraction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The soil page reports no verdict for a check it did not run.
 *
 * Settlement is not computed there, and no sourced acceptance criterion for overturning or sliding is held, yet both groups
 * used to report isSafe = true while the page's own verdict said overall stability was incomplete. The flags now say what
 * happened: nothing was assessed.
 */
class SoilStructureNotAssessedTest {

    private val inputs = SoilStructureInteraction.Inputs(
        foundationLengthMm = 5000.0,
        foundationWidthMm = 4000.0,
        foundationThicknessMm = 400.0,
        columnLoadKN = 500.0,
        momentKNm = 100.0,
        soilBearingCapacityKpa = 150.0,
        soilUnitWeightKnm3 = 18.0,
        frictionAngleDeg = 30.0,
        fcu = 25.0,
        fy = 360.0,
        embedmentDepthMm = 500.0
    )

    @Test
    fun settlementAndStabilityCarryNoVerdictOnAnyLane() {
        listOf(ECPSoilStructure(), ACISOilStructure(), SBCSoilStructure()).forEach { engine ->
            val res = engine.design(inputs)
            assertNull("settlement is not computed here", res.settlement.isSafe)
            assertNull("no sourced criterion, so no verdict", res.stability.isSafe)
            assertFalse("the page never reports an unqualified safe", res.isSafe)
            assertEquals("bearing is a real check and keeps its verdict", res.bearingChecksPass, res.bearing.isSafe)
        }
    }

    @Test
    fun thePageSaysWhatItDidNotAssess() {
        val notes = SBCSoilStructure().design(inputs).codeNotes
        assertTrue(notes.any { it.startsWith("Settlement is not computed") })
        assertTrue(notes.any { it.startsWith("الهبوط غير محسوب") })
    }
}
