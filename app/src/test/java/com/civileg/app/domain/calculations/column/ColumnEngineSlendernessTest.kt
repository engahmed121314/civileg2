package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.SlendernessClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ECP slenderness verdict as designColumn produces it, entered through designColumn itself.
 *
 * Every number here is read from the scan: Table 6-7 (short limit), Table 6-8 (upper limit),
 * Eq 6-33 / 6-34 with Ho the clear height (6-4-5-1). The point of the class is that the ENGINE owns the verdict:
 * the limits, the lambda and the band come from SlendernessClassifier, which takes them from EcpColumnRules, and the
 * assessed flag comes from the two inputs the engine was given, not from a page.
 */
class ColumnEngineSlendernessTest {

    private val engine = testCalculatorEngine()

    private fun design(
        width: Double = 400.0,
        depth: Double = 400.0,
        pu: Double = 1500.0,
        clearHeight: Double = 10000.0,
        isCircular: Boolean = true,
        bracing: ColumnBracing? = ColumnBracing.Braced,
        alpha1: Double? = 1.0,
        alpha2: Double? = 1.0
    ): CalculatorEngine.ColumnResult = engine.designColumn(
        width = width, depth = depth, pu = pu, fcu = 30.0, fy = 420.0, code = DesignCode.ECP,
        isCircular = isCircular, clearHeight = clearHeight,
        bracing = bracing, alpha1 = alpha1, alpha2 = alpha2
    )

    private fun slendernessRow(r: CalculatorEngine.ColumnResult) =
        r.safetyChecks.firstOrNull { it.name == "Slenderness" }

    private fun ceilingRow(r: CalculatorEngine.ColumnResult) =
        r.safetyChecks.firstOrNull { it.name.startsWith("Slender upper limit") }

    // ── Table 6-7 / Table 6-8 selected by shape and by bracing, through one call ──

    @Test
    fun limitsComeFromOneSelection() {
        assertEquals(15.0, EcpColumnRules.slendernessLimits(braced = true, circular = false).shortLimit, 0.0)
        assertEquals(30.0, EcpColumnRules.slendernessLimits(braced = true, circular = false).maxLimit, 0.0)
        assertEquals(10.0, EcpColumnRules.slendernessLimits(braced = false, circular = false).shortLimit, 0.0)
        assertEquals(23.0, EcpColumnRules.slendernessLimits(braced = false, circular = false).maxLimit, 0.0)
        assertEquals(12.0, EcpColumnRules.slendernessLimits(braced = true, circular = true).shortLimit, 0.0)
        assertEquals(25.0, EcpColumnRules.slendernessLimits(braced = true, circular = true).maxLimit, 0.0)
        assertEquals(8.0, EcpColumnRules.slendernessLimits(braced = false, circular = true).shortLimit, 0.0)
        assertEquals(18.0, EcpColumnRules.slendernessLimits(braced = false, circular = true).maxLimit, 0.0)
    }

    /** D400, braced, alpha 1/1: He = 0.8 Ho = 8000 mm, lambda_D = 20, so Table 6-7 gives 12 and Table 6-8 gives 25. */
    @Test
    fun d400BracedTakesTheCircularPair() {
        val r = design()
        assertTrue(r.slendernessAssessed)
        assertEquals(8000.0, r.slendernessEffectiveLengthMm, 1e-6)
        assertEquals(20.0, r.slenderness, 1e-9)
        assertEquals(SlendernessClass.Slender, r.slendernessClass)
        assertTrue(r.isSlender)
        assertEquals(12.0, slendernessRow(r)!!.limit, 0.0)
        assertFalse(slendernessRow(r)!!.isSafe)
        assertEquals(25.0, ceilingRow(r)!!.limit, 0.0)
        assertTrue(ceilingRow(r)!!.isSafe)
    }

    /** The rectangular section takes 15 and 30, not the circular pair: 400x600 at He = 6400 gives lambda_t = 16. */
    @Test
    fun rectangularBracedTakesTheRectangularPair() {
        val r = design(width = 400.0, depth = 600.0, clearHeight = 8000.0, isCircular = false)
        assertEquals(6400.0, r.slendernessEffectiveLengthMm, 1e-6)
        assertEquals(16.0, r.slenderness, 1e-9)
        assertEquals(SlendernessClass.Slender, r.slendernessClass)
        assertEquals(15.0, slendernessRow(r)!!.limit, 0.0)
        assertEquals(30.0, ceilingRow(r)!!.limit, 0.0)
    }

    /** Unbraced: Eq 6-34 gives He = 1.3 Ho at alpha 1/1, and Table 6-8 becomes 18, which lambda_D = 32.5 exceeds. */
    @Test
    fun d400UnbracedTakesTheLowerPairAndTheCeilingStopsTheDesign() {
        val r = design(bracing = ColumnBracing.Unbraced)
        assertEquals(13000.0, r.slendernessEffectiveLengthMm, 1e-6)
        assertEquals(32.5, r.slenderness, 1e-9)
        assertEquals(SlendernessClass.NotPermitted, r.slendernessClass)
        assertEquals(8.0, slendernessRow(r)!!.limit, 0.0)
        assertEquals(18.0, ceilingRow(r)!!.limit, 0.0)
        assertFalse(ceilingRow(r)!!.isSafe)
        assertFalse("a column above Table 6-8 is not permitted, so the design cannot pass", r.isSafe)
        assertTrue(r.warnings.any { it.contains("Table 6-9-أ") })
    }

