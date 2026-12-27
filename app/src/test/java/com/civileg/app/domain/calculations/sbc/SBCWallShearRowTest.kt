// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.*
import org.junit.Assert.*
import org.junit.Test

/**
 * SBC 304 in-plane wall shear (11.5.4, 18.10.4). Hand algebra, entered strength used as f'c = 30.
 * Lw 4000, h 300, d = 0.8 Lw = 3200 (11.5.4.2), sqrt(30) = 5.477226, phi = 0.75 (Table 21.2.1), fyt = 250.
 *  Vc = 0.17 x 5.477226 x 300 x 3200 = 893.88 kN; cap 0.83 sqrt(f'c) h d = 4364.25 kN.
 */
class SBCWallShearRowTest {
    private val engine = SBCShearWall()
    private val base = ShearWallInput(
        WallType.ORDINARY, 4000.0, 300.0, 3000.0, 10, 5000.0, 800.0, 3000.0, 30.0, 400.0, 250.0, 25.0)
    private fun row(r: ShearWallResult) = r.safetyChecks.first { it.name.startsWith("Wall shear") }

    @Test
    fun ordinaryWallMinimumSteelPasses() {
        // Vu/phi = 1066.7; needed Vs = 172.8 kN -> 0.216 mm2/mm, minimum 0.0025 x 300 = 0.75 mm2/mm governs (11.6.2 b).
        // 10 mm @ 205 (two curtains): Av/s = 157.0796/205 = 0.766242; Vs = 0.766242 x 250 x 3200 = 612.99 kN
        // Vn = 893.88 + 612.99 = 1506.88; phi Vn = 1130.16
        val r = engine.designWall(base)
        assertEquals(1130.16, row(r).limit, 0.05)
        assertTrue(row(r).isSafe)
        assertEquals(10, r.horizontalReinforcement.diameter)
        assertEquals(205, r.horizontalReinforcement.spacing)
    }

    @Test
    fun ordinaryWallSteelSizedForShear() {
        // Vu = 3000: Vu/phi = 4000 <= cap 4364.25. Vs = 4000 - 893.88 = 3106.12 kN -> Av/s = 3.8827 mm2/mm
        // 3882.7 mm2/m: 16 mm needs s = 103.5 -> 100 mm. prov = 4021.2; Vs = 4.0212 x 800 = 3217.0; Vn = 4110.9; phi Vn = 3083.2
        val r = engine.designWall(base.copy(shearForce = 3000.0))
        assertEquals(3083.2, row(r).limit, 0.5)
        assertTrue(row(r).isSafe)
        assertEquals(100, r.horizontalReinforcement.spacing)
    }

    @Test
    fun ordinaryWallAboveMaximumFails() {
        // Vu = 4000: Vu/phi = 5333 > 4364.25 (11.5.4.3) -> FAIL, outranks the unassessed items
        val r = engine.designWall(base.copy(shearForce = 4000.0))
        assertFalse(row(r).isSafe)
        assertEquals(ShearWallVerdict.FAIL, r.verdict)
    }

    @Test
    fun specialWallIsNotPassedBecausePhiDependsOnFlexure() {
        // alpha_c = 0.17 (hw/lw = 7.5); Acv = 1.2e6; Vu = 800 passes with phi 0.75 but phi 0.60 not decidable
        val r = engine.designWall(base.copy(wallType = WallType.SPECIAL))
        // none {} is true of an empty list: the special wall must emit the rows it does carry before the absence
        // of a shear row says anything.
        assertTrue("the wall must emit its own rows: ${r.safetyChecks.map { it.name }}", r.safetyChecks.isNotEmpty())
        assertTrue(
            "no wall shear row is reported when phi cannot be fixed",
            r.safetyChecks.none { it.name.startsWith("Wall shear") }
        )
        assertTrue(
            "the unassessed note names the clause the phi depends on",
            r.unassessed.any { it.contains("SBC 304 18.10.4") }
        )
        assertNotEquals(ShearWallVerdict.PASS, r.verdict)
    }

    @Test
    fun specialWallAboveCapFails() {
        // Vu = 4000 kN: Vu/(0.75 Acv) = 4.444 > 0.66 sqrt(30) = 3.615 N/mm2 (18.10.4.4) -> FAIL even with phi 0.75
        val r = engine.designWall(base.copy(wallType = WallType.SPECIAL, shearForce = 4000.0))
        assertFalse(row(r).isSafe)
        assertEquals(ShearWallVerdict.FAIL, r.verdict)
    }

    @Test
    fun unsourcedRowsAreGone() {
        val r = engine.designWall(base)
        // Sourced rows now present (0005): flexure SBC 304 22.2/22.4 with phi Table 21.2.2;
        // axial 22.4.2.1/22.4.2.2. The unsourced slenderness and coupling rows stay gone.
        assertTrue(r.safetyChecks.any { it.name.startsWith("Flexure Mu <= phi Mn") && it.name.contains("22.4") })
        assertTrue(r.safetyChecks.any { it.name.startsWith("Axial Pu <= phi Pn,max") && it.name.contains("22.4.2.1") })
        assertTrue(r.safetyChecks.none { it.name.startsWith("Slenderness") || it.name.startsWith("Coupling") || it.name.startsWith("Flexure (") || it.name.startsWith("Axial (") })
        // The unsourced slenderness row is replaced by the sourced thickness row, so what this test now guards is
        // that no unsourced row survives under any name and that the gap is gone rather than renamed.
        assertTrue("the thickness row is sourced to the table that prints it: ${r.safetyChecks.map { it.name }}",
            r.safetyChecks.any { it.name.startsWith("Minimum wall thickness (SBC 304 Table 11.3.1.1") })
        assertTrue("no slenderness row survives under any name: ${r.safetyChecks.map { it.name }}",
            r.safetyChecks.none { it.name.startsWith("Slenderness") })
        assertTrue("nothing is left unassessed on this wall: ${r.unassessed}", r.unassessed.isEmpty())
        assertEquals("the verdict is the rows' alone, so it is PASS or FAIL and never INCOMPLETE",
            if (r.safetyChecks.all { it.isSafe }) ShearWallVerdict.PASS else ShearWallVerdict.FAIL, r.verdict)
    }
}
