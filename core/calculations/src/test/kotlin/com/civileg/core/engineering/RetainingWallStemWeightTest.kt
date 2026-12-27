package com.civileg.core.engineering

import com.civileg.app.domain.calculations.aci.ACIRetainingWall
import com.civileg.app.domain.calculations.base.RetainingWallInput
import com.civileg.app.domain.calculations.ecp.ECPRetainingWall
import com.civileg.app.domain.calculations.sbc.SBCRetainingWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The stem stands on the base slab, and the slab is weighed on its own line right beside it. Weighing the stem over
 * the full H counts the slab's thickness twice: 3.25 kN/m of concrete that is not in the wall, carried at the stem's
 * arm, which raises the resisting moment and every stability factor that divides by the overturning moment.
 *
 * Worked case: 4.0 m wall, stem 0.4 m at the base and 0.25 m at the top, base 2.0 m wide and 0.4 m thick, toe 0.5 m,
 * heel 1.5 m, backfill 18 kN/m3 at phi = 30 (ka = 1/3), surcharge 10 kN/m2, water table at the base.
 *
 *   stem  = 0.5*(0.4+0.25)*(4.0-0.4)*25 = 29.25 kN/m at 0.5 + (0.16+0.10+0.0625)/(3*0.65) = 0.665385 m
 *   base  = 2.0*0.4*25                   = 20.00 kN/m at 1.0 m
 *   soil  = 1.5*(4.0-0.4)*18             = 97.20 kN/m at 2.0 - 0.75 = 1.25 m
 *   Mr    = 29.25*0.665385 + 20*1.0 + 97.20*1.25 = 160.9625 kN.m/m
 *   Mo    = 48.0*(4/3) + 13.3333*2.0     = 90.6667 kN.m/m   ->   FS = 1.7753
 * With the slab counted twice (stem 32.50 kN/m) the same wall gives 163.125/90.6667 = 1.7992.
 */
class RetainingWallStemWeightTest {

    private val input = RetainingWallInput(
        wallHeight = 4.0,
        stemBaseThickness = 0.4,
        stemTopThickness = 0.25,
        baseWidth = 2.0,
        baseThickness = 0.4,
        toeLength = 0.5,
        heelLength = 1.5,
        soilDensity = 18.0,
        frictionAngle = 30.0,
        surchargeLoad = 10.0,
        waterTableDepth = 4.0,
        fcu = 25.0,
        fy = 420.0
    )

    private val expectedFs = 160.9625 / (48.0 * (4.0 / 3.0) + (1.0 / 3.0) * 10.0 * 4.0 * 2.0)
    private val doubledFs = 163.125 / (48.0 * (4.0 / 3.0) + (1.0 / 3.0) * 10.0 * 4.0 * 2.0)

    @Test
    fun ecp_overturningFs_weighsTheStemOverItsOwnHeight() {
        assertEquals(1.7753, expectedFs, 0.0001)
        val fs = ECPRetainingWall().designRetainingWall(input).overturningFS
        assertEquals(expectedFs, fs, 1e-6)
        assertTrue("the double count gives $doubledFs", fs < doubledFs - 0.01)
    }

    @Test
    fun aci_overturningFs_weighsTheStemOverItsOwnHeight() {
        val fs = ACIRetainingWall().designRetainingWall(input).overturningFS
        assertEquals(expectedFs, fs, 1e-6)
    }

    @Test
    fun sbc_overturningFs_weighsTheStemOverItsOwnHeight() {
        val fs = SBCRetainingWall().designRetainingWall(input).overturningFS
        assertEquals(expectedFs, fs, 1e-6)
    }
}
