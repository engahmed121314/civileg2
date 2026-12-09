package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACITank
import com.civileg.app.domain.calculations.base.TankResult
import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import com.civileg.app.domain.calculations.sbc.SBCFooting
import com.civileg.app.domain.calculations.sbc.SBCSlabCommon
import com.civileg.app.domain.calculations.sbc.SBCTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The per-code engines now call the ratio seams instead of dividing inline. This pins the wiring for the
 * sites whose two operands the result also carries, by dividing those two fields here and comparing:
 * a wiring that divided the wrong pair, or bypassed the seam, fails this. The ratio's own behaviour at
 * the limit and one step past it is pinned in RatioSeamsTest, not here.
 *
 * The sites not exercised here are named in the commit body with the reason.
 */
class EngineRatioWiringTest {

    private fun assertTankRatios(name: String, result: TankResult) {
        val wall = result.wallReinforcement
        assertEquals(
            "$name wall steel: required / provided",
            wall.astRequired / wall.astProvided,
            wall.utilizationRatio,
            1e-12
        )
        val base = result.baseReinforcement
        assertEquals(
            "$name base steel: required / provided",
            base.astRequired / base.astProvided,
            base.utilizationRatio,
            1e-12
        )
    }

    @Test
    fun `aci tank wall and base ratios are the required over the provided the result carries`() {
        assertTankRatios(
            "ACI",
            ACITank().calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        )
    }

    @Test
    fun `ecp tank wall and base ratios are the required over the provided the result carries`() {
        assertTankRatios(
            "ECP",
            ECPTank().calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        )
    }

    @Test
    fun `sbc tank wall and base ratios are the required over the provided the result carries`() {
        assertTankRatios(
            "SBC",
            SBCTank().calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        )
    }

    @Test
    fun `footing one way shear ratio is the demand over the capacity the check carries`() {
        val check = SBCFooting().checkPunchingAtFootingEnd(
            fcu = 25.0, cLong = 400.0, cTrans = 400.0, d = 415.0,
            pu = 1792.0, qu = 700.0, eOut = 600.0, widthMm = 1600.0
        )
        assertTrue("the ratio must be a real number, not a sentinel: ${check.utilizationRatio}", check.utilizationRatio > 0.0)
        assertEquals(check.appliedShear / check.shearCapacity, check.utilizationRatio, 1e-12)
    }

    @Test
    fun `slab shear ratio at a zero capacity reads as failing, not as passing`() {
        // Before the seam this line printed 0.0 for an unformed capacity: a zero utilization reads as a pass.
        val check = SBCSlabCommon.shearResult(vu = 50.0, phiVc = 0.0, d = 100.0, failure = false)
        assertEquals(50.0 / 1e-9, check.utilizationRatio, 1.0)
        assertTrue(
            "an unformed capacity must not print as a passing ratio: ${check.utilizationRatio}",
            check.utilizationRatio > 1.0
        )
    }

    @Test
    fun `slab shear ratio at a formed capacity is the demand over the capacity`() {
        val check = SBCSlabCommon.shearResult(vu = 100.0, phiVc = 200.0, d = 100.0, failure = false)
        assertEquals(0.5, check.utilizationRatio, 0.0)
    }

    @Test
    fun `footing one way shear above 150 per cent prints the computed ratio`() {
        // 6000 kN on a 1.6 m footing at 3000 kPa: demand 4.43 MPa against a 1.24 MPa capacity, so the
        // check is at 3.58. A 0.0..1.5 band would have printed 150 per cent here.
        val check = SBCFooting().checkPunchingAtFootingEnd(
            fcu = 25.0, cLong = 400.0, cTrans = 400.0, d = 415.0,
            pu = 6000.0, qu = 3000.0, eOut = 600.0, widthMm = 1600.0
        )
        assertEquals(check.appliedShear / check.shearCapacity, check.utilizationRatio, 1e-12)
        assertTrue(
            "a check at ${check.utilizationRatio} must not be banded to 1.5",
            check.utilizationRatio > 1.5
        )
    }
}
