package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.HordiDeemedToSatisfy
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.ecp.ECPHordiSlabDesign
import com.civileg.app.domain.calculations.sbc.SBCJoistSlab
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.SlabDesignResult
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.calculations.noteValueAfter
import org.junit.Assert.*
import org.junit.Test

/** ECP 203-2025 Table 4-10: values DIVIDED by 0.40 + fy/700 (note b). */
class HordiVerdictAndDeflectionTest {
    private val ss = SlabSupportCondition.SIMPLY_SUPPORTED
    private val ordinary = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS

    private fun limitOf(summary: String): Double =
        Regex("limit ([0-9.]+)").find(summary)!!.groupValues[1].toDouble()

    @Test fun `ribbed simply supported limit divides by Eq 4-81 at fy 240 420 500`() {
        // t = 250, span chosen only to read the printed limit from the summary.
        val r240 = HordiDeemedToSatisfy.ecp(4000.0, 250.0, 240.0, ss, ordinary)
        val r420 = HordiDeemedToSatisfy.ecp(4000.0, 250.0, 420.0, ss, ordinary)
        val r500 = HordiDeemedToSatisfy.ecp(4000.0, 250.0, 500.0, ss, ordinary)
        assertEquals(20.0 / (0.40 + 240.0 / 700.0), limitOf(r240.summary), 0.06) // 26.9
        assertEquals(20.0, limitOf(r420.summary), 0.06)
        assertEquals(20.0 / (0.40 + 500.0 / 700.0), limitOf(r500.summary), 0.06) // 17.9
        assertTrue(r240.assessed && r420.assessed && r500.assessed)
    }

    @Test fun `boundary ratio passes at limit and fails just above for fy 500`() {
        // limit 17.95 -> t 250 -> span 4487 mm passes, 4500 mm fails
        assertTrue(HordiDeemedToSatisfy.ecp(4487.0, 250.0, 500.0, ss, ordinary).safe)
        assertFalse(HordiDeemedToSatisfy.ecp(4500.0, 250.0, 500.0, ss, ordinary).safe)
    }

    @Test fun `fy above 500 is not assessed`() {
        val r = HordiDeemedToSatisfy.ecp(4000.0, 250.0, 520.0, ss, ordinary)
        assertFalse(r.assessed)
    }

    private fun ecp(moment: Double, shear: Double, span: Double, support: SlabSupportCondition,
                    loading: DeflectionLoadingApplicability, bond: BarBondClass) =
        ECPHordiSlabDesign().designHordiSlab(
            30.0, 400.0, 150.0, 600.0, 250.0, 50.0, span, moment, shear, LoadCombination.DEAD_LIVE,
            barBondClass = bond, supportCondition = support, loadingApplicability = loading)

    @Test fun `all inputs declared and passing is COMPLETE`() {
        val r = ecp(10.0, 5.0, 4000.0, ss, ordinary, BarBondClass.DEFORMED)
        assertEquals(HordiVerdict.Kind.COMPLETE, HordiVerdict.classify(r).kind)
    }

    @Test fun `T-section delta makes span 4500 over t 250 a deflection FAIL`() {
        // 4500/250 = 18.0 > 20.59 x 0.80 (b/B = 150/600 = 0.25, Fig 4-32, Table 4-10 note هـ) = 16.47
        val r = ecp(10.0, 5.0, 4500.0, ss, ordinary, BarBondClass.DEFORMED)
        val v = HordiVerdict.classify(r)
        assertEquals(HordiVerdict.Kind.FAIL, v.kind)
        // The verdict must carry the same three numbers as the engine sentence, read from the one reason that
        // names the adjusted limit, not from two fragments that could come from different reasons.
        val reason = v.failReasons.first { it.contains("adjusted limit ") && it.contains("delta ") }
        assertEquals(0.800, noteValueAfter(reason, "delta "), 0.0005)
        assertEquals(16.47, noteValueAfter(reason, "adjusted limit "), 0.005)
    }

