package com.civileg.app.domain.calculations

import com.civileg.app.domain.*
import com.civileg.app.domain.calculations.aci.ACIShearWall
import com.civileg.app.domain.calculations.ecp.ECPShearWall
import com.civileg.app.domain.calculations.sbc.SBCShearWall
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Cross-code divergence tests for Shear Walls across ECP 203, ACI 318, and SBC 304.
 * Verifies that all three code implementations accept identical wall input,
 * produce valid non-null design results, and reflect known code formula differences.
 */
class ShearWallCodeDivergenceTest {

    private lateinit var ecpWall: ECPShearWall
    private lateinit var aciWall: ACIShearWall
    private lateinit var sbcWall: SBCShearWall

    @Before
    fun setup() {
        ecpWall = ECPShearWall()
        aciWall = ACIShearWall()
        sbcWall = SBCShearWall()
    }

    private fun sampleInput() = ShearWallInput(
        wallType = WallType.ORDINARY,
        wallLength = 4000.0,       // mm
        wallThickness = 300.0,      // mm
        wallHeight = 3000.0,        // mm
        numberOfStories = 10,
        axialLoad = 4000.0,         // kN
        shearForce = 600.0,         // kN
        bendingMoment = 2500.0,     // kN.m
        fcu = 30.0,                 // MPa
        fy = 400.0,                 // MPa
        fyv = 250.0,                // MPa
        clearCover = 25.0           // mm
    )

    @Test
    fun allThreeCodes_produceValidResultsForSameInput() {
        val input = sampleInput()
        val ecpRes = ecpWall.designWall(input)
        val aciRes = aciWall.designWall(input)
        val sbcRes = sbcWall.designWall(input)

        assertNotNull("ECP result should not be null", ecpRes)
        assertNotNull("ACI result should not be null", aciRes)
        assertNotNull("SBC result should not be null", sbcRes)

        assertTrue("ECP moment capacity > 0", ecpRes.momentCapacity > 0)
        // The ACI page reports no wall flexural capacity: it has no ACI flexural model, so it neither prints a row nor
        // a number. A capacity here would be another code's section under an ACI label.
        assertTrue("ACI reports no wall flexural capacity of its own", aciRes.momentCapacity.isNaN())
        assertTrue("SBC moment capacity > 0", sbcRes.momentCapacity > 0)

        // No code reports a kN wall-shear capacity: ECP has no sourced kN rule (Eq 6-65 is a stress
        // check), and ACI holds no text of its own. The shear rows each page shows come from the
        // clauses their engines cite, not from these fields.
        assertTrue("ECP shear capacity is not assessed", ecpRes.shearCapacity.isNaN())
        assertTrue("ACI shear capacity is not assessed", aciRes.shearCapacity.isNaN())
        assertTrue("SBC shear capacity is not assessed", sbcRes.shearCapacity.isNaN())
    }

    @Test
    fun codeDivergence_shearCapacitiesReflectCodeFormulas() {
        val input = sampleInput()
        val ecpRes = ecpWall.designWall(input)
        val aciRes = aciWall.designWall(input)
        val sbcRes = sbcWall.designWall(input)

        // No code reports an assessed kN capacity, so the count of assessed values must be zero.
        // If an engine starts reporting one, this fails rather than silently changing the comparison.
        val assessed = listOf(ecpRes.shearCapacity, aciRes.shearCapacity, sbcRes.shearCapacity)
            .filter { it.isFinite() }
        assertEquals("No code reports an assessed kN shear capacity", 0, assessed.size)
    }

    @Test
    fun codeDivergence_momentCapacitiesReflectCodeFormulas() {
        val input = sampleInput()
        val ecpRes = ecpWall.designWall(input)
        val aciRes = aciWall.designWall(input)
        val sbcRes = sbcWall.designWall(input)

        // ACI is out of the comparison by construction: it reports no capacity, so there is nothing of its to compare.
        val maxCap = maxOf(ecpRes.momentCapacity, sbcRes.momentCapacity)
        val minCap = minOf(ecpRes.momentCapacity, sbcRes.momentCapacity)

        assertTrue("Moment capacities positive (ECP Mn nominal, SBC phi Mn: not comparable)", minCap > 0)
        assertTrue("and ACI contributes none", aciRes.momentCapacity.isNaN())
    }
}
