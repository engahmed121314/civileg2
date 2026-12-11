package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType as EngTankType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
 *       Table 6-14 tension face 0.15% for fcu 30, half of the 0.40% the bending row's footnote requires of the two faces = 0.20%) = 0.20% -> 600 governs
 *     n = 6 -> spacing 160 -> provided 706.9
 *     horizontal: max(562.5, 5Φ10 = 392.7) = 562.5 -> Φ10 n = 8, spacing 120 (cap min(15x12, 200) = 180);
 *       both faces 0.436% of b·t against the clause 6-5-2-2 total floor of 0.25%
 *     shear: Vu = 1.4*9.81*2.7^2/2 = 50.06 ; Vc = 0.16*sqrt(30/1.5)*1000*259/1000 = 185.3
 *   Base floor: tf = 5000/16 = 312.5 -> 325 ; wf = 0.325*25 + 9.81*2.7 = 34.61 kN/m2 ; alpha = 0.5 (square)
 *     M_span = 0.5*34.61*25/8 - 32.18 = 21.90 ; M_support = 32.18 -> governs ; Mu = 45.05
 *     d = 325-35-6 = 284 ; As,flex = 534.7 ; rho_min = 0.19688% -> 639.8 governs ; n = 6 -> 160 -> 706.9
 */
class ECPTankHandCheckTest {
    private val r = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
    private fun check(res: com.civileg.app.domain.calculations.base.TankResult, name: String) = res.safetyChecks.first { it.name == name }

    @Test fun thicknessAndCover() {
        assertEquals(300.0, r.wallThickness, 1e-9)
        assertEquals(325.0, r.baseThickness, 1e-9)
        assertEquals(35.0, r.coverMm, 1e-9)
    }