    @Test fun `unknown deflection exemption is INCOMPLETE and never safe`() {
        val r = ecp(10.0, 5.0, 4000.0, SlabSupportCondition.UNSPECIFIED, ordinary, BarBondClass.DEFORMED)
        assertFalse(r.isSafe)
        val v = HordiVerdict.classify(r)
        assertEquals(HordiVerdict.Kind.INCOMPLETE, v.kind)
        assertTrue(v.inputsNeeded.isNotEmpty())
        val u = ecp(10.0, 5.0, 4000.0, ss, DeflectionLoadingApplicability.UNDECLARED, BarBondClass.DEFORMED)
        assertFalse(u.isSafe)
        assertEquals(HordiVerdict.Kind.INCOMPLETE, HordiVerdict.classify(u).kind)
    }

    @Test fun `unknown bond class is INCOMPLETE not FAIL`() {
        val r = ecp(10.0, 5.0, 4000.0, ss, ordinary, BarBondClass.UNKNOWN)
        assertFalse(r.isSafe)
        assertEquals(HordiVerdict.Kind.INCOMPLETE, HordiVerdict.classify(r).kind)
    }

    @Test fun `failed check outranks incomplete when inputs are also missing`() {
        // shear far above concrete-only capacity AND bond unknown AND support unspecified
        val r = ecp(10.0, 500.0, 4000.0, SlabSupportCondition.UNSPECIFIED, ordinary, BarBondClass.UNKNOWN)
        val v = HordiVerdict.classify(r)
        assertEquals(HordiVerdict.Kind.FAIL, v.kind)
        assertTrue(v.failReasons.isNotEmpty())
        assertTrue(v.failReasons.none { it.startsWith("Enter the inputs for the deflection check") || it.startsWith("Bar surface/bond class UNKNOWN") })
    }

