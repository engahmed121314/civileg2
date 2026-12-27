// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.*
import org.junit.Assert.*
import org.junit.Test

/**
 * Eq 6-65 wall shear row, ECP 203-2025 printed (qu = 1.25 Q/(bw d), 6-8-3-5 b; Eq 4-24).
 * Expected values are hand algebra, not the engine's algorithm.
 * Base case: Lw 4000, bw 300, storey 3000 x 10 (hw/Lw = 7.5 -> ac = 0.133), fcu 30, fyv 250, d 3200.
 *  sqrt(fcu/gc) = sqrt(20) = 4.472136; concrete term 0.9 x 0.133 x 4.472136 = 0.535300; cap 0.55 x 4.472136 = 2.459675.
 *  fyv/gs = 250/1.15 = 217.3913.
 */
class ECPWallShearRowTest {
    private val engine = ECPShearWall()
    private val base = ShearWallInput(
        WallType.SPECIAL, 4000.0, 300.0, 3000.0, 10, 5000.0, 800.0, 3000.0, 30.0, 400.0, 250.0, 25.0,
        shearDepth = 3200.0)

    private fun row(r: ShearWallResult) = r.safetyChecks.first { it.name.startsWith("Wall shear") }

    @Test
    fun minimumSteelCasePasses() {
        // Pu = 5000 kN is above 0.05 fcu Ac = 0.05 x 30 x 1.2e6 = 1800 kN, so the concrete term is neglected
        // (6-8-3-5 c) and mu_req carries the whole shear stress.
        // qu = 1.25 x 800e3 / (300 x 3200) = 1.041667. mu_req = 1.041667/217.3913 = 0.0047917 > 0.0025 min.
        // required 1437.5 mm2/m -> 718.75 per curtain -> 14 mm @ 200 (769.7).
        // mu_st = 2 x 153.938e3/200 / 300000 = 0.0051313; qumax = 0.0051313 x 217.3913 = 1.11551
        val r = engine.designWall(base)
        assertEquals(1.041667, row(r).value, 1e-5)
        assertEquals(1.11551, row(r).limit, 2e-3)
        assertTrue(row(r).isSafe)
        assertTrue(r.unassessed.none { it.startsWith("Wall shear") })
        assertEquals(14, r.horizontalReinforcement.diameter)
        assertEquals(200, r.horizontalReinforcement.spacing)
    }

    @Test
    fun steelIsSizedForShear() {
        // Q = 1500: qu = 1.25 x 1500e3 / 960000 = 1.953125; no concrete term, so mu_req = 1.953125/217.3913
        // = 0.0089844 -> 2695.3 mm2/m, 1347.7 per curtain. 16 mm at 200 gives only 1005.3, so the spacing
        // tightens: floor(201.062e3/1347.7/5) x 5 = 145 mm, which gives 1386.6 per curtain.
        // mu_st = 2 x 201.062e3/145 / 300000 = 0.0092442; qumax = 0.0092442 x 217.3913 = 2.00953 >= qu
        val r = engine.designWall(base.copy(shearForce = 1500.0))
        assertEquals(1.953125, row(r).value, 1e-5)
        assertEquals(2.00953, row(r).limit, 3e-3)
        assertTrue(row(r).isSafe)
        assertEquals(16, r.horizontalReinforcement.diameter)
        assertEquals(145, r.horizontalReinforcement.spacing)
    }

    @Test
    fun stressAboveCapFailsAndOutranksIncomplete() {
        // Q = 2000: qu = 2.604167 > cap 2.459675 -> FAIL, qumax = cap
        val r = engine.designWall(base.copy(shearForce = 2000.0))
        assertEquals(2.604167, row(r).value, 1e-5)
        assertEquals(2.459675, row(r).limit, 1e-5)
        assertFalse(row(r).isSafe)
        assertEquals(ShearWallVerdict.FAIL, r.verdict)
    }

