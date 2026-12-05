package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType as EngTankType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rectangular ELEVATED tank hand case: L=B=5 m, H=3.0 m, hW=2.7 m, fcu=30, fy=420.
 * Sources: ECP 203-2025 Eq 3-3 (liquid factor 1.4), Tables 4-13, 4-14/4-15, Eq 4-29;
 *          the tank design notes.
 *   Wall: t = max(H/10, 250) = 300 mm; cover 25 mm (Table 4-13, Section 3, fcu > 25)
 *     M = 9.81*2.7^3/6 = 32.18 ; Mu = 1.4*M = 45.05 kNm/m
 *     Φ12: d = 269; K = 45.05e6/(30*1000*269^2) = 0.02075; z = 262.6; betaCr = 0.83 (fy 420, 12 mm)
 *     As = 45.05e6/(0.83*(420/1.15)*262.6) = 566.0 mm2
 *     rho_min = max(4-3-2-7 هـ-١ band 0.1875% -> 562.5 ; Table 6-14 0.15% -> 450 ; 6-5-2-2-1 total 0.50% -> 0.25% per face -> 750)
 *       = 750, so 6-5-2-2-1 governs -> n = 7 -> spacing 140 -> provided 807.8
 *     horizontal: max(4-3-2-7 band 562.5, 6-5-2-2-2 0.25% total -> 375 per face, 5Φ10 = 392.7) = 562.5 -> Φ10 n = 8, spacing 120
 *     shear: Vu = 1.4*9.81*2.7^2/2 = 50.06 ; Vc = 0.16*sqrt(30/1.5)*1000*269/1000 = 192.5
 *   Base floor: tf = 5000/16 = 312.5 -> 325 ; wf = 0.325*25 + 9.81*2.7 = 34.61 kN/m2 ; alpha = 0.5 (square)
 *     M_span = 0.5*34.61*25/8 - 32.18 = 21.90 ; M_support = 32.18 -> governs ; Mu = 45.05
 *     d = 325-25-6 = 294 ; As,flex = 515.8 ; rho_min = 0.19688% -> 639.8 governs ; n = 6 -> 160 -> 706.9
 */
