package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.aci.ACIBeam
import com.civileg.app.domain.calculations.ecp.ECPBeam
import com.civileg.app.domain.calculations.sbc.SBCBeam
import com.civileg.app.domain.calculations.base.BeamDesign
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sqrt

/** Transport tests: keep the steel's spacing visible without changing either clamp. */
class BeamRequiredSpacingTest {
    private fun shear(engine: BeamDesign, vu: Double) = engine.calculateShearReinforcement(
        fcu = 30.0, fy = 400.0, width = 250.0, effectiveDepth = 550.0,
        designShear = vu, axialLoad = 0.0, loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test fun ecpKeepsSteelSpacingBeforeMaximumCap() {
        // ECP 4-30, 4-33, 4-34: Vs = 200000 - 0.12 sqrt(30/1.5) b d N.
        // Two legs of diameter 10: s = Av (400/1.15) d / Vs, then cap at 200 mm.
        val expected = (2 * PI * 10 * 10 / 4) * (400 / 1.15) * 550 /
            (200000 - 0.12 * sqrt(30 / 1.5) * 250 * 550)
        val result = shear(ECPBeam(), 200.0)
        assertEquals(expected, result.requiredSpacing, 1e-8)
        assertEquals(200.0, result.stirrupSpacing, 1e-8)
    }

    @Test fun ecpKeepsSteelSpacingBelowUnchangedFloor() {
        // Same arithmetic at 750 kN: required steel spacing falls below 50 mm.
        val expected = (2 * PI * 10 * 10 / 4) * (400 / 1.15) * 550 /
            (750000 - 0.12 * sqrt(30 / 1.5) * 250 * 550)
        val result = shear(ECPBeam(), 750.0)
        assertEquals(expected, result.requiredSpacing, 1e-8)
        assertEquals(50.0, result.stirrupSpacing, 1e-8)
    }

    // Existing app material conversion fc = 0.8 fcu, not project material acceptance.
    // ACI/SBC 22.5.5.1 and 22.5.10.5.3: Vs = Vu/0.75 - Vc;
    // Vc = 0.17 sqrt(0.8*30) b d N; s = Av fy d / Vs.
    private fun aciSbcExpected(vu: Double): Double =
        (2 * PI * 10 * 10 / 4) * 400 * 550 /
            (vu * 1000 / 0.75 - 0.17 * sqrt(0.8 * 30) * 250 * 550)

    @Test fun aciKeepsSteelSpacingBeforeMaximumCap() {
        val result = shear(ACIBeam(), 180.0)
        assertEquals(aciSbcExpected(180.0), result.requiredSpacing, 1e-8)
        assertEquals(275.0, result.stirrupSpacing, 1e-8)
    }
    @Test fun sbcKeepsSteelSpacingBeforeMaximumCap() {
        val result = shear(SBCBeam(), 180.0)
        assertEquals(aciSbcExpected(180.0), result.requiredSpacing, 1e-8)
        assertEquals(275.0, result.stirrupSpacing, 1e-8)
    }
    @Test fun aciKeepsSteelSpacingBelowUnchangedFloor() {
        val result = shear(ACIBeam(), 750.0)
        assertEquals(aciSbcExpected(750.0), result.requiredSpacing, 1e-8)
        assertEquals(50.0, result.stirrupSpacing, 1e-8)
    }
    @Test fun sbcKeepsSteelSpacingBelowUnchangedFloor() {
        val result = shear(SBCBeam(), 750.0)
        assertEquals(aciSbcExpected(750.0), result.requiredSpacing, 1e-8)
        assertEquals(50.0, result.stirrupSpacing, 1e-8)
    }
}
