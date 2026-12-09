package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow
import kotlin.math.tan

/**
 * Regression for the 2026-12-01 retaining wall report (RetainingWall_Report_1796092204107):
 * the report printed "Active Pressure Pa 0.00 kN/m" and "Utilization 0.00" (facade never set
 * pa / utilizationRatio), a Stem Flexure row valued with the engine's internal bar pick
 * (2Φ28 = 1231.5) while the sheet drew the preferred-diameter selection (6Ø16 = 1206.4),
 * a Step 3 line mangled by the Φ/→ glyphs, and safety rows with no units.
 *
 * Hand values (ECP 203, H = 4.0 m, γ = 18 kN/m³, φ = 30°, q = 10 kPa, fcu = 25, fy = 400):
 *   ka      = tan²(45° − 30°/2) = 0.33333
 *   stemH   = H − tBase = 4.0 − 0.4 = 3.6 m
 *   M_unf   = ka·γ·stemH³/6 + ka·q·stemH²/2 = 46.656 + 21.600 = 68.256 kN·m/m
 *   Mu      = 1.6 × 68.256 = 109.21 kN·m/m                     (matches the report's Step 2)
 *   d       = 400 − 50 − 8 = 342 mm
 *   As,min  = the greater of the rules the printed code carries for a wall, each read from its clause:
 *             6-5-2-2-1 total vertical 0.50% of A_c,req (the provided Ac) = 0.005 × 1000 × 400 = 2000 both
 *             faces, 1000 per face; Table (6-14) bending row 0.15% of Ac = 600 per face; both faces together
 *             0.40% of Ac = 800 per face; 4-2-1-2-4-c item 1, which is conditional and capped: the requirement
 *             As(Mu) = 960 is below the Eq (4-9) value of max(0.225·√25/400, 1.1/400) × 1000 × 342 = 961.9, so
 *             the term is 1.3 × 960 = 1248 capped at 961.9. The requirement 960 is carried too. Governing 1000.
 *             The toe and heel are footing strips and take the same treatment on their own requirement (toe
 *             366, heel 458, both far under their 961.9 cap, so their 1.3 × terms are 475.8 and 595.4 and the
 *             0.15% floor of 600 governs both). Their bars are then picked with the slab spacing floor of
 *             6-2-1-3-2 item 4 - five per metre, 200 mm apart - which is what turns 600 mm²/m into 5Φ13
 *             (663.7) instead of the single 28 mm bar the area alone would allow at 1000 mm spacing.
 *   Pa      = 0.5·ka·γ·H² + ka·q·H = 48.0 + 13.333 = 61.33 kN/m
 *   Vu      = 1.6 × (ka·γ·stemH²/2 + ka·q·stemH) = 1.6 × 50.88 = 81.41 kN/m
 *   qu      = Vu/(b·d) = 0.238 MPa  vs  qcu = 0.16·√(fcu/1.5) = 0.653 MPa (Eq 4-29)
 */
class RetainingWallReportConsistencyTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun ecpReportCase() = engine.designRetainingWall(
        height = 4.0, soilDensity = 18.0, frictionAngle = 30.0, surcharge = 10.0,
        fcu = 25.0, fy = 400.0, preferredDiameter = 16, code = DesignCode.ECP
    )

    private fun check(r: CalculatorEngine.RetainingWallResult, name: String) =
        r.safetyChecks.first { it.name == name }

    @Test
    fun `active pressure and utilization are the calculated values, not zero`() {
        val r = ecpReportCase()
        val ka = tan(Math.toRadians(30.0)).pow(2)
        assertEquals("Mu = 1.6 x unfactored stem moment", 109.21, r.muStem, 0.01)
        assertEquals("Pa = 0.5*ka*gamma*H^2 + ka*q*H", 61.333, r.pa, 0.01)
        assertTrue("Pa must never print 0.00 for a real wall", r.pa > 0.0)
        assertEquals("ka recorded", ka, r.ka, 1e-9)

        // Utilization = governing demand/capacity; here sliding (FS 0.99 vs 1.5) governs.
        val expected = 1.5 / r.factorOfSafetySliding
        assertEquals("utilization is the governing check ratio", expected, r.utilizationRatio, 1e-9)
        assertTrue("sliding fails so utilization exceeds 1.0", r.utilizationRatio > 1.0)
    }

    @Test
    fun `stem flexure row values the drawn bars, and passes iff they cover the requirement`() {
        val r = ecpReportCase()
        val flexure = check(r, "Stem Flexure")
        // The sheet draws the preferred diameter, not the engine's internal pick.
        assertEquals(5, r.stemReinforcement.numBars)
        assertEquals(16, r.stemReinforcement.diameter)
        assertEquals("check value = steel on the sheet", r.stemReinforcement.area, flexure.value, 1e-9)
        assertEquals("5Ø16 = 1005.3 mm2/m, not the 1231.5 the report printed", 1005.31, flexure.value, 0.01)
        assertEquals("As,min governs: 6-5-2-2-1 total vertical 0.50% of Ac, 1000 mm2/m per face", 1000.0, flexure.limit, 0.01)
        assertTrue("1005.3 >= 1000 passes", flexure.isSafe)
        assertEquals("mm²/m", flexure.unit)
    }

    @Test
    fun `every code's flexure row matches its drawn bars with no hidden grace`() {
        for (code in listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)) {
            val r = engine.designRetainingWall(
                height = 3.0, soilDensity = 18.0, frictionAngle = 30.0, surcharge = 0.0,
                fcu = 30.0, fy = 420.0, preferredDiameter = 16, code = code
            )
            val flexure = check(r, "Stem Flexure")
            assertEquals("$code: check value = drawn stem steel", r.stemReinforcement.area, flexure.value, 1e-9)
            assertEquals("$code: pass iff provided >= required",
                flexure.value >= flexure.limit - 1e-6, flexure.isSafe)
        }
    }

    @Test
    fun `safety rows carry units and step 3 names required and provided steel`() {
        val r = ecpReportCase()
        assertEquals("kPa", check(r, "Bearing").unit)
        assertEquals("MPa", check(r, "Shear").unit)
        // The report's unlabeled "0.24 vs 0.65" row is the stem shear check.
        val shear = check(r, "Shear")
        assertEquals("qu = Vu/(b d)", 0.238, shear.value, 0.001)
        // ECP 203-2025 Eq 4-29: qcu = 0.16*sqrt(fcu/gamma_c) = 0.16*sqrt(25/1.5) = 0.653 (0.24 is only the Eq 4-39 cap with bent-up bars)
        assertEquals("qcu = 0.16*sqrt(fcu/1.5)", 0.653, shear.limit, 0.001)
        assertTrue(shear.isSafe)

        val step3 = r.calculationSteps.first { it.stepNumber == 3 }
        assertFalse("no Greek capital phi (drops out of the PDF font)", step3.result.contains('\u03A6'))
        assertFalse(step3.formulaWithValues.contains('\u03A6'))
        assertTrue("prints the drawn bars", step3.result.contains("5\u00D816"))
        // The requirement is the governing minimum of this section, 1000 mm2/m per face (6-5-2-2-1 total
        // vertical 0.50% of Ac), so the preferred-diameter pick is ceil(1000/201.06) = 5 bars of 16 mm.
        assertTrue("states the required area (the governing 1000)", step3.formulaWithValues.contains("As,req = 1000"))
        assertTrue("states the provided area", step3.formulaWithValues.contains("provided"))
    }

    @Test
    fun `step 1 formula prints a font-safe minus`() {
        // U+2212 is missing from the PDF font and printed "tan2(45 deg 30/2)"; ASCII hyphen renders.
        val step1 = ecpReportCase().calculationSteps.first { it.stepNumber == 1 }
        assertFalse(step1.formulaWithValues.contains('\u2212'))
        assertTrue(step1.formulaWithValues.contains("45\u00B0 - 30\u00B0/2"))
    }

    @Test
    fun `boq steel row is the bar schedule total when one is given`() {
        val r = ecpReportCase()
        val perMetre = com.civileg.app.domain.calculations.utils.BoqEstimator.retainingWallRows(r, 10.0, "RW1")
        assertEquals("fallback = per-metre estimate x length", r.steelWeight * 10.0, perMetre[1].quantity, 1e-9)
        val bbs = com.civileg.app.domain.calculations.utils.BbsGenerator.generateRetainingWallBbs("RW1", r, 10.0)
        val total = bbs.sumOf { it.totalWeightKg }
        val withSchedule = com.civileg.app.domain.calculations.utils.BoqEstimator.retainingWallRows(r, 10.0, "RW1", scheduleSteelKg = total)
        assertEquals("BOQ steel = bar schedule total", total, withSchedule[1].quantity, 1e-9)
        assertTrue("schedule total is the whole wall, far above the 1 m stem estimate", total > r.steelWeight * 10.0)
    }

    @Test
    fun `bar schedule lengths come from the geometry, no unsourced constants`() {
        val r = ecpReportCase()   // H 4000, base 2000, cover 50, stem and base bars phi 16 / phi 28
        val bbs = com.civileg.app.domain.calculations.utils.BbsGenerator.generateRetainingWallBbs("RW1", r, 10.0)
        val vert = bbs.first { it.barMark == "01" }
        assertEquals("(4000 - 2 x 50) + 12 x 16", 4092.0, vert.totalLengthPerBar, 1e-6)
        // 02 is the engine's distribution design: 6-5-2-2-2 gives 0.25% of the gross Ac at fy 400, so
        // 0.0025 x 1000 x 400 = 1000 mm2/m, and the same clause caps the spacing at 15 x the vertical bar or
        // 200 mm - which is 5 phi 16/m at 200 mm, where the old 0.25% of b x d gave 2 phi 25/m at 500 mm.
        // One face over the stem height (4000 - 400 base = 3600), exactly what the sheet draws as layer 4:
        // (3600 - 100) / 200 + 1 = 18 bars, straight 10000 - 2 x 50.
        val dist = bbs.first { it.barMark == "02" }
        assertEquals("distribution bars come from stemDistribution, not the main bar spec", 16, dist.diameter)
        assertEquals("one face, layers over the stem", 18, dist.count)
        assertEquals("horizontal stem bars: 10000 - 2 x 50, straight", 9900.0, dist.totalLengthPerBar, 1e-6)
        val base = bbs.first { it.barMark == "03" }.totalLengthPerBar
        assertEquals("base bar: 2000 - 2 x 50, never longer than the base", 1900.0, base, 1e-6)
        assertEquals("distribution: 10000 - 2 x 50", 9900.0, bbs.first { it.barMark == "04" }.totalLengthPerBar, 1e-6)
        // weight = count x length x d^2/162
        assertEquals(vert.count * 4.092 * (16.0 * 16.0 / 162.0), vert.totalWeightKg, 1e-6)
    }

    @Test
    fun `bar schedule lists the designed heel top bars, matching the drawing sheet`() {
        val r = ecpReportCase()
        val bbs = com.civileg.app.domain.calculations.utils.BbsGenerator.generateRetainingWallBbs("RW1", r, 10.0)
        // Engine heel design, report case: heel = 2.0 - 0.6 - 0.4 = 1.0 m; soil on heel (4.0 - 0.4) x 18 = 64.8 kPa;
        // Mu = (1.4 x 64.8 + 1.6 x 10) x 1.0^2 / 2 = 53.36 kNm/m; d = 342; As(Mu) = 458, 1.3 x 458 = 595.4 under the
        // 961.875 Eq (4-9) cap, so the 0.15% floor of 600 governs. The slab spacing floor of 6-2-1-3-2 item 4 then
        // allows no more than 200 mm between bars, so the strip is detailed 5 phi 13 = 663.7 at 200 mm rather than
        // one bar at 1000 mm. The sheet draws this top layer as a straight full-width bar, so the schedule length is
        // 2000 - 2 x 50, the same rule as bar 03.
        val heel = bbs.first { it.barMark == "05" }
        assertEquals("the schedule row is the engine's heel design", r.heelReinforcement!!.diameter, heel.diameter)
        assertEquals(13, heel.diameter)
        assertEquals("heel top bar: 2000 - 2 x 50, straight like bar 03", 1900.0, heel.totalLengthPerBar, 1e-6)
        assertEquals("spacing 1000/5 = 200: (10000 - 100) / 200 + 1", 50, heel.count)
        assertEquals(50 * 1.9 * (13.0 * 13.0 / 162.0), heel.totalWeightKg, 1e-6)
    }

    @Test
    fun `stem anchorage into the base is computed for ECP and fails when the hooked bar is too short`() {
        val r = ecpReportCase()
        // Hand (ECP 203-2025 4-2-5-1): fbu = 0.30*sqrt(25/1.5) = 1.2247 (Eq 4-67);
        // Ld = 0.75*0.75*(400/1.15)/(4*1.2247)*16 = 639.0 mm (Eq 4-66: alpha 0.75 hook Table 4-7,
        // beta 0.75 ribbed tension Table 4-8, eta 1.0 vertical bar), flexure-reduced
        // x1000/1005.3 = 635.6 mm (item z); the floor max(40*16, 300) = 640 mm governs (item j).
        // Available = (400 - 50) + 12*16 = 542 mm < 640 mm -> FAILS.
        val anchor = r.safetyChecks.first { it.name == "Stem Anchorage" }
        assertEquals(542.0, anchor.value, 1e-6)
        assertEquals(640.0, anchor.limit, 1e-6)
        assertEquals("mm", anchor.unit)
        assertFalse("542 mm available < 640 mm required", anchor.isSafe)
        assertFalse("the failing anchorage check must hold the verdict UNSAFE", r.isSafe)
        val step7 = r.calculationSteps.first { it.stepNumber == 7 }
        assertEquals("Anchorage insufficient", step7.result)
        assertEquals("a failing check, not a warning", com.civileg.app.domain.entities.StepStatus.CHECK_FAIL, step7.status)
    }

    @Test
    fun `heel flexure row values the scheduled heel bars and names the minimum as the governor`() {
        val r = ecpReportCase()
        // Engine heel design, carried on the result (not recomputed here): Mu = 53.36 kNm/m, As(Mu) = 458, the
        // conditional term is 1.3 x 458 = 595.4 under the Eq (4-9) cap of 961.875, so the 0.15% floor of 600 is
        // the minimum; provided 5 phi 13 = 663.7 at 200 mm (6-2-1-3-2 item 4 caps the spacing at 200 mm).
        val heel = r.safetyChecks.first { it.name == "Heel Flexure" }
        assertEquals(600.0, heel.limit, 0.01)
        assertEquals(663.66, heel.value, 0.01)
        assertEquals("mm\u00B2/m", heel.unit)
        assertTrue("663.7 provided >= 600 required", heel.isSafe)
        assertEquals("the spacing floor is a count, not a check row", 5, r.heelReinforcement!!.numBars)
        assertEquals(200.0, r.heelReinforcement!!.spacing, 1e-9)
        val step8 = r.calculationSteps.first { it.stepNumber == 8 }
        assertEquals(com.civileg.app.domain.entities.StepStatus.CHECK_PASS, step8.status)
        assertTrue("the step names the governor", step8.formulaWithValues.contains("minimum steel governs"))
        assertTrue("the step prints the scheduled bars (font-safe)", step8.formulaWithValues.contains("5\u00D813"))
        assertFalse("no Greek capital phi (drops out of the PDF font)", step8.formulaWithValues.contains('\u03A6'))
        assertTrue("heel row feeds the verdict", r.safetyChecks.first { it.name == "Heel Flexure" }.isSafe)
    }

    @Test
    fun `toe flexure row values the scheduled toe bars and names the minimum as the governor`() {
        val r = ecpReportCase()
        // Engine toe design, carried on the result (not recomputed here): triangular bearing
        // (qmax = 178.4 kPa, qmin = 0), Mu = 42.8 kNm/m, As(Mu) = 366, the conditional term is 1.3 x 366 = 475.8
        // under the Eq (4-9) cap of 961.875, so the 0.15% floor of 600 is the minimum; provided 5 phi 13 = 663.7
        // at 200 mm (6-2-1-3-2 item 4 caps the spacing at 200 mm).
        val toe = r.safetyChecks.first { it.name == "Toe Flexure" }
        assertEquals(600.0, toe.limit, 0.01)
        assertEquals(663.66, toe.value, 0.01)
        assertEquals("mm\u00B2/m", toe.unit)
        assertTrue("663.7 provided >= 600 required", toe.isSafe)
        assertEquals("the base bar is the toe design, five per metre", 5, r.baseReinforcement.numBars)
        assertEquals(200.0, r.baseReinforcement.spacing, 1e-9)
        val step9 = r.calculationSteps.first { it.stepNumber == 9 }
        assertEquals(com.civileg.app.domain.entities.StepStatus.CHECK_PASS, step9.status)
        assertTrue("the step names the governor", step9.formulaWithValues.contains("minimum steel governs"))
        assertTrue("the step prints the scheduled bars (font-safe)", step9.formulaWithValues.contains("5\u00D813"))
        assertFalse("no Greek capital phi (drops out of the PDF font)", step9.formulaWithValues.contains('\u03A6'))
        assertTrue("toe row feeds the verdict", r.safetyChecks.first { it.name == "Toe Flexure" }.isSafe)
    }

    @Test
    fun `toe flexure row exists for every code with its own required area`() {
        for (c in listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)) {
            val r = engine.designRetainingWall(4.0, 18.0, 30.0, 10.0, 25.0, 400.0, 16, c)
            val toe = r.safetyChecks.first { it.name == "Toe Flexure" }
            assertTrue("required area carried by the $c engine", toe.limit > 0.0)
            assertTrue("provided covers required ($c)", toe.value + 1e-6 >= toe.limit)
            assertEquals("mm\u00B2/m", toe.unit)
        }
    }

    @Test
    fun `stem shear step prints the engine stress check`() {
        val r = ecpReportCase()
        // Engine stem shear, ECP: qu = Vu/(b d) vs qcu = 0.16 x sqrt(fcu/gamma_c) (Eq 4-29).
        val step10 = r.calculationSteps.first { it.stepNumber == 10 }
        assertEquals("OK", step10.result)
        assertEquals(com.civileg.app.domain.entities.StepStatus.CHECK_PASS, step10.status)
        assertTrue("prints qu and qcu", step10.formulaWithValues.contains("qu =") && step10.formulaWithValues.contains("qcu ="))
        assertTrue("mirrors the Shear row", step10.isPass == r.safetyChecks.first { it.name == "Shear" }.isSafe)
    }

    @Test
    fun `heel flexure row exists for every code with its own required area`() {
        for (c in listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)) {
            val r = engine.designRetainingWall(4.0, 18.0, 30.0, 10.0, 25.0, 400.0, 16, c)
            val heel = r.safetyChecks.first { it.name == "Heel Flexure" }
            assertTrue("required area carried by the $c engine", heel.limit > 0.0)
            assertTrue("provided covers required ($c)", heel.value + 1e-6 >= heel.limit)
            assertEquals("mm\u00B2/m", heel.unit)
        }
    }

    @Test
    fun `stem anchorage stays not assessed for ACI and SBC until those clauses are computed`() {
        for (c in listOf(DesignCode.ACI, DesignCode.SBC)) {
            val r = engine.designRetainingWall(4.0, 18.0, 30.0, 10.0, 25.0, 400.0, 16, c)
            val step7 = r.calculationSteps.first { it.stepNumber == 7 }
            assertEquals("NOT ASSESSED", step7.result)
            assertEquals(com.civileg.app.domain.entities.StepStatus.WARNING, step7.status)
            assertTrue("no anchorage row outside ECP", r.safetyChecks.none { it.name == "Stem Anchorage" })
        }
    }
}
