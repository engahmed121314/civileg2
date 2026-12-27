// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.*
import org.junit.Assert.*
import org.junit.Test

/**
 * SBC 304-CR-18 flexure, 22.2 / 22.4 / 21.2.2. Hand algebra:
 *  Lw 1000, bw 200, f'c 30 -> beta1 = 0.85 - 0.05 x 2/7 = 0.835714 (Table 22.2.2.4.3); one tension bar group 1000 mm2 at x = 900, fy 400.
 *  Pu = 0: 0.85 x 30 x 200 x a = 400 x 1000 -> a = 78.431, c = 93.850; bar strain 0.0258 > 0.005 -> phi = 0.90.
 *  Mn = 400000 x (500 - 39.216) [concrete, about mid-length] + 400000 x 400 [steel in tension, lever 400] = 344.31 kN.m; phi Mn = 309.88.
 */
class SBCWallFlexureTest {
    private val engine = SBCShearWall()

    @Test fun beta1Table() {
        assertEquals(0.85, engine.sbcBeta1(28.0), 1e-12)
        assertEquals(0.835714, engine.sbcBeta1(30.0), 1e-6)
        assertEquals(0.80, engine.sbcBeta1(35.0), 1e-12)
        assertEquals(0.65, engine.sbcBeta1(55.0), 1e-12)
    }

    @Test fun phiTable() {
        assertEquals(0.65, engine.sbcPhi(0.002, 400.0), 1e-12)
        assertEquals(0.90, engine.sbcPhi(0.005, 400.0), 1e-12)
        assertEquals(0.775, engine.sbcPhi(0.0035, 400.0), 1e-12)   // 0.65 + 0.25 x 0.0015/0.003
    }

    @Test fun tensionControlledBar() {
        val layers = listOf(Pair(900.0, 1000.0))
        val (p, m, phi) = engine.sbcDesignPoint(1000.0, 200.0, 30.0, 400.0, layers, 93.850)
        assertEquals(0.0, p, 0.5)
        assertEquals(309.88, m, 0.5)
        assertEquals(0.90, phi, 1e-12)
    }

    @Test fun wallRowPassesAndFails() {
        val base = ShearWallInput(WallType.ORDINARY, 4000.0, 300.0, 3000.0, 10, 5000.0, 800.0, 3000.0, 30.0, 400.0, 250.0, 25.0)
        val ok = engine.designWall(base)
        assertTrue(ok.safetyChecks.first { it.name.startsWith("Flexure") }.isSafe)
        assertTrue(ok.safetyChecks.first { it.name.startsWith("Axial") }.isSafe)
        val bad = engine.designWall(base.copy(bendingMoment = 1.0e6))
        assertFalse(bad.safetyChecks.first { it.name.startsWith("Flexure") }.isSafe)
        assertEquals(ShearWallVerdict.FAIL, bad.verdict)
    }

    @Test fun specialWallFlexureAndBoundaryUnassessed() {
        // sigma = 5000e3/(300 x 4000) + 6 x 3000e6/(300 x 4000^2) = 4.1667 + 3.75 = 7.917 MPa > 0.2 x 30 = 6 -> required
        val r = engine.designWall(ShearWallInput(WallType.SPECIAL, 4000.0, 300.0, 3000.0, 10, 5000.0, 800.0, 3000.0, 30.0, 400.0, 250.0, 25.0))
        // none {} is true of an empty list: the wall must have produced its checks before its silence about a
        // flexure row means anything. The two unassessed assertions below are the wall's own statement that flexure
        // did not run, so a silent engine would satisfy them only by emitting nothing at all.
        assertTrue("the wall must emit its own rows: ${r.safetyChecks.map { it.name }}", r.safetyChecks.isNotEmpty())
        assertTrue(r.safetyChecks.none { it.name.startsWith("Flexure") })
        assertTrue(r.unassessed.any { it.startsWith("Flexure and axial") })
        // The requirement is a finding, not a gap: since 18.10.6.3 and 18.10.6.4(a) were read from the print, the page
        // designs the zone and reports it, so it states the requirement in its notes and states only what the print
        // leaves open in unassessed. Asserting an unassessed "required by 18.10.6.3" line here would pin the page to
        // the state where it designed nothing.
        assertEquals(BoundaryElementType.SPECIAL, r.boundaryElementType)
        assertTrue("the zone is reported", r.boundaryElementLength.isFinite())
        assertTrue(
            "the requirement and the zone are in the notes",
            r.codeNotes.any { it.startsWith("Boundary element (18.10.6.4(a))") }
        )
        assertTrue(
            "and the gaps the print leaves are stated",
            r.unassessed.any { it.startsWith("Boundary element longitudinal steel (18.10.6.4)") }
        )
        assertNull(r.boundaryElementReinforcement)
    }

    @Test fun noSlendernessOrCouplingRows() {
        val r = engine.designWall(ShearWallInput(WallType.ORDINARY, 4000.0, 300.0, 3000.0, 10, 5000.0, 800.0, 3000.0, 30.0, 400.0, 250.0, 25.0))
        // The whole test is one absence, and an engine that emitted no rows would satisfy it: the ordinary wall
        // carries its own rows (flexure, shear, minimum steel), so say it produced them before reading the absence.
        assertTrue("the wall must emit its own rows: ${r.safetyChecks.map { it.name }}", r.safetyChecks.isNotEmpty())
        assertTrue(r.safetyChecks.none { it.name.startsWith("Slenderness") || it.name.startsWith("Coupling") })
    }
}