    @Test fun theCoverOnTheSheetSaysWhatItRestsOn() {
        // The sheet prints a cover number, so it says where that number comes from and which face it was read for: a
        // number that is the greater of two printed statements and does not say so cannot be told from a guess. The
        // Arabic twin of this paragraph was dropped from the recommendations when this line went in: the page shows the
        // notes group as well, so keeping both printed the same statement on the face twice. The second assertion is
        // here so a later lane reads the deletion as a decision and not as something lost.
        assertTrue("the cover reading is on the sheet: " + r.codeRefs,
            r.codeRefs.any { it.startsWith("COVER:") && it.contains("CONSERVATIVE DECISION") && it.contains("25 mm") })
        // An absence guard over an empty list is true of nothing: the engine must first be shown to have written
        // recommendations at all, so an engine that emitted none fails here instead of passing quietly.
        assertTrue("the engine must write its recommendations: " + r.recommendations, r.recommendations.isNotEmpty())
        assertTrue("and no second copy of it in the recommendations: " + r.recommendations,
            r.recommendations.none { it.startsWith("الغطاء") })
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

    @Test fun table614BendingRowColumnsSitUnderTheirOwnHeaders() {
        // Read off the print at 15x, header above its own value. The columns run right to left: fy = 240, then fy >= 350
        // with fcu <= 30, then fy >= 350 with fcu >= 40. Bending row, left to right: 0.18 / 0.15 / 0.25. So stronger
        // concrete asks for MORE tension-face steel, not less, and the two fy >= 350 columns are not interchangeable.
        val e = ECPTank()
        assertEquals("fy >= 350, fcu >= 40", 0.0018, e.table614TensionFace(420.0, 40.0), 1e-12)
        assertEquals("fy >= 350, fcu >= 40, well above the boundary", 0.0018, e.table614TensionFace(350.0, 45.0), 1e-12)
        assertEquals("fy >= 350, fcu <= 30", 0.0015, e.table614TensionFace(420.0, 30.0), 1e-12)
        assertEquals("fy = 240, the mild column", 0.0025, e.table614TensionFace(240.0, 30.0), 1e-12)
        // The clause does not step between its bounds: 30 < fcu < 40 takes the printed linear relation, so a 35 MPa mix
        // sits at 0.165 per cent, not at the 0.15 bound the code used to apply to every mix below 40.
        assertEquals("fcu 35, halfway along the printed relation", 0.00165, e.table614TensionFace(420.0, 35.0), 1e-12)
        assertEquals("fcu 32.5, a quarter along", 0.001575, e.table614TensionFace(420.0, 32.5), 1e-12)
        // The relation joins the two fy >= 350 columns only. At fy 240 the bending row is a flat 0.25 % whatever the mix,
        // so a mild-steel wall at fcu 35 takes 0.25 and not the 0.165 the relation would give if it were applied by fcu
        // alone - which would have replaced one under-reinforcement with another.
        assertEquals("fy = 240, fcu 35: the mild column has no fcu dependence", 0.0025, e.table614TensionFace(240.0, 35.0), 1e-12)
        assertEquals("fy = 240, fcu 39: still the mild column", 0.0025, e.table614TensionFace(240.0, 39.0), 1e-12)
        // The face minimum is the largest of the three terms, and half of the two-face total is 0.20% - above both
        // tension-face values, which is why the swap could sit in the code without moving a number.
        assertEquals(0.20, e.rhoMinWallVerticalFace(300.0, 420.0, 30.0) * 100, 1e-9)
        assertEquals(0.20, e.rhoMinWallVerticalFace(300.0, 420.0, 45.0) * 100, 1e-9)
        assertEquals("the mild column does govern", 0.25, e.rhoMinWallVerticalFace(300.0, 240.0, 30.0) * 100, 1e-9)
    }

    /** Same wall, shallower water: the flexural area falls to ~315 and the Table 6-14 face minimum decides the bars. */
    @Test fun wallVerticalMinimumGovernsAtLowMoment() {
        val low = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2200.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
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
        ECPTank().calculateTank(5000.0, 5000.0, h, hw, 30.0, fy, TankType.RECTANGULAR_GROUND)

    @Test fun groundCaseHasNoFailedCheckButIsNotFullyAssessed() {
        // The base bears on soil and this fixture supplies no allowable bearing, so the bearing pressure is not checked:
        // the row says it was not assessed, the page prints no verdict, and nothing failed.
        assertTrue(r.isSafe)
        assertFalse(r.hasFailedCheck)
        assertFalse(r.assessmentComplete)
        assertTrue(check(r, "Base Bearing (no allowable bearing supplied)").notAssessed)
    }

    @Test fun theElevatedRowsAreGoneWithTheElevatedCase() {
        val res = tank()
        assertTrue(
            "the engine must emit its check rows, or the absence below proves nothing: " + res.safetyChecks.map { it.name },
            res.safetyChecks.size >= 6
        )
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

    @Test fun baseOnSoilCarriesTheBearingCheckAndStatesItsModel() {
        // The base bears on soil, so it is judged: the bearing pressure against the user's allowable, and the model
        // stated in words on the sheet. The row that said the app does not judge the base at all is gone.
        val res = ECPTank().calculateTank(
            5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND,
            com.civileg.app.domain.calculations.base.TankSiteInputs(allowableBearingKpa = 150.0)
        )
        assertTrue("the engine must emit its check rows: " + res.safetyChecks.map { it.name },
            res.safetyChecks.size >= 6)
        assertTrue("no row may still claim the base is not assessed: " + res.safetyChecks.map { it.name },
            res.safetyChecks.none { it.name == "Base Model (floor on wall supports)" })
        val bearing = check(res, "Base Bearing Pressure")
        assertFalse("the bearing check is a real check against the user's value", bearing.notAssessed)
        assertEquals(150.0, bearing.limit, 1e-9)
        assertTrue("the model is stated on the sheet: " + res.codeRefs,
            res.codeRefs.any { it.contains("BASE MODEL") && it.contains("NOT A CODE RULE") })
    }

    @Test fun aGroundTankWithNoAllowableBearingWritesNoBearingRow() {
        // No site value, no bearing capacity in its place: the engine writes no bearing row, marks the check not
        // assessed and states the absence. The page refuses the run before it gets here; this holds the engine to the
        // same rule for a result reached another way, such as a restored record.
        val res = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        assertTrue("the engine must emit its check rows: " + res.safetyChecks.map { it.name },
            res.safetyChecks.size >= 6)
        assertTrue(res.safetyChecks.none { it.name == "Base Bearing Pressure" })
        assertTrue("the absence is stated: " + res.codeRefs,
            res.codeRefs.any { it.contains("NO ALLOWABLE SOIL BEARING WAS SUPPLIED") })
    }

    @Test fun upliftIsInformationalAndTakesTheGroundwaterLevelTheUserGave() {
        // The 1.25 limit has no printed source, so the computed ratio never passes or fails the tank. The level it is
        // computed from is the user's, not the ground surface the engine used to assume.
        val shallow = ECPTank().calculateTank(
            5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_UNDERGROUND,
            com.civileg.app.domain.calculations.base.TankSiteInputs(allowableBearingKpa = 150.0, groundwaterLevelM = 0.5)
        )
        val deep = ECPTank().calculateTank(
            5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_UNDERGROUND,
            com.civileg.app.domain.calculations.base.TankSiteInputs(allowableBearingKpa = 150.0, groundwaterLevelM = 2.0)
        )
        val upShallow = check(shallow, "Uplift Safety Factor (informational)")
        val upDeep = check(deep, "Uplift Safety Factor (informational)")
        assertTrue(upShallow.notAssessed)
        assertTrue(upShallow.value > 0.0)
        assertTrue("a water table nearer the surface gives more uplift and a lower ratio", upShallow.value < upDeep.value)
        assertFalse(shallow.hasFailedCheck)
    }

    @Test fun upliftWithNoGroundwaterLevelIsNotComputed() {
        val res = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_UNDERGROUND)
        assertTrue("the engine must emit its check rows: " + res.safetyChecks.map { it.name },
            res.safetyChecks.size >= 6)
        assertTrue(res.safetyChecks.none { it.name.startsWith("Uplift") })
        assertTrue("the absence is stated: " + res.codeRefs,
            res.codeRefs.any { it.contains("NO GROUNDWATER LEVEL WAS SUPPLIED") })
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
            val res = eng.designTank(
                type, capacity = 50.0, heightM = 3.0, freeboardMm = 300.0, fcu = 30.0, fy = 420.0,
                allowableBearingKpa = 150.0, groundwaterLevelM = 1.5
            )
            assertTrue(
                "the engine must emit its check rows for " + type + ": " + res.safetyChecks.map { it.name },
                res.safetyChecks.size >= 6
            )
            assertTrue(
                "no confirmation row may remain for " + type + ": " + res.safetyChecks.map { it.name },
                res.safetyChecks.none { it.name == "Floor Support Confirmation" }
            )
        }
    }

    /** Circular 6 m x 4 m, hW 3.5, fcu 35, fy 400: t = 350, vertical and hoop both 10 mm bars, hoop 10 mm @ 100. */
    @Test fun circularHoopCarriesClause6522() {
        val c = ECPTank().calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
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

    /** The 6-5-2-2 total is a floor on the required hoop area, not only a row reported beside it. */
    @Test fun circularHoopMinimumIsTheClauseTotal() {
        val e = ECPTank()
        assertEquals(0.30, e.horizontalTotalMin(240.0) * 100, 1e-12)
        assertEquals(0.25, e.horizontalTotalMin(420.0) * 100, 1e-12)
        // Same tank as the row above: b·t = 1000 x 350, and clause 6-5-2-2 asks 0.25 per cent of it at fy >= 350 as one
        // total for the wall, not a value per face. The ring tension asks for more here, so the floor is pinned where it
        // is a floor: the required total never falls below the clause total.
        val c = ECPTank().calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        val floorTotal = 0.0025 * 1000.0 * 350.0
        assertTrue(
            "required hoop total ${c.wallReinforcement.astRequired} is below the clause total $floorTotal",
            c.wallReinforcement.astRequired >= floorTotal - 1e-9
        )
        // Both statements are on codeRefs now, which is the one notes channel the sheet and the report print. The
        // Arabic twin went with the deleted list: codeRefs is English, and the sheet and the report are English-only.
        assertTrue(
            "the hoop floor must name the clause total as its source: ${c.codeRefs}",
            c.codeRefs.any { it.contains("NO SEPARATE HOOP MINIMUM") }
        )
    }

    @Test fun circularIsNeverUnqualifiedSafe() {
        val res = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.CIRCULAR_GROUND)
        assertFalse(res.assessmentComplete)
        assertTrue(check(res, "Circular Tank Method").notAssessed)
    }

    @Test fun engineVerdictLabels() {
        val eng = com.civileg.app.domain.calculations.utils.CalculatorEngine(io.mockk.mockk(relaxed = true))
        // A ground tank is now assessed: the base carries a bearing check against the user's value, and the model is
        // stated on the sheet. Whether it passes is the numbers' business; what it may no longer do is read NOT ASSESSED
        // on account of a base nobody judged.
        val ground = eng.designTank(
            com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType.RECTANGULAR_GROUND,
            capacity = 50.0, heightM = 3.0, freeboardMm = 300.0, fcu = 30.0, fy = 420.0, allowableBearingKpa = 150.0
        )
        assertNotEquals("NOT ASSESSED", ground.safetyCheck)
        assertTrue(ground.codeAcceptanceComplete)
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
        val deep = e.calculateTank(10000.0, 10000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        // The sentence lives on the result's codeRefs now: the local notes list it used to sit in was attached to a
        // reinforcement result and printed nowhere, and the sheet reads codeRefs.
        val note = deep.codeRefs.firstOrNull { it.startsWith("BASE MINIMUM STEEL:") }
        assertNotNull("the base must say which face governs and at what ratio: ${deep.codeRefs}", note)
        assertTrue(
            "at 625 mm the bottom face still reads item هـ-2's 0.15%, not the ramp's 0.30%: $note",
            note!!.contains("BOTTOM FACE") && note.contains("ITEM 2") && note.contains("0.15%")
        )
        assertFalse("the ramp's value must not reach the bottom face: $note", note.contains("0.300%"))
    }

    @Test fun soilBaseReportsTheMomentItWasDesignedFor() {
        // A 10 x 10 x 3 m tank on soil with its 625 mm base. The reported moment used to be the suspended floor's
        // max(support, span), which on a square plan is the span term: 231.0 kN.m/m here, against the 32.18 the slab
        // was designed for, because a base bearing on soil has no span between the wall lines.
        val deep = ECPTank().calculateTank(10000.0, 10000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        assertEquals(32.18, deep.maxMomentBase, 0.05)
    }

    @Test fun baseThicknessIsEnteredOrChosenAndTheSheetSaysWhich() {
        // No printed rule gives a tank base thickness, so the app's proportion is the app's number and an entered one is
        // the engineer's. The line that says which of the two reached the checks is written once, outside the shape
        // branches, because the rectangle - whose 325 mm is the smaller of the two app proportions - is the sheet that
        // most needs it, and it was the shape that said nothing.
        val derived = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND)
        assertEquals(325.0, derived.baseThickness, 1e-9)
        assertTrue(
            "a rectangular sheet must say the app chose its base: ${derived.codeRefs}",
            derived.codeRefs.any { it.startsWith("BASE THICKNESS: 325 mm, CHOSEN BY THE APP (min(L, B)/16") }
        )
        val circular = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 400.0, TankType.CIRCULAR_GROUND)
        assertEquals(500.0, circular.baseThickness, 1e-9)
        assertTrue(circular.codeRefs.any { it.startsWith("BASE THICKNESS: 500 mm, CHOSEN BY THE APP (B/10") })

        // Entered wins, is used as entered (400 mm is not a 25 mm multiple and is not rounded), and the line states both
        // numbers so a base thinner than the app's own proportion cannot look like the app's choice.
        val entered = ECPTank().calculateTank(
            5000.0, 5000.0, 3000.0, 2700.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND,
            com.civileg.app.domain.calculations.base.TankSiteInputs(baseThicknessMm = 400.0)
        )
        assertEquals(400.0, entered.baseThickness, 1e-9)
        assertTrue(
            "an entered base must name the engineer and the proportion it departs from: ${entered.codeRefs}",
            entered.codeRefs.any {
                it.startsWith("BASE THICKNESS: 400 mm, ENTERED BY THE ENGINEER") &&
                    it.contains("min(L, B)/16 WOULD GIVE 325 mm")
            }
        )
    }
}
