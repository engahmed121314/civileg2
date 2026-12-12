package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType as EngTankType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rectangular tank hand case: L=B=5 m, H=3.0 m, hW=2.7 m, fcu=30, fy=420.
 * The location is not an input to the numbers: ground, underground and the retired elevated type all run the same
 * rectangular model, which is why this case is pinned once, on the ground type the page now offers by default.
 * Sources: ECP 203-2025 Eq 3-3 (liquid factor 1.4), Tables 4-13, 4-14/4-15, Eq 4-29;
 *          the tank design notes.
 *   Wall: t = max(H/10, 250) = 300 mm; cover 35 mm (Table 2-21 water contact, above Table 4-13 Section 3 = 25)
 *     M = 9.81*2.7^3/6 = 32.18 ; Mu = 1.4*M = 45.05 kNm/m
 *     Φ12: d = 259; K = 45.05e6/(30*1000*259^2) = 0.02239; z = 252.3; betaCr = 0.83 (fy 420, 12 mm)
 *     As,flex = 45.05e6/(0.83*(420/1.15)*252.3) = 589.0 mm2 ; face minimum = max(0.1875% band (4-3-2-7),
 *       Table 6-14 tension face 0.18%, half of the Table 6-14 0.40% two-face total = 0.20%) = 0.20% -> 600 governs
 *     n = 6 -> spacing 160 -> provided 706.9
 *     horizontal: max(562.5, 5Φ10 = 392.7) = 562.5 -> Φ10 n = 8, spacing 120 (cap min(15x12, 200) = 180);
 *       both faces 0.436% of b·t against the clause 6-5-2-2 total floor of 0.25%
 *     shear: Vu = 1.4*9.81*2.7^2/2 = 50.06 ; Vc = 0.16*sqrt(30/1.5)*1000*259/1000 = 185.3
 *   Base floor: tf = 5000/16 = 312.5 -> 325 ; wf = 0.325*25 + 9.81*2.7 = 34.61 kN/m2 ; alpha = 0.5 (square)
 *     M_span = 0.5*34.61*25/8 - 32.18 = 21.90 ; M_support = 32.18 -> governs ; Mu = 45.05
 *     d = 325-35-6 = 284 ; As,flex = 534.7 ; rho_min = 0.19688% -> 639.8 governs ; n = 6 -> 160 -> 706.9
 */
