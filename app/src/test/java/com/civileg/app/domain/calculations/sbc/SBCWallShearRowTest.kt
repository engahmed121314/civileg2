package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.*
import org.junit.Assert.*
import org.junit.Test

/**
 * SBC 304-CR-18 in-plane wall shear (11.5.4, 18.10.4). Hand algebra, entered strength used as f'c = 30.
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
        // Sourced rows now present (0005): flexure SBC 304-CR-18 22.2/22.4 with phi Table 21.2.2;
        // axial 22.4.2.1/22.4.2.2. The unsourced slenderness and coupling rows stay gone.
        assertTrue(r.safetyChecks.any { it.name.startsWith("Flexure Mu <= phi Mn") && it.name.contains("22.4") })
        assertTrue(r.safetyChecks.any { it.name.startsWith("Axial Pu <= phi Pn,max") && it.name.contains("22.4.2.1") })
        assertTrue(r.safetyChecks.none { it.name.startsWith("Slenderness") || it.name.startsWith("Coupling") || it.name.startsWith("Flexure (") || it.name.startsWith("Axial (") })
        assertTrue(r.unassessed.none { it.startsWith("Slenderness") })
    }

    /**
     * Second order, 6.6.4.5 with beta_dns 1, k 1, Cm 1. Lw 4000, bw 300, lu 3000, entered strength used as f'c = 30.
     * Ec = 4700 x sqrt(30) = 25743.0; Ig = 4000 x 300^3 / 12 = 9.0e9; (EI)eff = 0.4 Ec Ig / 2 = 4.63373e13 N.mm2
     * Pc = pi^2 x 4.63373e13 / 3000^2 = 50815 kN; 0.75 Pc = 38111 kN.
     * Pu 5000: delta = 1 / (1 - 5000/38111) = 1.1510 <= 1.4.
     */
    @Test
    fun secondOrderRowsPassAndOrdinaryWallCanPass() {
        val r = engine.designWall(base)
        val pc = r.safetyChecks.first { it.name.startsWith("Second order Pu") }
        val dl = r.safetyChecks.first { it.name.startsWith("Second order delta") }
        assertEquals(38111.0, pc.limit, 40.0)
        assertEquals(1.1510, dl.value, 0.002)
        assertTrue(pc.isSafe && dl.isSafe)
        assertTrue(r.utilizationRatio.isFinite())
        // Flexure holds for the default input (phi Mn about 9790 kN.m vs Mu 3000, hand-simulated), shear holds, so PASS.
        assertTrue(r.unassessed.isEmpty())
        assertTrue(r.safetyChecks.all { it.isSafe })
        assertEquals(ShearWallVerdict.PASS, r.verdict)
    }

    @Test
    fun deltaAboveOnePointFourFails() {
        // delta 1.4 at Pu = 0.75 Pc x (1 - 1/1.4) = 38111 x 0.285714 = 10889 kN; 12000 kN gives delta = 1.4596 (flexure still holds there)
        val r = engine.designWall(base.copy(axialLoad = 12000.0))
        assertFalse(r.safetyChecks.first { it.name.startsWith("Second order delta") }.isSafe)
        assertEquals(ShearWallVerdict.FAIL, r.verdict)
    }

    @Test
    fun puAboveThreeQuartersPcFailsWithoutDelta() {
        val r = engine.designWall(base.copy(axialLoad = 40000.0))
        assertFalse(r.safetyChecks.first { it.name.startsWith("Second order Pu") }.isSafe)
        assertTrue(r.safetyChecks.none { it.name.startsWith("Second order delta") })
        assertEquals(ShearWallVerdict.FAIL, r.verdict)
    }

    @Test
    fun specialWallBoundaryWidthRowOnlyWhereElementRequired() {
        // Special wall, Pu 5000 kN, Mu 3000: sigma = 5000e3/(300x4000) + 6 x 3000e6/(300 x 4000^2) = 4.167 + 3.75 = 7.917 MPa
        // > 0.2 x 30 = 6 -> special boundary element required (18.10.6.3); hu/16 = 3000/16 = 187.5 <= bw 300 -> row passes.
        val sp = engine.designWall(base.copy(wallType = WallType.SPECIAL))
        val row = sp.safetyChecks.first { it.name.startsWith("Boundary element width") }
        assertEquals(187.5, row.limit, 1e-9)
        assertTrue(row.isSafe)
        // Thin wall: bw 150 < 187.5 -> FAIL
        val thin = engine.designWall(base.copy(wallType = WallType.SPECIAL, wallThickness = 150.0))
        assertFalse(thin.safetyChecks.first { it.name.startsWith("Boundary element width") }.isSafe)
        // Ordinary wall: the special-wall limit does not apply.
        assertTrue(engine.designWall(base).safetyChecks.none { it.name.startsWith("Boundary element width") })
    }
}