    @Test
    fun lowAxialLoadCreditsTheConcreteTerm() {
        // Pu = 1000 kN is below 0.05 fcu Ac = 1800 kN, so the concrete term stands: qc = 0.9 x 0.133 x
        // 4.472136 = 0.535300. mu_req = (1.041667 - 0.535300)/217.3913 = 0.0023293, under the 0.0025
        // minimum, so the layout is the minimum 10 mm @ 200: mu_st = 785.398/300000 = 0.0026180.
        // qumax = 0.535300 + 0.569128 = 1.10443
        val r = engine.designWall(base.copy(axialLoad = 1000.0))
        assertEquals(1.10443, row(r).limit, 2e-3)
        assertEquals(10, r.horizontalReinforcement.diameter)
        assertEquals(200, r.horizontalReinforcement.spacing)
        assertTrue(row(r).isSafe)
    }

    @Test
    fun alphaCInterpolates() {
        assertEquals(0.18, ECP2025WallShear.alphaC(6000.0, 4000.0), 1e-12)     // 1.5
        assertEquals(0.1565, ECP2025WallShear.alphaC(7000.0, 4000.0), 1e-12)   // 1.75: 0.18 - 0.047 x 0.5
        assertEquals(0.133, ECP2025WallShear.alphaC(8000.0, 4000.0), 1e-12)    // 2.0
    }

    @Test
    fun missingDepthKeepsShearUnassessed() {
        val r = engine.designWall(base.copy(shearDepth = null))
        // A none {} over the checks is true of an empty list: the wall has to have emitted the rows it does carry -
        // flexure (ECPShearWall.kt:130) and the cross-ties row (:278) - before its silence about a shear row means
        // anything. The shear row is missing because the depth is missing, not because nothing was designed.
        assertTrue("the wall must emit its other rows: ${r.safetyChecks.map { it.name }}", r.safetyChecks.isNotEmpty())
        assertTrue(r.safetyChecks.none { it.name.startsWith("Wall shear") })
        assertTrue(r.unassessed.any { it.startsWith("Wall shear") })
        assertNotEquals(ShearWallVerdict.PASS, r.verdict)
    }

    @Test
    fun ordinaryWallHasNoShearRowAndNoShearNote() {
        // 6-5-2 sets the minimum steel of a reinforced ordinary wall and prints no shear strength clause,
        // so the page neither checks a row nor reports a gap it can never close.
        val r = engine.designWall(base.copy(wallType = WallType.ORDINARY))
        // Every ordinary wall gets the Table 6-14 total row (ECPShearWall.kt:242) and the page's code notes
        // (:86-94, :229), so the three absences below are asserted of a wall that was designed, not of empty lists.
        assertTrue(
            "the ordinary wall must emit its Table 6-14 total row: ${r.safetyChecks.map { it.name }}",
            r.safetyChecks.any { it.name.startsWith("Vertical steel, total of both faces") }
        )
        assertTrue("the ordinary wall must carry its notes: ${r.codeNotes}", r.codeNotes.isNotEmpty())
        assertTrue(r.safetyChecks.none { it.name.startsWith("Wall shear") })
        assertTrue(r.unassessed.none { it.startsWith("Wall shear") })
        assertTrue(r.codeNotes.none { it.contains("prints no shear strength clause") })
    }

    @Test
    fun couplingBeamIsNoRowAndDoesNotHoldTheVerdict() {
        // The coupling beam demand, the minimum flexural strength and the end-zone tie term are not computed
        // here and no clause text for them is held, so the rows are deleted rather than reported as open items:
        // nothing is claimed about them, and a coupled wall is judged by the rows this page does compute.
        val r = engine.designWall(base.copy(wallType = WallType.COUPLED))
        // The three absences below are over the unassessed list, and a wall that emitted nothing satisfies all of
        // them: the coupled wall carries a shear row (ECPShearWall.kt:202, the base case enters a depth) and so has
        // been designed before its open items are read.
        assertTrue("the coupled wall must have been designed: ${r.safetyChecks.map { it.name }}", r.safetyChecks.isNotEmpty())
        assertTrue(r.unassessed.none { it.startsWith("Coupling beam") })
        assertTrue(r.unassessed.none { it.startsWith("Minimum flexural strength") })
        assertTrue(r.unassessed.none { it.startsWith("End-zone tie") })
        assertTrue(r.unassessed.none { it.startsWith("Wall shear") })
    }
}
