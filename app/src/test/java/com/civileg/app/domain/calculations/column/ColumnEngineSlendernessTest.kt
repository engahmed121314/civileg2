// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
        assertEquals(20.0, r.slenderness!!, 1e-9)
        assertEquals(SlendernessClass.Slender, r.slendernessClass)
        assertTrue(r.isSlender)
        assertEquals(12.0, slendernessRow(r)!!.limit, 0.0)
        assertFalse(slendernessRow(r)!!.isSafe)
        assertEquals(25.0, ceilingRow(r)!!.limit, 0.0)
        assertTrue(ceilingRow(r)!!.isSafe)
    }

    /**
     * The rectangular section takes 15 and 30, not the circular pair.
     *
     * Two ratios are formed. In plane, Eq 6-33 gives He = 0.8 Ho = 6400 mm on the 600 mm depth: 10.67. Out of plane
     * nothing is declared, so He there is the member's own 8000 mm on the 400 mm width: 20.0. The larger governs, and
     * this row reports the governing one, so the number is 20.0 and not the in-plane 10.67.
     */
    @Test
    fun rectangularBracedTakesTheRectangularPair() {
        val r = design(width = 400.0, depth = 600.0, clearHeight = 8000.0, isCircular = false)
        assertEquals(6400.0, r.slendernessEffectiveLengthMm, 1e-6)
        // Ruled 17 Dec: an undeclared out-of-plane direction uses the full member length, and a longer effective length
        // errs conservative. 8000/400 = 20.0 out of plane therefore governs over 6400/600 = 10.67 in plane. This
        // assertion used to read 16.0, which was the single ratio on the smaller side before the two-axis pair.
        assertEquals(
            "out of plane governs: He 8000 mm on the 400 mm width gives 20.0, against the in-plane He 6400 mm on the " +
                "600 mm depth giving 10.67. An undeclared out-of-plane effective length is the full member length " +
                "(17 Dec ruling), which is conservative.",
            20.0, r.slenderness!!, 1e-9
        )
        assertEquals(SlendernessClass.Slender, r.slendernessClass)
        assertEquals(15.0, slendernessRow(r)!!.limit, 0.0)
        assertEquals(30.0, ceilingRow(r)!!.limit, 0.0)
    }

    /** Unbraced: Eq 6-34 gives He = 1.3 Ho at alpha 1/1, and Table 6-8 becomes 18, which lambda_D = 32.5 exceeds. */
    @Test
    fun d400UnbracedTakesTheLowerPairAndTheCeilingStopsTheDesign() {
        val r = design(bracing = ColumnBracing.Unbraced)
        assertEquals(13000.0, r.slendernessEffectiveLengthMm, 1e-6)
        assertEquals(32.5, r.slenderness!!, 1e-9)
        assertEquals(SlendernessClass.NotPermitted, r.slendernessClass)
        assertEquals(8.0, slendernessRow(r)!!.limit, 0.0)
        assertEquals(18.0, ceilingRow(r)!!.limit, 0.0)
        assertFalse(ceilingRow(r)!!.isSafe)
        assertFalse("a column above Table 6-8 is not permitted, so the design cannot pass", r.isSafe)
        assertTrue(r.warnings.any { it.contains("Table 6-9-a") })
    }

    // ── He from Eq 6-33 / 6-34, Ho the clear height ──

    @Test
    fun unbracedEffectiveLengthFollowsEq6_34() {
        // alpha 1 and 10: heA = Ho (1 + 0.15 x 11) = 2.65 Ho, heB = Ho (2 + 0.3 x 1) = 2.3 Ho, not below Ho -> 2.3 Ho.
        val r = design(clearHeight = 2500.0, bracing = ColumnBracing.Unbraced, alpha1 = 1.0, alpha2 = 10.0)
        assertEquals(5750.0, r.slendernessEffectiveLengthMm, 1e-6)
        assertEquals(14.375, r.slenderness!!, 1e-9)
        assertEquals(SlendernessClass.Slender, r.slendernessClass)
    }

    @Test
    fun bracedEffectiveLengthIsNotAboveHo() {
        // alpha 10 and 10: heB = Ho (0.85 + 0.5) = 1.35 Ho, which is above Ho, and Eq 6-33 does not allow that.
        val r = design(alpha1 = 10.0, alpha2 = 10.0)
        assertEquals(10000.0, r.slendernessEffectiveLengthMm, 1e-6)
        assertEquals(25.0, r.slenderness!!, 1e-9)
        // 25 is the ceiling itself, and Table 6-8 is "not above", so the column is still within it.
        assertEquals(SlendernessClass.Slender, r.slendernessClass)
        assertTrue(ceilingRow(r)!!.isSafe)
    }

    // ── The row is not assessed when an input is missing, and the design is refused rather than assumed ──

    @Test
    fun missingBracingRefusesTheDesignAndTheRowsSayTheCheckDidNotRun() {
        val r = design(bracing = null)
        assertFalse(r.slendernessAssessed)
        assertEquals(ColumnSlendernessInputs.KEY_BRACING, r.slendernessNotAssessedInputs)
        // The rows are printed: a row that vanishes leaves the reader unable to see what was not checked.
        val slenderness = slendernessRow(r)
        val ceiling = ceilingRow(r)
        assertNotNull(slenderness)
        assertNotNull(ceiling)
        assertTrue("the Slenderness row says the check did not run", slenderness!!.notAssessed)
        assertTrue("and so does the Table 6-8 row", ceiling!!.notAssessed)
        assertTrue(
            "the reason names the missing input and what it is for",
            slenderness.reason.orEmpty().contains("bracing condition") &&
                slenderness.reason.orEmpty().contains("effective length")
        )
        // Nothing is claimed on a length that was not formed, and nothing reads as a pass.
        assertFalse("no verdict on a column that was not checked", r.isSlender)
        assertFalse(r.isSafe)
        assertFalse("never a pass", slenderness.isSafe)
        assertTrue(
            "the warning says the column was not designed, in plain words",
            r.warnings.any { it.startsWith("Not designed:") && it.contains("bracing condition") }
        )
        assertTrue(
            "no NOT ASSESSED wording on the page",
            r.warnings.none { it.contains("NOT ASSESSED") || it.contains("not assessed", ignoreCase = true) }
        )
    }

    @Test
    fun missingEndConditionLeavesTheRowUnassessedAndNamesIt() {
        val r = design(alpha1 = null, alpha2 = null)
        assertFalse(r.slendernessAssessed)
        assertEquals(ColumnSlendernessInputs.KEY_END_CONDITION, r.slendernessNotAssessedInputs)
        assertNotNull(slendernessRow(r))
        // The steel is still computed: the refusal withholds the verdict, not the section.
        assertTrue(r.reinforcementArea > 0.0)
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
    fun theCalculationSheetDoesNotClaimABasisItDidNotUse() {
        val r = design(bracing = null)
        val step = r.calculationSteps.first { it.stepNumber == 5 }
        assertTrue("the step says which input is missing", step.formulaWithValues.contains("bracing condition"))
        assertTrue("and what it is for", step.formulaWithValues.contains("effective length"))
        assertTrue("the result is a refusal, not a number", step.result.startsWith("Not designed"))
        assertFalse(
            "no lambda printed as this column's own",
            step.formulaWithValues.contains("λ = He/t = ")
        )
        assertTrue(
            "and no assumed basis claimed anywhere",
            !step.result.contains("checked as braced") && !step.formulaWithValues.contains("checked as braced")
        )
    }

    // ── A row that did not run carries no band and no ratio ──

    /**
     * The defect: the band was filled in with Short when nothing was formed, so the table printed "Slenderness Class:
     * Short" beside "Slenderness Ratio: not computed". A band is a verdict, and a verdict needs a ratio. Null is the
     * only honest value here, and 0.0 for the ratio is the same fabrication one field over.
     */
    @Test
    fun aRefusedRowCarriesNoRatioAndNoBand() {
        val r = design(bracing = null)
        assertFalse(r.slendernessAssessed)
        assertNull("no ratio was formed, so there is no number", r.slenderness)
        assertNull("and no band to print beside it", r.slendernessClass)
        assertFalse("and nothing slender to magnify", r.isSlender)
        // The row itself stays: the reader has to see that the check exists and did not run.
        assertNotNull("the slenderness row is still printed", slendernessRow(r))
        assertTrue("as a row that did not run", slendernessRow(r)!!.notAssessed)
    }

    /** The same call with the inputs entered still produces both, so the nulls above come from the refusal. */
    @Test
    fun anEnteredRowStillCarriesItsRatioAndBand() {
        val r = design(bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0)
        assertNotNull(r.slenderness)
        assertNotNull(r.slendernessClass)
    }

    // ── The calculation sheet says the same thing the row does ──

    /**
     * The sheet printed "Short column: at or below the Table 6-7 limit" for an exempt member whose lambda is above that
     * limit: a claim about a limit the clause had already taken out of force. The step now prints the clause and adds no
     * slenderness effect, and it is not a pass, because nothing was compared.
     */
    @Test
    fun theSheetGivesAnExemptColumnTheClauseNotAVerdict() {
        val r = design(pu = 10.0)
        val step = r.calculationSteps.first { it.stepNumber == 5 }
        assertTrue("the clause that took the column out: ${step.result}", step.result.contains("6-4-1"))
        assertFalse("no Table 6-7 comparison claimed: ${step.result}", step.result.contains("Short column"))
        assertFalse("and no slenderness effect: ${step.result}", step.result.contains("Slender"))
        assertFalse("an exempt check is not a pass", step.isPass)
    }

    // ── 6-4-1 (ج): a small axial load exempts the column from both tables ──

    @Test
    fun smallAxialExemptionSkipsBothTablesAndSaysSo() {
        // 0.04 fcu Ac = 0.04 x 30 x 125664 = 150.8 kN, and Pu here is about 54 kN.
        val r = design(pu = 10.0)
        assertTrue(r.slendernessAssessed)
        assertFalse(r.isSlender)
        // 6-4-1 (ج) takes the member out of Tables 6-7 and 6-8, so there is no band to print. Short was a position on a
        // scale that was never applied, and the mildest-looking one.
        assertNull("an exempt member carries no band", r.slendernessClass)
        // The ratio itself is real and stays: the page prints it for information only.
        assertNotNull("the ratio is still computed", r.slenderness)
        // The exemption travels as the two numbers that prove it, so the page can print the clause and the margin.
        val exempt = r.slendernessExempt
        assertNotNull("the exemption is reported", exempt)
        assertEquals(150.8, exempt!!.limitKn, 0.1)
        assertTrue("and the load it is measured against", exempt.puKn > 0.0 && exempt.puKn < exempt.limitKn)
        assertTrue(r.warnings.any { it.contains("6-4-1") })
    }
}
