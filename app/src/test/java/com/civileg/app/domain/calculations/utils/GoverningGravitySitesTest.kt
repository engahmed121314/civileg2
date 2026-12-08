package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.ecp.ECPFlatSlab
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The ACI gravity sites design on the governing Table 5.3.1 combination: the greater of (5.3.1a) U = 1.4D and
 * (5.3.1b) U = 1.2D + 1.6L, and the printed row names the one that governed rather than a fixed pair.
 *
 * The two cases the patch has to be shown on: a heavy-dead, light-live beam where 1.4D governs (the beam page was
 * 3.70 kN/m light on a fixed 1.2D + 1.6L), and a beam where the pair governs, to show the maximum did not become
 * a 1.4D switch.
 */
class GoverningGravitySitesTest {

    // designBeam is an instance method on CalculatorEngine(SettingsManager), not a static one; the engine reads no
    // setting on this path, so a relaxed mock is the same construction BeamBentUpWiringTest uses.
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun beam(dead: Double, live: Double, code: DesignCode) = engine.designBeam(
        width = 250.0, height = 500.0, span = 6.0, fcu = 30.0, fy = 420.0,
        deadLoad = dead, liveLoad = live, preferredDiameter = 16, code = code,
        autoIncludeSelfWeight = false
    )

    private fun loadStep(r: CalculatorEngine.BeamResult) =
        r.calculationSteps.first { it.title == "Ultimate Load" }

    @Test
    fun aciBeamDesignedOnDeadOnlyWhenItGoverns() {
        // D = 22.5, L = 0.5: 1.4D = 31.50 against 1.2D + 1.6L = 27.80. Hinged-hinged, wu L^2 / 8 at 6 m.
        val r = beam(22.5, 0.5, DesignCode.ACI)
        assertEquals("wu = 1.4D (DL includes self-weight)", loadStep(r).formula)
        assertEquals("wu = 31.50 kN/m", loadStep(r).result)
    }

    @Test
    fun aciBeamDesignedOnThePairWhenLiveIsHeavy() {
        // D = 10, L = 5: 1.4D = 14.00 against 1.2D + 1.6L = 20.00, so the pair governs and the max changed nothing.
        val r = beam(10.0, 5.0, DesignCode.ACI)
        assertEquals("wu = 1.2D + 1.6L (DL includes self-weight)", loadStep(r).formula)
        assertEquals("wu = 20.00 kN/m", loadStep(r).result)
    }

    @Test
    fun ecpSlabTakesEq32InsideTheBand() {
        // D = 10, L = 3 is inside the band (3 <= 7.5): 1.5 x 13.0 = 19.5, against Eq 3-1's 1.4 x 10 + 1.6 x 3 = 18.8.
        assertEquals(19.5, ECPFlatSlab().getFactoredLoad(10.0, 3.0), 1e-9)
    }

    @Test
    fun ecpSlabFallsBackToEq31AboveTheBand() {
        // D = 10, L = 9 is outside it (9 > 7.5), so Eq 3-2 is not permitted: 1.4 x 10 + 1.6 x 9 = 28.4.
        assertEquals(28.4, ECPFlatSlab().getFactoredLoad(10.0, 9.0), 1e-9)
    }

    @Test
    fun sbcBeamStillOnItsOnePair() {
        // SBC 304-CR-2018 Table 5.3.1 Eq 5.3.1b: 1.4D + 1.7L, and no maximum is formed for SBC.
        val r = beam(10.0, 5.0, DesignCode.SBC)
        assertEquals("wu = 1.4D + 1.7L (DL includes self-weight)", loadStep(r).formula)
        assertEquals("wu = 22.50 kN/m", loadStep(r).result)
    }
}