    @Test fun `SBC joist path with unspecified support is not safe`() {
        val r = SBCJoistSlab().designHordiSlab(
            fcu = 30.0, fy = 420.0, ribWidth = 150.0, ribSpacing = 600.0,
            totalThickness = 250.0, toppingThickness = 60.0, span = 4.0,
            designMoment = 5.0, designShear = 5.0, loadCombination = LoadCombination.DEAD_LIVE,
            supportCondition = SlabSupportCondition.UNSPECIFIED, loadingApplicability = ordinary)
        assertFalse(r.serviceabilityAssessed)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.startsWith("Deflection check needs the support condition and loading") })
    }

    @Test fun `the engine marks its own missing-input warnings on the result`() {
        val r = SBCJoistSlab().designHordiSlab(
            fcu = 30.0, fy = 420.0, ribWidth = 150.0, ribSpacing = 600.0,
            totalThickness = 250.0, toppingThickness = 60.0, span = 4.0,
            designMoment = 5.0, designShear = 5.0, loadCombination = LoadCombination.DEAD_LIVE,
            supportCondition = SlabSupportCondition.UNSPECIFIED, loadingApplicability = ordinary)
        // The check that could not run says so on its own result; no reader re-reads its prose.
        val missing = r.missingInputWarnings
        assertNotNull(missing)
        assertEquals(1, missing!!.size)
        assertTrue(missing.single() in r.warnings)
        val v = HordiVerdict.classify(r)
        assertEquals(HordiVerdict.Kind.INCOMPLETE, v.kind)
        assertTrue(v.failReasons.isEmpty())
    }

    @Test fun `a missing-input warning is never listed as a fail reason`() {
        val missing = "Enter the inputs for the deflection check: support condition UNSPECIFIED"
        val res = SlabDesignResult(
            requiredReinforcement = 300.0, providedReinforcement = 200.0, barDiameter = 12.0,
            barSpacing = 150.0, minThickness = 250.0, shearCapacity = 20.0, isSafe = false,
            utilizationRatio = 1.5, warnings = listOf(missing, "Flexural capacity insufficient"),
            bondClassAssessed = true, barBondClass = BarBondClass.DEFORMED,
            serviceabilityAssessed = false, assessedFailure = true,
            missingInputWarnings = listOf(missing))
        val v = HordiVerdict.classify(res)
        assertEquals(HordiVerdict.Kind.FAIL, v.kind)
        assertEquals(listOf("Flexural capacity insufficient"), v.failReasons)
    }

    @Test fun `a FAIL whose warnings are all missing-input sentences still names a reason`() {
        // On master the prefix scan classified "NOT MET with the assumed 50 mm topping" as a missing
        // input, so a real topping failure reached the page as FAIL with nothing under it. The engine
        // now names the checks that failed, and classify() reads that list, so a name survives even
        // when a warning carrying the same text is also listed among the missing inputs.
        val topping = "SBC 304-CR-2018 9.8.3.1: topping 40 mm is below the 50 mm minimum"
        val missing = listOf(
            "Bar surface/bond class UNKNOWN - flexural capacity uses the plain-bar estimate",
            "Deflection not assessed: support condition and loading were not declared"
        )
        val res = SlabDesignResult(
            requiredReinforcement = 1200.0, providedReinforcement = 1100.0, barDiameter = 12.0,
            barSpacing = 150.0, minThickness = 250.0, shearCapacity = 80.0, isSafe = false,
            utilizationRatio = 1.09, warnings = missing + topping,
            bondClassAssessed = true, barBondClass = BarBondClass.DEFORMED,
            serviceabilityAssessed = true, assessedFailure = true,
            missingInputWarnings = missing + topping,
            failedCheckReasons = listOf(topping))
        val v = HordiVerdict.classify(res)
        assertEquals(HordiVerdict.Kind.FAIL, v.kind)
        assertEquals(listOf(topping), v.failReasons)
    }

    @Test fun `an engine names the check that failed`() {
        // The deflection failure above is produced by the engine itself: the reason it reports is the
        // engine's own sentence, and it is the same list the verdict reads.
        val r = ecp(10.0, 5.0, 4500.0, ss, ordinary, BarBondClass.DEFORMED)
        val v = HordiVerdict.classify(r)
        assertEquals(HordiVerdict.Kind.FAIL, v.kind)
        assertTrue(r.failedCheckReasons!!.isNotEmpty())
        assertEquals(r.failedCheckReasons!!, v.failReasons)
        assertEquals(16.47, noteValueAfter(v.failReasons.first { it.contains("adjusted limit ") }, "adjusted limit "), 0.005)
    }

    @Test fun `a legacy JSON payload that recorded a failure still reads FAIL`() {
        // Design.results is Gson JSON of the result (DesignRepository). A payload written before
        // serviceabilityCodeAcceptance existed carries no such key, so the field reads back null and the
        // verdict must keep the meaning it had when it was written: a design that said FAIL yesterday
        // cannot say INCOMPLETE today because a later field was added to the class.
        val legacyJson = """
            {"requiredReinforcement":300.0,"providedReinforcement":200.0,"barDiameter":12.0,
             "barSpacing":150.0,"minThickness":250.0,"shearCapacity":20.0,"isSafe":false,
             "utilizationRatio":1.5,"warnings":["Flexural capacity insufficient"],
             "codeNotes":[],"bondClassAssessed":true,"barBondClass":"DEFORMED",
             "serviceabilityAssessed":true}
        """.trimIndent()
        val res = com.google.gson.Gson().fromJson(legacyJson, SlabDesignResult::class.java)
        assertNull("the payload predates the field, so it must read back as unknown", res.serviceabilityCodeAcceptance)
        val v = HordiVerdict.classify(res)
        assertEquals(HordiVerdict.Kind.FAIL, v.kind)
        assertEquals(listOf("Flexural capacity insufficient"), v.failReasons)
    }

    @Test fun `a legacy result without the field still classifies`() {
        val res = SlabDesignResult(
            requiredReinforcement = 300.0, providedReinforcement = 200.0, barDiameter = 12.0,
            barSpacing = 150.0, minThickness = 250.0, shearCapacity = 20.0, isSafe = false,
            utilizationRatio = 1.5, warnings = listOf("Flexural capacity insufficient"),
            bondClassAssessed = true, barBondClass = BarBondClass.DEFORMED,
            serviceabilityAssessed = true, assessedFailure = null)
        val v = HordiVerdict.classify(res)
        assertEquals(HordiVerdict.Kind.FAIL, v.kind)
        assertEquals(listOf("Flexural capacity insufficient"), v.failReasons)
    }
}
