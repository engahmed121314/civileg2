package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The report's inputs table states the inputs the design was computed from.
 *
 * It stated the type, the geometry, the three material strengths and the three forces, and left out the cover that
 * turns the thickness into the effective depth, the tie diameter that narrows s0, the flange a flanged wall is designed
 * on, and - on a coupled wall - every dimension of the beam the page checks. A reader of the handed-over report could
 * not recover the depth the design ran on from the sheet it was printed on.
 */
class ShearWallReportInputsTest {

    private fun source(
        type: String = "SPECIAL",
        shape: String = "Rectangular",
        code: String = "ECP",
        tie: String = "",
        flangeWidth: String = "0",
        flangeThickness: String = "0"
    ) = ShearWallReportInputs.Source(
        wallTypeKey = type, wallShape = shape, designCode = code,
        wallLengthMm = "3000", wallThicknessMm = "200", storyHeightM = "3.0",
        numberOfStories = "5", fcuMpa = "30", fyMpa = "400", fyvMpa = "250",
        axialLoadKn = "500", shearForceKn = "300", bendingMomentKnm = "600",
        clearCoverMm = "25", shearDepthMm = "2400", clearHeightMm = "2700",
        endBarCount = "4", endBarDiameter = "16", endZoneLengthMm = "600",
        tieDiameterMm = tie, flangeWidthMm = flangeWidth, flangeThicknessMm = flangeThickness,
        couplingBeamLengthM = "1.5", couplingBeamHeightM = "1.2", couplingBeamClearSpanM = "1.0",
        couplingBeamEffectiveDepthMm = "1100", couplingDiagonalBarCount = "2",
        couplingDiagonalBarDiameterMm = "16", couplingDiagonalAngleDeg = "45", couplingBeamShearKn = "180"
    )

    @Test
    fun theCoverTheDepthsWereMeasuredFromIsOneOfItsInputs() {
        assertEquals("the cover every steel area was computed on", "25 mm",
            ShearWallReportInputs.rows(source())["Clear Cover"])
    }

    @Test
    fun aTieIsStatedOnlyWhenOneWasDesignedWith() {
        assertFalse("no tie entered, no tie row", ShearWallReportInputs.rows(source()).containsKey("Tie diameter"))
        assertEquals("250 mm", ShearWallReportInputs.rows(source(tie = "250"))["Tie diameter"])
    }

    @Test
    fun aFlangedWallStatesTheFlangeItWasDesignedOn() {
        assertFalse("a rectangular wall has no flange to state",
            ShearWallReportInputs.rows(source()).containsKey("Flange width"))
        val flanged = ShearWallReportInputs.rows(source(shape = "L-shaped", flangeWidth = "800", flangeThickness = "200"))
        assertEquals("800 mm", flanged["Flange width"])
        assertEquals("200 mm", flanged["Flange thickness"])
    }

    @Test
    fun aCoupledWallStatesTheBeamThePageChecks() {
        assertFalse("an ordinary or special wall has no coupling beam",
            ShearWallReportInputs.rows(source(type = "SPECIAL")).containsKey("Coupling beam length"))
        val coupled = ShearWallReportInputs.rows(source(type = "COUPLED"))
        assertEquals("1.5 m", coupled["Coupling beam length"])
        assertEquals("2 T16", coupled["Coupling diagonal bars"])
        assertEquals("180 kN", coupled["Coupling beam shear"])
    }

    @Test
    fun theRowsThatWereThereBeforeAreStillThere() {
        val ecp = ShearWallReportInputs.rows(source())
        assertEquals("Special Shear Wall", ecp["Wall Type"])
        assertEquals("3000 mm", ecp["Wall Length"])
        assertEquals("2700 mm", ecp["Clear storey height hu"])
        assertEquals("2400 mm", ecp["Effective depth d (Eq 6-65)"])
        assertEquals("4 T16", ecp["End-zone bars per end"])
        // d and hu are ECP's only, as the page states.
        val aci = ShearWallReportInputs.rows(source(code = "ACI"))
        assertFalse(aci.containsKey("Effective depth d (Eq 6-65)"))
        assertTrue("the code row is still printed", aci.containsKey("Design Code"))
    }
}