class ECPTankHandCheckTest {
    private val r = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_ELEVATED, floorSupportConfirmed = true)
    private fun check(res: com.civileg.app.domain.calculations.base.TankResult, name: String) = res.safetyChecks.first { it.name == name }

    @Test fun thicknessAndCover() {
        assertEquals(300.0, r.wallThickness, 1e-9)
        assertEquals(325.0, r.baseThickness, 1e-9)
        assertEquals(25.0, r.coverMm, 1e-9)
    }

    @Test fun wallVerticalSteel() {
        assertEquals(750.0, r.wallReinforcement.astRequired, 0.5)
        assertEquals(12.0, r.wallReinforcement.barDiameter, 1e-9)
        assertEquals(140.0, r.wallReinforcement.spacing, 1e-9)
        assertEquals(807.8, r.wallReinforcement.astProvided, 0.5)
    }

    @Test fun wallHorizontalSteelIsTheSourcedMinimum() {
        assertEquals(10.0, r.wallReinforcement.tiesDiameter, 1e-9)
        assertEquals(120.0, r.wallReinforcement.tiesSpacing, 1e-9)
    }

    @Test fun wallShear() {
        val shear = check(r, "Wall Shear Capacity")
        assertEquals(50.06, shear.value, 0.05)
        assertEquals(192.5, shear.limit, 0.1)
        assertTrue(shear.isSafe)
    }

    @Test fun baseFloorStripModel() {
        assertEquals(32.18, r.maxMomentBase, 0.01)   // support moment governs (span 21.90)
        assertEquals(639.8, r.baseReinforcement.astRequired, 0.5)
        assertEquals(12.0, r.baseReinforcement.barDiameter, 1e-9)
        assertEquals(160.0, r.baseReinforcement.spacing, 1e-9)
    }

    private fun elevated(h: Double = 3000.0, hw: Double = 2700.0, fy: Double = 420.0, confirmed: Boolean = true) =
        ECPTank().calculateTank(5000.0, 5000.0, h, hw, 30.0, fy, TankType.RECTANGULAR_ELEVATED, confirmed)

    @Test fun inScopeConfirmedCaseIsFullySafe() {
        assertTrue(r.isSafe)
        assertTrue(r.assessmentComplete)
        assertFalse(r.hasFailedCheck)
    }

    @Test fun supportAssumptionIsNotSilentlyAccepted() {
        val res = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_ELEVATED)
        assertFalse(res.hasFailedCheck)
        assertFalse("unconfirmed floor support must not read as fully assessed", res.assessmentComplete)
        assertTrue(check(res, "Floor Support Confirmation").notAssessed)
    }

    @Test fun untabulatedFyIsNotAssessedNotAFailure() {
        for (fy in listOf(360.0, 400.0, 500.0)) {
            val res = elevated(fy = fy)
            assertFalse("fy=$fy is not a strength failure", res.hasFailedCheck)
            assertFalse("fy=$fy must not be fully assessed", res.assessmentComplete)
            assertTrue(check(res, "Crack-Control Table Grade (fy 240/350/420)").notAssessed)
        }
        assertFalse(check(r, "Crack-Control Table Grade (fy 240/350/420)").notAssessed)
    }

    @Test fun tallWallIsNotAssessedNotAFailure() {
        val res = elevated(h = 4000.0, hw = 3700.0)
        assertFalse(res.hasFailedCheck)
        assertFalse(res.assessmentComplete)
        assertTrue(check(res, "Cantilever Wall Scope (h <= 3.0 m)").notAssessed)
    }

    @Test fun floorOnSoilIsNotAssessedNotAFailure() {
        val res = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND, true)
        assertFalse(res.hasFailedCheck)
        assertFalse(res.assessmentComplete)
        assertTrue(check(res, "Floor Model (floor on wall supports)").notAssessed)
    }

    @Test fun upliftIsInformationalNotAFailure() {
        // The 1.25 limit has no printed source: the computed ratio is shown but never passes or fails the tank.
        val res = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_UNDERGROUND, true)
        val up = check(res, "Uplift Safety Factor (informational)")
        assertTrue(up.notAssessed)
        assertTrue(up.value > 0.0)
        assertFalse(res.hasFailedCheck)
        assertFalse(res.assessmentComplete)
    }

    @Test fun actualStrengthFailureOutranksNotAssessed() {
        // Genuine supported failure: a wall far too thin for the shear it carries cannot be produced through calculateTank
        // (thickness is sized by the code), so the rule is asserted on the contract: a failed supported check wins over notAssessed rows.
        val failed = com.civileg.app.domain.calculations.base.TankSafetyCheck("Wall Shear Capacity", 60.0, 50.0, "kN/m", false)
        val gap = com.civileg.app.domain.calculations.base.TankSafetyCheck("Floor Model", 0.0, 1.0, "-", false, notAssessed = true)
        val res = r.copy(safetyChecks = listOf(failed, gap), isSafe = false)
        assertTrue(res.hasFailedCheck)
        assertFalse(res.assessmentComplete)
    }

    @Test fun floorSupportConfirmationFlowsThroughTheEngine() {
        val eng = com.civileg.app.domain.calculations.utils.CalculatorEngine(io.mockk.mockk(relaxed = true))
        val un = eng.designTank(EngTankType.RECTANGULAR_ELEVATED, capacity = 50.0, heightM = 3.0, fcu = 30.0, fy = 420.0)
        assertFalse(un.floorSupportConfirmed)
        assertTrue(un.safetyChecks.first { it.name == "Floor Support Confirmation" }.notAssessed)
        val ok = eng.designTank(EngTankType.RECTANGULAR_ELEVATED, capacity = 50.0, heightM = 3.0, fcu = 30.0, fy = 420.0, floorSupportConfirmed = true)
        assertTrue(ok.floorSupportConfirmed)
        assertFalse(ok.safetyChecks.first { it.name == "Floor Support Confirmation" }.notAssessed)
        // confirmation is ignored outside the rectangular elevated ECP case
        val g = eng.designTank(EngTankType.RECTANGULAR_GROUND, capacity = 50.0, heightM = 3.0, fcu = 30.0, fy = 420.0, floorSupportConfirmed = true)
        assertFalse(g.floorSupportConfirmed)
    }

    @Test fun circularIsNeverUnqualifiedSafe() {
        val res = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.CIRCULAR_GROUND)
        assertFalse(res.assessmentComplete)
        assertTrue(check(res, "Circular Tank Method").notAssessed)
    }

    @Test fun engineVerdictLabels() {
        val eng = com.civileg.app.domain.calculations.utils.CalculatorEngine(io.mockk.mockk(relaxed = true))
        val ground = eng.designTank(com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType.RECTANGULAR_GROUND, capacity = 50.0, heightM = 3.0, fcu = 30.0, fy = 420.0)
        assertEquals("NOT ASSESSED", ground.safetyCheck)
        assertFalse(ground.codeAcceptanceComplete)
    }

    @Test fun betaCrAndRhoMinTables() {
        val e = ECPTank()
        assertEquals(0.83, e.betaCr(12.0, 420.0), 1e-9)
        assertEquals(0.75, e.betaCr(16.0, 420.0), 1e-9)   // 16 mm takes the 18 mm row
        assertEquals(0.93, e.betaCr(12.0, 350.0), 1e-9)
        assertEquals(1.00, e.betaCr(16.0, 240.0), 1e-9)
        assertFalse(e.betaCrTabulated(400.0))
        assertEquals(0.0015, e.rhoMinSection3(150.0), 1e-12)
        assertEquals(0.001875, e.rhoMinSection3(300.0), 1e-12)
        assertEquals(0.003, e.rhoMinSection3(700.0), 1e-12)
        // Table 6-14 (printed 6-62), bending row, tension side
        assertEquals(0.0025, e.rhoMinTable614(240.0, 30.0)!!, 1e-12)
        assertEquals(0.0015, e.rhoMinTable614(420.0, 30.0)!!, 1e-12)
        assertEquals(0.0018, e.rhoMinTable614(420.0, 40.0)!!, 1e-12)
        assertEquals(0.00165, e.rhoMinTable614(420.0, 35.0)!!, 1e-12)
        assertNull("no column for 240 < fy < 350", e.rhoMinTable614(300.0, 30.0))
        // the greater governs and the decision carries every rule that bore on it
        val t300 = e.governingVerticalRatio(420.0, 30.0, 300.0)
        assertEquals(0.0025, t300.ratio, 1e-12)
        assertTrue("6-5-2-2-1 governs at t = 300: " + t300.source, t300.source.contains("6-5-2-2-1"))
        assertEquals(3, t300.candidates.size)
        val t500 = e.governingVerticalRatio(420.0, 30.0, 500.0)
        assertEquals(0.002625, t500.ratio, 1e-12)
        assertTrue("the band governs at t = 500: " + t500.source, t500.source.contains("4-3-2-7"))
        // fy 400 is inside the fy >= 350 column (its lower bound is 350), so the bending row applies
        assertEquals("fy 400 is inside the fy >= 350 column, so Table 6-14's bending row applies",
            3, e.governingVerticalRatio(400.0, 30.0, 300.0).candidates.size)
        // the true no-column case is the gap 240 < fy < 350, where Table 6-14 contributes nothing
        assertEquals("240 < fy < 350 has no Table 6-14 column, so only the band and the 6-5-2-2-1 floor bear on it",
            2, e.governingVerticalRatio(300.0, 30.0, 300.0).candidates.size)
        assertEquals(30.0, e.coverSection3(25.0), 1e-9)
    }
}
