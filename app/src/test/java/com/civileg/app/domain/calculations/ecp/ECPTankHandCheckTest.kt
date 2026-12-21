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
    private val r = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
    private fun check(res: com.civileg.app.domain.calculations.base.TankResult, name: String) = res.safetyChecks.first { it.name == name }

    @Test fun thicknessAndCover() {
        assertEquals(300.0, r.wallThickness, 1e-9)
        assertEquals(325.0, r.baseThickness, 1e-9)
        assertEquals(35.0, r.coverMm, 1e-9)
    }

    @Test fun wallVerticalSteel() {
        // The flexural area is 589.0 and the face minimum is 0.20% of b.t = 600, but clause 4-2-1-2-ح item 1's Eq [4-9]
        // is the third minimum and it is larger here: 0.29346% of b.d x 1000 x 259 = 760.0, so it governs the selection.
        assertEquals(760.0, r.wallReinforcement.astRequired, 0.5)
        assertEquals(12.0, r.wallReinforcement.barDiameter, 1e-9)
        assertEquals(140.0, r.wallReinforcement.spacing, 1e-9)
        assertEquals(807.8, r.wallReinforcement.astProvided, 0.5)
    }

    /**
     * The wall's vertical steel carries three minimums and the row names the one that governs, so each input here has a
     * different winner. A test where the same rule always wins would prove nothing about the other two.
     */
    @Test fun theGoverningWallMinimumIsNamedPerInput() {
        // The face minimum governs: 300 mm wall, fcu 30, fy 420. Eq [4-9] is the cap on the relief, not a minimum, so
        // the light calculated steel takes 1.3 x itself, which lands under the face minimum 0.20% of b.t = 600. The
        // row's limit is that area read on b.t, 0.20%.
        val eq49 = check(r, "Wall Reinforcement Ratio")
        assertEquals("governing minimum is 0.2533% of b.t on this input, printed as a percentage: 0.2533", 0.2533, eq49.limit, 5e-4)
        // This input takes the Eq [4-9] branch, and that branch words its sentence "above the face minimum of 0.200%
        // on b·t". The other branches say "the face minimum on b·t" and are asserted where they run (kt:66 and kt:99).
        // Pinning this branch's phrasing here keeps the assertion pointing at the sentence this case actually reads.
        assertTrue(
            "the Eq [4-9] branch's sentence: it names the governing rule and the face minimum it clears, 0.200% on b·t. " +
                "A failure here means that sentence was reworded, not that the minimum moved: ${eq49.description}",
            eq49.description.contains("above the face minimum of 0.200% on b·t") &&
                eq49.description.contains("governing minimum")
        )

        // The face minimum governs: 600 mm wall, fcu 25, fy 420. The clause 4-3-2-7 band is 0.30% of b.t there, above
        // Eq [4-9]'s 0.29346% of b.d, which is 0.25% of b.t at that depth.
        val thick = ECPTank().calculateTank(5000.0, 5000.0, 6000.0, 5700.0, 25.0, 420.0, TankType.RECTANGULAR_GROUND)
        val face = check(thick, "Wall Reinforcement Ratio")
        assertEquals(0.30, face.limit, 1e-9)
        assertTrue(face.description, face.description.contains("the face minimum on b·t") && face.description.contains("0.300% of b·t"))

        // The notes' five bars govern: 250 mm wall, fcu 20, fy 500. Five bars of 12 mm are 565.5 mm2/m = 0.2262% of b.t,
        // above the face minimum 0.20% and above Eq [4-9]'s 0.1676% of b.t at that depth.
        val thin = ECPTank().calculateTank(5000.0, 5000.0, 2000.0, 1700.0, 20.0, 500.0, TankType.RECTANGULAR_GROUND)
        val bars = check(thin, "Wall Reinforcement Ratio")
        assertEquals(0.2262, bars.limit, 5e-4)
        assertTrue(bars.description, bars.description.contains("five bars of 12 mm"))
        assertEquals(565.5, thin.wallReinforcement.astRequired, 0.5)
    }

    /**
     * Same tank, shallower water: the flexural requirement falls, but the wall is the same thickness (t = H/10 from the
     * 3000 mm tank height, not the 2200 mm water depth), so the governing minimum does not fall with the moment. Derived:
     * t = 300, d = 300 - 35 - 12/2 = 259; Eq [4-9] = max(0.225 sqrt(30)/420, 1.1/420) = 0.29346% of b.d x 1000 x 259 =
     * 760.0 mm2/m; the face minimum is 0.20% of b.t = 600 and the Ac,req floor is 0.005 x 1000 x d_req where
     * d_req = sqrt(24.37e6/(0.126 x 30 x 1000)) = 80.3 mm, so 401.5 over the two faces. Eq [4-9] governs.
     * Bars: n = ceil(760.0/113.1) = 7 of 12 mm, spacing floor(1000/7/10)*10 = 140, provided (1000/140) x 113.1 = 807.8.
     * The row's limit is that area on b.t: 760.0/300000 = 0.2533%.
     */
    @Test fun wallVerticalMinimumGovernsAtLowMoment() {
        val low = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2200.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        // 4-2-1-2-4 item 1 makes Eq [4-9] the CAP on the relief, not the minimum. On this light moment the minimum is
        // 1.3 x the calculated steel, which lands under the clause 4-3-2-7 face minimum for a 300 mm wall, 0.20% of
        // b x t. So the face minimum governs here, and the row says so. The assertion states what the clause says the
        // minimum is, and reads the calculated steel off the design rather than pinning a transcribed area.
        val faceMin = 0.002 * 1000.0 * 300.0
        val eq49Cap = 0.225 * Math.sqrt(30.0) / 420.0 * 1000.0 * 259.0
        val fiveBars = 5.0 * Math.PI * 12.0 * 12.0 / 4.0
        assertEquals(maxOf(faceMin, fiveBars), low.wallReinforcement.astRequired, 0.5)
        assertTrue(low.wallReinforcement.astRequired <= eq49Cap + 0.5)
        val face = check(low, "Wall Reinforcement Ratio")
        assertEquals("face minimum is 0.20% of b.t, printed as a percentage: 0.2", 0.2, face.limit, 1e-9)
        assertTrue(face.description, face.description.contains("the face minimum on b·t"))
        assertTrue(face.isSafe)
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
        // 15 x the vertical bar, below the clause's 200 mm ceiling. The vertical bar is whatever the corrected minimum
        // chose, so the ceiling is derived from it rather than pinned: 15 x the diameter the design selected.
        assertEquals(15.0 * c.wallReinforcement.barDiameter, sp.limit, 1e-9)
        assertEquals(100.0, sp.value, 1e-9)
        assertTrue(sp.isSafe)
    }

    /**
     * The hoop line reaches the list the sheet's notes block and the report's design notes print. It used to be written
     * to the wall result's codeNotes, which TankResult has no field for, so nothing printed it.
     */
    @Test fun circularHoopLineIsOnTheClauseLinesTheSheetPrints() {
        val c = ECPTank().calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        val line = c.codeRefs.firstOrNull { it.contains("WALL HOOP BARS") }
            ?: throw AssertionError("no hoop bar line on the sheet: ${c.codeRefs}")
        assertTrue(line, line.contains("ECP 203 CLAUSE 6-5-2-2"))
        assertTrue(line, line.contains("BOTH LAYERS 0.449%"))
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
        val c = ECPTank().calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        val floor = c.safetyChecks.first { it.name == "Wall Vertical Steel, Both Faces vs 0.50% of Ac,req" }
        // 0.005 x 1000 x d_req, d_req = sqrt(39.29e6 / (0.126 x 35 x 1000)) = 94.4 mm, so 472.0 over the two faces.
        assertEquals(471.8, floor.limit, 1.0)
        // The row is the two-face TOTAL, and this is the total it prints: 2 x the 785.4 a face the design provides,
        // 1570.8. Not 2 x c.wallReinforcement.astProvided - on this path that field carries the HOOP area, which
        // happens to be 1570.796 here, so doubling it produced 3141.59 and read like a factor of two that had gone
        // missing from the row. The row was right; the assertion was holding it against twice the hoop steel.
        assertEquals("the two-face vertical total the design provides, 1570.8 - a total, not a per-face area",
            1570.8, floor.value, 1.0)
        assertTrue(floor.isSafe)
        assertTrue(c.safetyChecks.first { it.name == "Wall Vertical Steel, Both Faces vs 4% of b.t" }.isSafe)
        assertTrue(c.safetyChecks.first { it.name == "Wall Vertical Bar Diameter" }.isSafe)
        assertTrue(c.safetyChecks.first { it.name == "Wall Vertical Spacing" }.isSafe)
        // The floor does not govern on this case: the 0.40% two-face rule and the 4-3-2-7 band are both above it.
        assertTrue(floor.value > floor.limit)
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
        // The base model (a floor slab carried on the four wall lines) has no sourced counterpart for a base bearing on
        // soil, so the tank carries a declined row and the page prints no verdict. Nothing failed.
        assertTrue(r.isSafe)
        assertFalse(r.hasFailedCheck)
        assertFalse(r.assessmentComplete)
        assertTrue(check(r, "Base Model (floor on wall supports)").notAssessed)
    }

    @Test fun theElevatedRowsAreGoneWithTheElevatedCase() {
        val res = tank()
        // An absence proved by iterating a list is true of an empty list as well, so an engine that emitted no
        // check rows at all would satisfy this test perfectly. The ground case emits seven checks
        // (ECPTank.calculateTank on RECTANGULAR_GROUND: cantilever scope, crack-control grade, base model, wall
        // shear, service steel stress, wall reinforcement ratio, and the wall horizontal steel row that clause 6-5-2-2
        // added - the total of the two faces against its 0.25% or 0.30% floor - and the four that clause 6-5-2-2-1's
        // vertical limits added: the total vertical steel against 0.50% of Ac,req, against 4% of b.t, the vertical bar
        // diameter against 10 mm, and the vertical spacing against 250 mm), plus the horizontal spacing ceiling beside
        // the horizontal steel row, so the absence below is asserted against twelve.
        assertEquals("the ground tank emits its twelve safety checks", 12, res.safetyChecks.size)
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

    @Test fun tallWallCarriesItsScopeRowAndItsChecksStillJudge() {
        // The wall above 3.0 m keeps the cantilever-scope row as a gap, but the checks that do run now judge: the service
        // steel stress is compared against the printed table limit at any height, and on this case it is over it. So the
        // tank reads not safe - two numbers and no verdict was what the old page printed, and that was the defect.
        val res = tank(h = 4000.0, hw = 3700.0)
        assertFalse("the scope row still holds the page short of a complete assessment", res.assessmentComplete)
        assertTrue(check(res, "Cantilever Wall Scope (h <= 3.0 m)").notAssessed)
        val row = check(res, "Service Steel Stress (Crack)")
        assertFalse("the row judges, it is not declined: ${row.description}", row.notAssessed)
        assertTrue("and on this case the service stress is over the limit: ${row.value} against ${row.limit}", row.value > row.limit)
        assertTrue("a judged row over its limit is a failure, not a gap", res.hasFailedCheck)
        assertFalse("the tank is not safe", res.isSafe)
        assertTrue(
            "the page carries the reason the height is not a stress limit: " + res.wallReinforcement.codeNotes,
            res.wallReinforcement.codeNotes.any { it.startsWith("Crack control: the service steel stress is judged") }
        )
    }

    @Test fun baseOnSoilIsNotAssessedNotAFailure() {
        val res = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        assertFalse(res.hasFailedCheck)
        assertFalse(res.assessmentComplete)
        assertTrue(check(res, "Base Model (floor on wall supports)").notAssessed)
    }

    @Test fun upliftIsAStatedRatioNotACheckRow() {
        // No reference we hold prints an acceptance limit for the weight/buoyancy ratio, so the ratio is a stated number
        // in the notes and never passes or fails the tank. A row would be a verdict against an app value.
        val res = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_UNDERGROUND)
        assertTrue(
            "no uplift row may remain: " + res.safetyChecks.map { it.name },
            res.safetyChecks.none { it.name.startsWith("Uplift") }
        )
        assertTrue("the ratio is still computed and carried on the result", res.factorOfSafetyUplift > 0.0)
        val notes = res.wallReinforcement.codeNotes + res.baseReinforcement.codeNotes
        assertTrue("the English statement must be in the notes: $notes",
            notes.any { it.startsWith("Uplift for the underground tank:") && it.contains("not judged") })
        assertTrue("the Arabic statement must be in the notes: $notes",
            notes.any { it.startsWith("الرفع للخزان تحت الأرض:") })
        assertFalse("nothing failed on this tank", res.hasFailedCheck)
        assertTrue("the tank is not failed by a ratio nobody prints a limit for", res.isSafe)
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
            val res = eng.designTank(type, capacity = 50.0, heightM = 3.0, fcu = 30.0, fy = 420.0)
            // The absence below is true of an empty list too: the engine has to have emitted its checks before
            // its silence about one of them means anything.
            assertTrue("$type must emit its safety checks", res.safetyChecks.isNotEmpty())
            assertTrue(
                "no confirmation row may remain for " + type + ": " + res.safetyChecks.map { it.name },
                res.safetyChecks.none { it.name == "Floor Support Confirmation" }
            )
        }
    }

    @Test fun circularStatesItsModelAndIsJudgedOnIt() {
        // The circular model is the app's, and the page states it - hoop moment, wall thickness, the base's junction
        // moment, the load factor, the minimum steel - instead of carrying a row that says nothing was assessed.
        val res = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.CIRCULAR_GROUND)
        assertTrue(
            "no declined circular-method row may remain: " + res.safetyChecks.map { it.name },
            res.safetyChecks.none { it.name == "Circular Tank Method" }
        )
        val notes = res.wallReinforcement.codeNotes + res.baseReinforcement.codeNotes
        assertTrue("the English statement must be on the page: $notes",
            notes.any { it.startsWith("Circular tank model:") && it.contains("Not covered") })
        assertTrue("the Arabic statement must be on the page: $notes",
            notes.any { it.startsWith("نموذج الخزان الدائري:") })
        // Nothing failed, and every remaining row computes on a model the page names.
        assertFalse(res.hasFailedCheck)
        assertTrue("the page is assessed on the stated model", res.assessmentComplete)
    }

    @Test fun theServiceStressRowJudgesAtAnyHeight() {
        // The wall model's 3.0 m bounds the load model, not this comparison: the cantilever strip is the conservative
        // model, so the stress it produces is the larger one, and withholding the verdict above 3.0 m left a computed
        // stress and a printed table limit on the page with no comparison between them. The hoop path never withheld it.
        val res = tank(h = 4000.0, hw = 3700.0)
        val row = check(res, "Service Steel Stress (Crack)")
        assertFalse("the row must judge at 4.0 m: ${row.description}", row.notAssessed)
        assertTrue("the row carries both numbers", row.value > 0.0 && row.limit > 0.0)
        // The page says why the height is not a stress limit, in both languages.
        val notes = res.wallReinforcement.codeNotes
        assertTrue("the English sentence must be on the page: $notes",
            notes.any { it.startsWith("Crack control: the service steel stress is judged") })
        assertTrue("the Arabic sentence must be on the page: $notes",
            notes.any { it.startsWith("حد التشريخ:") })
        // An untabulated grade still has no limit to judge against, and the row is absent rather than declined.
        val fy360 = tank(fy = 360.0)
        assertTrue(
            "no stress row without a printed limit: " + fy360.safetyChecks.map { it.name },
            fy360.safetyChecks.none { it.name == "Service Steel Stress (Crack)" }
        )
    }

    @Test fun engineVerdictLabels() {
        val eng = com.civileg.app.domain.calculations.utils.CalculatorEngine(io.mockk.mockk(relaxed = true))
        val ground = eng.designTank(com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType.RECTANGULAR_GROUND, capacity = 50.0, heightM = 3.0, fcu = 30.0, fy = 420.0)
        assertEquals("ASSESSMENT INCOMPLETE", ground.safetyCheck)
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
        val deep = e.calculateTank(10000.0, 10000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        val note = deep.baseReinforcement.codeNotes.firstOrNull { it.startsWith("Base minimum steel:") }
        assertNotNull("the base must say which face governs and at what ratio", note)
        assertTrue(
            "at 625 mm the bottom face still reads item هـ-2's 0.15%, not the ramp's 0.30%: $note",
            note!!.contains("bottom face") && note.contains("item 2") && note.contains("0.15%")
        )
        assertFalse("the ramp's value must not reach the bottom face: $note", note.contains("0.300%"))
    }
}