class ECPTankHandCheckTest {
    // The ECP tank needs both cover conditions. A water tank is class 3 of Table 4-11 by the print's own item, and a full
    // tank sits in the near-continuous wetting row of Table 2-21, so this is the case every hand check below was run on.
    private val ECP_TEST_COVER = com.civileg.app.domain.calculations.base.TankCoverInputs(
        com.civileg.app.domain.calculations.base.TankExposureClass.THREE,
        com.civileg.app.domain.calculations.base.TankEnvironment.NEAR_CONTINUOUS_WETTING
    )
    private val r = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND, ECP_TEST_COVER)
    private fun check(res: com.civileg.app.domain.calculations.base.TankResult, name: String) = res.safetyChecks.first { it.name == name }


    @Test fun thicknessAndCover() {
        assertEquals(300.0, r.wallThickness, 1e-9)
        assertEquals(325.0, r.baseThickness, 1e-9)
        assertEquals(35.0, r.coverMm, 1e-9)
    }

    @Test fun wallVerticalSteel() {
        // The flexural area is 589.0; the Table 6-14 floor (0.20% of b·t on the face) is 600 and governs the selection.
        assertEquals(600.0, r.wallReinforcement.astRequired, 0.5)
        assertEquals(12.0, r.wallReinforcement.barDiameter, 1e-9)
        assertEquals(160.0, r.wallReinforcement.spacing, 1e-9)
        assertEquals(706.9, r.wallReinforcement.astProvided, 0.5)
    }

    @Test fun wallVerticalMinimumsCarryTable614() {
        val face = check(r, "Wall Reinforcement Ratio")
        assertEquals(0.20, face.limit, 1e-9)              // half of the Table 6-14 two-face total governs the face
        assertEquals(0.2356, face.value, 5e-4)            // 706.9 / (1000 * 300)
        assertTrue(face.isSafe)
        val both = check(r, "Wall Vertical Steel, Both Faces")
        assertEquals(0.40, both.limit, 1e-9)              // Table 6-14 bending row footnote
        assertEquals(0.4713, both.value, 1e-3)
        assertTrue(both.isSafe)
    }

    /** Same wall, shallower water: the flexural area falls to ~315 and the Table 6-14 face minimum decides the bars. */
    @Test fun wallVerticalMinimumGovernsAtLowMoment() {
        val low = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2200.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND, ECP_TEST_COVER)
        assertEquals(600.0, low.wallReinforcement.astRequired, 0.5)
        assertEquals(12.0, low.wallReinforcement.barDiameter, 1e-9)
        assertEquals(160.0, low.wallReinforcement.spacing, 1e-9)
        assertEquals(706.9, low.wallReinforcement.astProvided, 0.5)
        val both = low.safetyChecks.first { it.name == "Wall Vertical Steel, Both Faces" }
        assertTrue(both.isSafe)
        assertEquals(0.4713, both.value, 1e-3)
    }

    @Test fun wallHorizontalSteelIsTheSourcedMinimum() {
        assertEquals(10.0, r.wallReinforcement.tiesDiameter, 1e-9)
        assertEquals(120.0, r.wallReinforcement.tiesSpacing, 1e-9)
    }

    @Test fun wallHorizontalClause6522() {
        // Total of the two faces: 2 x 654.5 / (1000 x 300) = 0.436% against the clause 6-5-2-2 floor of 0.25%.
        val both = check(r, "Wall Horizontal Steel, Both Faces")
        assertEquals(0.25, both.limit, 1e-9)
        assertEquals(0.4363, both.value, 5e-4)
        assertTrue(both.isSafe)
        // Spacing ceiling is 15 x the 12 mm vertical bar = 180 mm, below the clause's 200 mm; the chosen 120 mm passes.
        val sp = check(r, "Wall Horizontal Spacing")
        assertEquals(180.0, sp.limit, 1e-9)
        assertEquals(120.0, sp.value, 1e-9)
        assertTrue(sp.isSafe)
    }

    @Test fun wallShear() {
        val shear = check(r, "Wall Shear Capacity")
        assertEquals(50.06, shear.value, 0.05)
        assertEquals(185.3, shear.limit, 0.1)
        assertTrue(shear.isSafe)
    }

    @Test fun baseFloorStripModel() {
        assertEquals(32.18, r.maxMomentBase, 0.01)   // support moment governs (span 21.90)
        assertEquals(639.8, r.baseReinforcement.astRequired, 0.5)
        assertEquals(12.0, r.baseReinforcement.barDiameter, 1e-9)
        assertEquals(160.0, r.baseReinforcement.spacing, 1e-9)
    }

    private fun tank(h: Double = 3000.0, hw: Double = 2700.0, fy: Double = 420.0) =
        ECPTank().calculateTank(5000.0, 5000.0, h, hw, 30.0, fy, TankType.RECTANGULAR_GROUND, ECP_TEST_COVER)

    @Test fun groundCaseHasNoFailedCheckButIsNotFullyAssessed() {
        // The base model (a floor slab carried on the four wall lines) has no sourced counterpart for a base bearing on
        // soil, so the tank carries a declined row and the page prints no verdict. Nothing failed.
        assertTrue(r.isSafe)
        assertFalse(r.hasFailedCheck)
        assertFalse(r.assessmentComplete)
        assertTrue(check(r, "Base Model (floor on wall supports)").notAssessed)
    }

    @Test fun theElevatedRowsAreGoneWithTheElevatedCase() {
        val res = tank()
        assertTrue(
            "no floor-model or floor-support row may remain: " + res.safetyChecks.map { it.name },
            res.safetyChecks.none { it.name.startsWith("Floor Model") || it.name == "Floor Support Confirmation" }
        )
    }

    @Test fun untabulatedFyIsNotAssessedNotAFailure() {
        for (fy in listOf(360.0, 400.0, 500.0)) {
            val res = tank(fy = fy)
            assertFalse("fy=$fy is not a strength failure", res.hasFailedCheck)
            assertFalse("fy=$fy must not be fully assessed", res.assessmentComplete)
            assertTrue(check(res, "Crack-Control Table Grade (fy 240/350/420)").notAssessed)
        }
        assertFalse(check(r, "Crack-Control Table Grade (fy 240/350/420)").notAssessed)
    }

    @Test fun tallWallIsNotAssessedNotAFailure() {
        val res = tank(h = 4000.0, hw = 3700.0)
        assertFalse(res.hasFailedCheck)
        assertFalse(res.assessmentComplete)
        assertTrue(check(res, "Cantilever Wall Scope (h <= 3.0 m)").notAssessed)
    }

    @Test fun baseOnSoilIsNotAssessedNotAFailure() {
        val res = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND, ECP_TEST_COVER)
        assertFalse(res.hasFailedCheck)
        assertFalse(res.assessmentComplete)
        assertTrue(check(res, "Base Model (floor on wall supports)").notAssessed)
    }

    @Test fun upliftIsInformationalNotAFailure() {
        // The 1.25 limit has no printed source: the computed ratio is shown but never passes or fails the tank.
        val res = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_UNDERGROUND, ECP_TEST_COVER)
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
        val gap = com.civileg.app.domain.calculations.base.TankSafetyCheck("Base Model", 0.0, 1.0, "-", false, notAssessed = true)
        val res = r.copy(safetyChecks = listOf(failed, gap), isSafe = false)
        assertTrue(res.hasFailedCheck)
        assertFalse(res.assessmentComplete)
    }

    @Test fun theEngineCarriesNoFloorSupportConfirmation() {
        val eng = com.civileg.app.domain.calculations.utils.CalculatorEngine(io.mockk.mockk(relaxed = true))
        for (type in listOf(EngTankType.RECTANGULAR_GROUND, EngTankType.UNDERGROUND)) {
            val res = eng.designTank(type, capacity = 50.0, heightM = 3.0, fcu = 30.0, fy = 420.0, coverInputs = ECP_TEST_COVER)
            assertTrue(
                "no confirmation row may remain for " + type + ": " + res.safetyChecks.map { it.name },
                res.safetyChecks.none { it.name == "Floor Support Confirmation" }
            )
        }
    }

    /** Circular 6 m x 4 m, hW 3.5, fcu 35, fy 400: t = 350, vertical and hoop both 10 mm bars, hoop 10 mm @ 100. */
    @Test fun circularHoopCarriesClause6522() {
        val c = ECPTank().calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED, ECP_TEST_COVER)
        val hoop = c.safetyChecks.first { it.name == "Wall Hoop Steel, Two Layers" }
        assertEquals(0.25, hoop.limit, 1e-9)                 // fy 400 is the fy >= 350 column of clause 6-5-2-2
        assertEquals(0.4488, hoop.value, 1e-3)               // 2 x 785.4 / (1000 x 350)
        assertTrue(hoop.isSafe)
        val dia = c.safetyChecks.first { it.name == "Wall Hoop Bar Diameter" }
        assertEquals(8.0, dia.limit, 1e-9)                   // 0.25 x the 10 mm vertical bar sits below the 8 mm floor
        assertEquals(10.0, dia.value, 1e-9)
        assertTrue(dia.isSafe)
        val sp = c.safetyChecks.first { it.name == "Wall Hoop Spacing" }
        assertEquals(150.0, sp.limit, 1e-9)                  // 15 x the 10 mm vertical bar, below the 200 mm ceiling
        assertEquals(100.0, sp.value, 1e-9)
        assertTrue(sp.isSafe)
    }

    /**
     * The hoop line reaches the list the sheet's notes block and the report's design notes print. It used to be written
     * to the wall result's codeNotes, which TankResult has no field for, so nothing printed it.
     */
    @Test fun circularHoopLineIsOnTheClauseLinesTheSheetPrints() {
        val c = ECPTank().calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED, ECP_TEST_COVER)
        val line = c.codeRefs.firstOrNull { it.contains("WALL HOOP BARS") }
        assertNotNull("no hoop line on codeRefs, which is the list the sheet and the report print", line)
        val l = line!!
        assertTrue(l, l.contains("BOTH LAYERS 0.449% OF b.t"))      // 2 x 785.4 / (1000 x 350)
        assertTrue(l, l.contains("NOT LESS THAN 0.25%"))               // fy 400 is the fy >= 350 column
        assertTrue(l, l.contains("DIAMETER NOT LESS THAN 8 mm"))       // 0.25 x the 10 mm vertical bar
        assertTrue(l, l.contains("SPACING NOT MORE THAN 150 mm"))      // 15 x the 10 mm vertical bar
        assertTrue(c.wallReinforcement.codeNotes.none { it.contains("WALL HOOP BARS") })
    }

    /**
     * Table 6-14's bending row read with the clause's own rule for the gap: 0.25% for mild steel, 0.15% at fcu 30 and
     * 0.18% at fcu 40 for high-strength steel, and the linear relation between the two grades in between.
     */
    @Test fun table614TensionFaceFollowsThePrintAcrossBothGrades() {
        val e = ECPTank()
        assertEquals(0.0025, e.table614TensionFace(240.0, 30.0), 1e-12)   // mild steel: the 0.25% row, whatever the grade
        assertEquals(0.0025, e.table614TensionFace(240.0, 45.0), 1e-12)
        assertEquals(0.0015, e.table614TensionFace(400.0, 30.0), 1e-12)   // high-strength, fcu <= 30
        assertEquals(0.0018, e.table614TensionFace(400.0, 40.0), 1e-12)   // high-strength, fcu >= 40
        assertEquals(0.00165, e.table614TensionFace(400.0, 35.0), 1e-12)  // halfway between the two grades
        assertEquals(0.00156, e.table614TensionFace(400.0, 32.0), 1e-12)  // a fifth of the way
    }

    /** Between the two tabulated grades the sheet names the ratio the linear relation produced, not just the two ends. */
    @Test fun theSheetNamesTheInterpolatedVerticalRatioBetweenTheGrades() {
        val between = ECPTank().calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED, ECP_TEST_COVER)
        // Discriminated by the interpolation sentence, not by a shared prefix: another clause line beginning "WALL
        // VERTICAL" must not be able to satisfy or defeat this test.
        val line = between.codeRefs.firstOrNull { it.contains("TAKES THE RATIO BETWEEN THEM") }
        assertNotNull("no vertical-minimum line on the sheet at fcu 35", line)
        assertTrue(line!!, line.contains("LINEAR RELATION"))
        assertTrue(line, line.contains("0.165%"))
        val atThirty = ECPTank().calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 30.0, 400.0, TankType.CIRCULAR_ELEVATED, ECP_TEST_COVER)
        assertTrue(atThirty.codeRefs.none { it.contains("TAKES THE RATIO BETWEEN THEM") })
    }

    /** Ac,req as this app reads it: b x d_req at Table 4-1's kMax, so the 0.50% floor is 0.005 x that area. */
    @Test fun verticalFloorFollowsAcReqFromTable41KMax() {
        val e = ECPTank()
        // Mu 100 kN.m/m, fcu 35, fy 400: kMax = 0.189 / 1.5 = 0.126, d_req = sqrt(100e6 / (0.126 x 35 x 1000)) = 150.6 mm
        assertEquals(753.0, e.verticalFloorAcReq(1000.0, 100e6, 35.0, 400.0), 0.5)
        assertEquals(14000.0, e.verticalCapGross(1000.0, 350.0), 1e-9)   // 4% of b.t at t = 350
    }

    /** The four limits 6-5-2-2-1 puts on the vertical steel are rows on the page, and the hand case passes all four. */
    @Test fun theFourVerticalClauseLimitsAreRowsAndPassOnTheHandCase() {
        val c = ECPTank().calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED, ECP_TEST_COVER)
        val floor = c.safetyChecks.first { it.name == "Wall Vertical Steel, Both Faces vs 0.50% of Ac,req" }
        assertEquals(471.8, floor.limit, 1.0)      // 0.005 x 1000 x d_req, d_req = sqrt(39.26e6 / (0.126 x 35 x 1000))
        assertEquals(1570.8, floor.value, 1.0)     // 2 x 785.4 provided, ten 10 mm bars a metre on each face
        assertTrue(floor.isSafe)
        assertTrue(c.safetyChecks.first { it.name == "Wall Vertical Steel, Both Faces vs 4% of b.t" }.isSafe)
        assertTrue(c.safetyChecks.first { it.name == "Wall Vertical Bar Diameter" }.isSafe)
        assertTrue(c.safetyChecks.first { it.name == "Wall Vertical Spacing" }.isSafe)
        // The floor does not govern on this case: the 0.40% two-face rule and the 4-3-2-7 band are both above it.
        assertTrue(floor.value > floor.limit)
    }

    @Test fun circularIsNeverUnqualifiedSafe() {
        val res = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.CIRCULAR_GROUND, ECP_TEST_COVER)
        assertFalse(res.assessmentComplete)
        assertTrue(check(res, "Circular Tank Method").notAssessed)
    }

    @Test fun engineVerdictLabels() {
        val eng = com.civileg.app.domain.calculations.utils.CalculatorEngine(io.mockk.mockk(relaxed = true))
        val ground = eng.designTank(com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType.RECTANGULAR_GROUND, capacity = 50.0, heightM = 3.0, fcu = 30.0, fy = 420.0, coverInputs = ECP_TEST_COVER)
        assertEquals("NOT ASSESSED", ground.safetyCheck)
        assertFalse(ground.codeAcceptanceComplete)
    }

    @Test fun betaCrAndRhoMinTables() {
        val e = ECPTank()
        assertEquals(0.83, e.betaCr(12.0, 420.0), 1e-9)
        assertEquals(0.75, e.betaCr(16.0, 420.0), 1e-9)   // 16 mm takes the 18 mm row
        assertEquals(0.93, e.betaCr(12.0, 350.0), 1e-9)
        assertEquals(1.00, e.betaCr(16.0, 240.0), 1e-9)
        // The largest tabulated row still answers for a bar that fits it; above it there is no row and the call refuses
        // instead of returning the last row's beta.
        assertEquals(0.50, e.betaCr(32.0, 420.0), 1e-9)
        assertEquals(0.69, e.betaCr(32.0, 240.0), 1e-9)
        for ((dia, grade) in listOf(36.0 to 420.0, 40.0 to 240.0)) {
            var refused = false
            try {
                e.betaCr(dia, grade)
            } catch (ex: IllegalArgumentException) {
                refused = true
            }
            assertTrue("betaCr($dia, $grade) must refuse a bar above the largest row", refused)
        }
        assertFalse(e.betaCrTabulated(400.0))
        assertEquals(0.0015, e.rhoMinSection3(150.0), 1e-12)
        assertEquals(0.001875, e.rhoMinSection3(300.0), 1e-12)
        assertEquals(0.003, e.rhoMinSection3(700.0), 1e-12)
        assertEquals(30.0, e.coverSection3(25.0), 1e-9)
    }

    @Test fun rhoMinSection3IsThePrintedCurve() {
        // Clause 4-3-2-7 item هـ-1 prints the curve with both of its ends and states that the relation between them is
        // linear, per face of the section and per direction of steel: 0.15% up to 200 mm, 0.30% from 600 mm, a straight
        // line between. The expected numbers below are the printed percentages, not this function's expression - a test
        // that recomputes the formula only proves the formula equals itself. The cases above pin the flat sides far from
        // the ends; these pin the two ends of the ramp and its middle, which is where an off-by-one, a clamp or a
        // reversed slope would hide.
        val e = ECPTank()
        assertEquals("200 mm is the bottom of the ramp: 0.15%", 0.0015, e.rhoMinSection3(200.0), 1e-12)
        assertEquals("600 mm is the top of the ramp: 0.30%", 0.0030, e.rhoMinSection3(600.0), 1e-12)
        assertEquals("halfway up the ramp, 400 mm: 0.225%", 0.00225, e.rhoMinSection3(400.0), 1e-12)
        assertTrue(
            "the ramp rises with thickness, and 400 mm sits between the two ends",
            e.rhoMinSection3(200.0) < e.rhoMinSection3(400.0) &&
                e.rhoMinSection3(400.0) < e.rhoMinSection3(600.0)
        )
    }

    @Test fun baseBottomMinimumIsItem2s015AtEveryThickness() {
        // Clause 4-3-2-7 item هـ-2 gives the bottom face of a base cast on the ground 0.15 per cent of b.t at every
        // thickness, while item هـ-1's ramp gives the face that carries the support moment its thickness-dependent
        // minimum. Two rules, not one. The dashed 0.25 per cent line the same chart draws is for the top steel of a slab
        // on the ground, so it does not govern this bottom face; the top face is a separate question and is answered
        // where that face is designed.
        val e = ECPTank()
        assertEquals("0.15% of b.t, the same at every thickness", 0.0015, ECPTank.BASE_BOTTOM_RHO_MIN, 1e-12)

        // A base deep enough that the ramp would read 0.30% still takes 0.15% on its bottom face.
        val deep = e.calculateTank(10000.0, 10000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND, ECP_TEST_COVER)
        val note = deep.baseReinforcement.codeNotes.firstOrNull { it.startsWith("Base minimum steel:") }
        assertNotNull("the base must say which face governs and at what ratio", note)
        assertTrue(
            "at 625 mm the bottom face still reads item هـ-2's 0.15%, not the ramp's 0.30%: $note",
            note!!.contains("bottom face") && note.contains("item 2") && note.contains("0.15%")
        )
        assertFalse("the ramp's value must not reach the bottom face: $note", note.contains("0.300%"))
    }
}
