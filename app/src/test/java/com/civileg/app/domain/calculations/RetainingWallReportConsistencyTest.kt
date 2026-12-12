package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
 *   As,min  = max(0.225·√fcu/fy, 1.1/fy)·b·d = 0.0028125 × 1000 × 342 = 961.875 mm²/m  (still governs over As(Mu) = 960)
 *   Pa      = 0.5·ka·γ·H² + ka·q·H = 48.0 + 13.333 = 61.33 kN/m
 *   Vu      = 1.6 × (ka·γ·stemH²/2 + ka·q·stemH) = 1.6 × 50.88 = 81.41 kN/m
 *   qu      = Vu/(b·d) = 0.238 MPa  vs  qcu = 0.16·√(fcu/1.5) = 0.653 MPa (Eq 4-29)
 *
 * The minimum-steel correction moved this wall's printed As,min from 1111.5 (the 0.26 coefficient) to 961.875
 * (Eq 4-9), so the bars the design and the schedule carry moved with it: stem 6Ø16 = 1206.4 -> 5Ø16 = 1005.3,
 * heel and toe 2Ø28 = 1231.5 -> 2Ø25 = 981.75. Each assertion below carries its own hand line; none of these
 * numbers was read off the engine's output.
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
        // The sheet draws 5Ø16 (preferred diameter), not the engine's internal 2Ø25.
        // Hand: required 961.875 (Eq 4-9, below); 961.875 / 201.0619 = 4.7839 -> 5 bars at the preferred 16 mm;
        // 5 x 201.0619 = 1005.3096 mm2/m.
        assertEquals(5, r.stemReinforcement.numBars)
        assertEquals(16, r.stemReinforcement.diameter)
        assertEquals("check value = steel on the sheet", r.stemReinforcement.area, flexure.value, 1e-9)
        assertEquals("5Ø16 = 1005.31 mm2/m", 1005.31, flexure.value, 0.01)
        assertEquals("As,min governs: max(0.225*sqrt(25)/400, 1.1/400)*1000*342", 961.875, flexure.limit, 0.01)
        assertTrue("1005.31 >= 961.875 passes", flexure.isSafe)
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
        // As,min = max(0.225*sqrt(25)/400, 1.1/400) * 1000 * 342 = 961.875; "%.0f" prints 962 (the safety row keeps 961.875).
        // The rule did not change: As(Mu) = 960 still sits just under the minimum, so the minimum still governs.
        assertTrue("states the required area (961.875 prints as 962)", step3.formulaWithValues.contains("As,req = 962"))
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
        val r = ecpReportCase()   // H 4000, base 2000, cover 50, stem bars phi 16 / base bars phi 25
        val bbs = com.civileg.app.domain.calculations.utils.BbsGenerator.generateRetainingWallBbs("RW1", r, 10.0)
        val vert = bbs.first { it.barMark == "01" }
        assertEquals("(4000 - 2 x 50) + 12 x 16", 4092.0, vert.totalLengthPerBar, 1e-6)
        // 02 is the engine's distribution design (report case: 0.0025 x 1000 x 342 = 855 mm2/m -> 2 phi 25/m),
        // one face over the stem height (4000 - 400 base = 3600), exactly what the sheet draws as layer 4:
        // (3600 - 100) / 500 + 1 = 8 bars, straight 10000 - 2 x 50.
        val dist = bbs.first { it.barMark == "02" }
        assertEquals("distribution bars come from stemDistribution, not the main bar spec", 25, dist.diameter)
        assertEquals("one face, layers over the stem", 8, dist.count)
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
        // Mu = (1.4 x 64.8 + 1.6 x 10) x 1.0^2 / 2 = 53.36 kNm/m; d = 342; As(Mu) = 458 < As,min = 961.875, so the
        // minimum governs and the first arrangement that covers it is 2 bars of 25 mm: 2 x 490.8739 = 981.7477 >= 961.875,
        // where 2 phi 22 = 760.27 is short. The sheet draws this top layer as a straight full-width bar, so the
        // schedule length is 2000 - 2 x 50, the same rule as bar 03.
        val heel = bbs.first { it.barMark == "05" }
        assertEquals("the schedule row is the engine's heel design", r.heelReinforcement!!.diameter, heel.diameter)
        assertEquals(25, heel.diameter)
        assertEquals("heel top bar: 2000 - 2 x 50, straight like bar 03", 1900.0, heel.totalLengthPerBar, 1e-6)
        assertEquals("spacing 1000/2 = 500: (10000 - 100) / 500 + 1", 20, heel.count)
        assertEquals(20 * 1.9 * (25.0 * 25.0 / 162.0), heel.totalWeightKg, 1e-6)
    }

    @Test
    fun `stem anchorage into the base is computed for ECP and fails when the hooked bar is too short`() {
        val r = ecpReportCase()
        // Hand (ECP 203-2025 4-2-5-1): fbu = 0.30*sqrt(25/1.5) = 1.2247 (Eq 4-67);
        // Ld = 0.75*0.75*(400/1.15)/(4*1.2247)*16 = 639.0 mm (Eq 4-66: alpha 0.75 hook Table 4-7,
        // beta 0.75 ribbed tension Table 4-8, eta 1.0 vertical bar), flexure-reduced
        // x961.875/1005.3096 = 574.6 mm (item z); the floor max(40*16, 300) = 640 mm governs (item j).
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
        // Hand, Eq 4-9 (4-2-1-2-ج item 1) on b x d = 1000 x 342 at fcu 25, fy 400:
        //   0.225 x sqrt(25)/400 = 0.0028125; 1.1/400 = 0.00275; floor 0.0015 (ribbed, fcu <= 30) -> 0.0028125
        //   As,min = 0.0028125 x 1000 x 342 = 961.875 mm2/m
        // As(Mu) = 458.13 < 961.875, so the minimum governs the requirement. selectBars on 961.875 gives 2 bars of
        // 25 mm: 2 x 490.8739 = 981.7477 (2 phi 22 = 760.27 is short of it).
        val heel = r.safetyChecks.first { it.name == "Heel Flexure" }
        assertEquals(961.875, heel.limit, 0.01)
        assertEquals(981.75, heel.value, 0.01)
        assertEquals("mm\u00B2/m", heel.unit)
        assertTrue("981.75 provided >= 961.875 required", heel.isSafe)
        val step8 = r.calculationSteps.first { it.stepNumber == 8 }
        assertEquals(com.civileg.app.domain.entities.StepStatus.CHECK_PASS, step8.status)
        assertTrue("the step names the governor", step8.formulaWithValues.contains("minimum steel governs"))
        assertTrue("the step prints the scheduled bars (font-safe)", step8.formulaWithValues.contains("2\u00D825"))
        assertFalse("no Greek capital phi (drops out of the PDF font)", step8.formulaWithValues.contains('\u03A6'))
        assertTrue("heel row feeds the verdict", r.safetyChecks.first { it.name == "Heel Flexure" }.isSafe)
    }

    @Test
    fun `toe flexure row values the scheduled toe bars and names the minimum as the governor`() {
        val r = ecpReportCase()
        // Hand, same Eq 4-9 section as the heel (toeD = 400 - 50 - 8 = 342): As,min = 961.875 mm2/m.
        // Triangular bearing (qmax = 178.43 kPa, qmin = 0) gives Mu = 42.82 kNm/m and As(Mu) = 366.10 < 961.875,
        // so the minimum governs; selectBars on 961.875 gives 2 bars of 25 mm = 981.7477.
        val toe = r.safetyChecks.first { it.name == "Toe Flexure" }
        assertEquals(961.875, toe.limit, 0.01)
        assertEquals(981.75, toe.value, 0.01)
        assertEquals("mm\u00B2/m", toe.unit)
        assertTrue("981.75 provided >= 961.875 required", toe.isSafe)
        val step9 = r.calculationSteps.first { it.stepNumber == 9 }
        assertEquals(com.civileg.app.domain.entities.StepStatus.CHECK_PASS, step9.status)
        assertTrue("the step names the governor", step9.formulaWithValues.contains("minimum steel governs"))
        assertTrue("the step prints the scheduled bars (font-safe)", step9.formulaWithValues.contains("2\u00D825"))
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
            // A check that did not run is a state, not a warning: the row says so in its own flag and the card
            // prints it in place of a result. WARNING means a result that needs attention, which this is not.
            assertTrue("the step carries the did-not-run state ($c)", step7.notAssessed)
            assertTrue("the row is a did-not-run row ($c)", step7.isNotRun)
            assertNotEquals("not a warning about a result ($c)",
                com.civileg.app.domain.entities.StepStatus.WARNING, step7.status)
            assertTrue("no anchorage row outside ECP", r.safetyChecks.none { it.name == "Stem Anchorage" })
        }
    }
}