    // ── He from Eq 6-33 / 6-34, Ho the clear height ──

    @Test
    fun unbracedEffectiveLengthFollowsEq6_34() {
        // alpha 1 and 10: heA = Ho (1 + 0.15 x 11) = 2.65 Ho, heB = Ho (2 + 0.3 x 1) = 2.3 Ho, not below Ho -> 2.3 Ho.
        val r = design(clearHeight = 2500.0, bracing = ColumnBracing.Unbraced, alpha1 = 1.0, alpha2 = 10.0)
        assertEquals(5750.0, r.slendernessEffectiveLengthMm, 1e-6)
        assertEquals(14.375, r.slenderness, 1e-9)
        assertEquals(SlendernessClass.Slender, r.slendernessClass)
    }

    @Test
    fun bracedEffectiveLengthIsNotAboveHo() {
        // alpha 10 and 10: Eq 6-33a gives Ho (0.7 + 0.05 x 20) = 1.70 Ho and 6-33b gives Ho (0.85 + 0.05 x 10) = 1.35 Ho;
        // the smaller governs and both are above Ho, and Eq 6-33 prints each <= H0 (clause 6-4-5-1), so He is Ho = 10000 mm.
        val r = design(alpha1 = 10.0, alpha2 = 10.0)
        assertEquals(10000.0, r.slendernessEffectiveLengthMm, 1e-6)
        assertEquals(25.0, r.slenderness, 1e-9)
        // 25 is the ceiling itself, and Table 6-8 is "not above", so the column is still within it.
        assertEquals(SlendernessClass.Slender, r.slendernessClass)
        assertTrue(ceilingRow(r)!!.isSafe)
    }

    // ── A missing input is refused with the input named, and no result is issued ──

    @Test
    fun missingBracingIsRefusedAndTheRefusalNamesTheInput() {
        // The bracing condition decides the effective length, so it is the engineer's input and never a default: a missing
        // one used to be computed as braced with He = Ho, which shortens He, lowers lambda and raises the capacity the
        // sheet reports. The engine refuses now, and the refusal names what is missing instead of issuing a result.
        val e = org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { design(bracing = null) }
        val message = e.message ?: ""
        assertTrue("the refusal names the bracing condition", message.contains("bracing condition (braced / unbraced)"))
        assertTrue("and says no default is taken for it", message.contains("no default is taken for it"))
    }

    @Test
    fun missingEndConditionIsRefusedAndTheRefusalNamesIt() {
        // Eq 6-33 / 6-34 cannot be evaluated without both alpha values, and the end condition is the engineer's answer,
        // not the engine's: a missing one is refused with the input named, and no result is issued.
        val e = org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { design(alpha1 = null, alpha2 = null) }
        val message = e.message ?: ""
        assertTrue(
            "the refusal names the end condition",
            message.contains("the end condition (fixed/fixed, fixed/pinned or pinned/pinned)")
        )
        assertTrue("and says no default is taken for it", message.contains("no default is taken for it"))
    }

    // ── The calculation sheet prints the ECP basis, not the ACI formula ──

    @Test
    fun calculationSheetPrintsHeOverTAndTheBand() {
        val r = design()
        val step = r.calculationSteps.first { it.stepNumber == 5 }
        assertTrue(step.formula, step.formula.contains("He / t"))
        assertTrue(step.formulaWithValues, step.formulaWithValues.contains("8000/400"))
        assertTrue(step.formulaWithValues, step.formulaWithValues.contains("Table 6-8 ceiling 25"))
        assertTrue(step.result, step.result.contains("Slender"))
    }

    @Test
    fun theCalculationSheetExistsOnlyWhenBothInputsAreEntered() {
        // The sheet used to be issued with an assumption written on it ("checked as braced"). There is no sheet without the
        // two inputs now, and with them the step states the He it used and claims no assumption at all.
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { design(bracing = null) }
        val r = design()
        val step = r.calculationSteps.first { it.stepNumber == 5 }
        assertTrue("the step prints the He it used", step.formulaWithValues.contains("λ = He/t"))
        assertFalse(
            "and claims no assumption was taken",
            step.formulaWithValues.contains("checked as braced") || step.result.contains("checked as braced")
        )
        assertTrue("the result is a result, not a blank", step.result.contains("Slender"))
    }

    // ── 6-4-1 (ج): a small axial load exempts the column from both tables ──

    @Test
    fun smallAxialExemptionSkipsBothTablesAndSaysSo() {
        // 0.04 fcu Ac = 0.04 x 30 x 125664 = 150.8 kN, and Pu here is about 54 kN.
        val r = design(pu = 10.0)
        assertTrue(r.slendernessAssessed)
        assertFalse(r.isSlender)
        assertEquals(SlendernessClass.Short, r.slendernessClass)
        assertTrue(r.warnings.any { it.contains("6-4-1") })
    }
}
