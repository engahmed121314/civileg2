package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.HordiPolicyAssertions
import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.utils.HordiVerdict
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.*
import org.junit.Test

/** Callable ACIJoistSlab path: unknown deflection conditions never yield SAFE. */
class ACIJoistSlabTest {
    private fun design(
        span: Double,
        support: SlabSupportCondition,
        loading: DeflectionLoadingApplicability,
        shear: Double = 15.0
    ) =
        ACIJoistSlab().designHordiSlab(
            fcu = 30.0, fy = 420.0, ribWidth = 150.0, ribSpacing = 600.0,
            totalThickness = 250.0, toppingThickness = 60.0, span = span,
            designMoment = 5.0, designShear = shear, loadCombination = LoadCombination.DEAD_LIVE,
            supportCondition = support, loadingApplicability = loading)

    private val ordinary = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS

    @Test fun `unspecified support is not safe and asks for the missing input`() {
        val r = design(3000.0, SlabSupportCondition.UNSPECIFIED, ordinary)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.startsWith("Deflection check needs the support condition and loading") })
        assertEquals(false, r.assessedFailure) // missing input, not a failed check
    }

    @Test fun `undeclared loading is not safe and asks for the missing input`() {
        val r = design(3000.0, SlabSupportCondition.SIMPLY_SUPPORTED, DeflectionLoadingApplicability.UNDECLARED)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.startsWith("Deflection check needs the support condition and loading") })
    }

    @Test fun `declared passing deflection check fails nothing on the checks this engine performs`() {
        // span 3000 mm: l/h = 3000/250 = 12 <= 16 (simply supported, fy 420)
        val r = design(3000.0, SlabSupportCondition.SIMPLY_SUPPORTED, ordinary)
        assertTrue(r.warnings.none { it.startsWith("Deflection check needs") })
        assertTrue(r.warnings.none { it.contains("NOT ASSESSED") })
        // Shear row, ACI 318M-14 22.5.5.1 at Nu = 0: f'c = 24, λ = 1.0, bw = 150, d = 211 ->
        // Vc = 0.17 x sqrt(24) x 150 x 211 / 1000 = 26.359 kN, x 1.1 (9.8.1.5) = 28.995 kN,
        // x phi 0.75 (Table 21.2.1) = 21.746 kN. Vu 15 kN passes.
        assertEquals(21.746141, r.shearCapacity, 1e-5)
        HordiPolicyAssertions.assertGeometryIsTheVerdict(r,
            "l/h 12 against 16, and every check this engine performs passes")
        assertEquals(false, r.assessedFailure)
        // Hand case: fc' = 0.8 x 30 = 24 MPa, d = 250 - 25 - 8 - 12/2 = 211 mm (cover 25, link 8, bar 12),
        // b = 600 mm, bw = 150 mm.
        // As,min = greater of 0.25*sqrt(24)/420 and 1.4/420, times bw*d = 0.0033333 x 150 x 211 = 105.5 mm2,
        // and it governs over the flexural 60.7 mm2. Two phi12 = 226.19: the layout refuses a
        // single-bar row, so the smallest arrangement this rib takes is 2 x phi12.
        assertEquals(105.5, r.requiredReinforcement, 0.05)
        assertEquals(226.19, r.providedReinforcement, 0.05)
        assertEquals(105.5 / (2 * Math.PI * 6.0 * 6.0), r.utilizationRatio, 1e-6)
    }

    @Test fun `shear boundary sits on the 22-5-5-1 capacity and gates isSafe`() {
        // The same section: phi*Vc = 21.746141 kN. Just below passes, just above fails and is reported.
        val below = design(3000.0, SlabSupportCondition.SIMPLY_SUPPORTED, ordinary, shear = 21.746)
        assertTrue(below.warnings.none { it.startsWith("Shear:") })
        assertEquals(false, below.assessedFailure)
        HordiPolicyAssertions.assertGeometryIsTheVerdict(below, "Vu 21.746 kN sits just under phiVc")

        val above = design(3000.0, SlabSupportCondition.SIMPLY_SUPPORTED, ordinary, shear = 21.747)
        assertFalse(above.isSafe)
        assertEquals(true, above.assessedFailure)
        assertTrue(above.warnings.any { it.startsWith("Shear:") && it.contains("22.5.5.1") })
        // The note carries the clause chain the row is written from, with no page reference.
        assertTrue(above.codeNotes.any { it.contains("22.5.5.1 at Nu = 0") && it.contains("9.8.1.5") && it.contains("Table 21.2.1") })
    }

    @Test fun `a 6 m rib meets the 9_8 geometry and its deflection is not assessed`() {
        // span 6000 mm on a 250 mm rib: l/h = 24, which used to fail Table 9.3.1.1. 9.3.1.1's subject is beams and
        // 9.8 gives a joist no span/depth rule, so the ratio was never this member's check; 24.2.1 and 24.2.2 require
        // a calculated deflection and this page does not make one. Was:
        //     assertFalse(r.isSafe)
        //     assertTrue(r.warnings.any { it.contains("Deflection deemed-to-satisfy FAILED") })
        //     assertEquals(true, r.assessedFailure)
        val r = design(6000.0, SlabSupportCondition.SIMPLY_SUPPORTED, ordinary)
        assertFalse("the member is not safe on a deflection that was not assessed", r.isSafe)
        assertFalse("nothing failed, so assessedFailure must not be true", r.assessedFailure ?: false)
        val sentence = (r.codeNotes + r.warnings).firstOrNull { it.contains("24.2.1") }
        assertTrue(
            "the page must state the deflection it does not assess. notes: ${r.codeNotes} warnings: ${r.warnings}",
            sentence != null
        )
        assertTrue("it names 24.2.2 as well: $sentence", sentence!!.contains("24.2.2"))
        assertTrue("it states the geometry it did check: $sentence", sentence.contains("9.8.1.2"))
    }

    // Bar selection and rib minimum steel, ACI 318M-14 9.6.1.2 (SBC 304-CR-2018 twin).
    // fc' = 0.8 fcu = 24, d = 300 - 20 - 8 - 16/2 = 264 mm, b = 500 mm, bw = 120 mm. Cover 20 mm is the
    // Table 20.6.1.3.1 joist minimum: at 25 mm cover the 26.67 mm clear spacing of 25.2.1 (20 mm
    // aggregate) leaves 54 mm usable and a 120 mm rib holds only 2 x phi12, so the 25 mm case cannot
    // carry this demand at all and the cover is set at the minimum the code allows.
    private fun ribRun(moment: Double, bond: BarBondClass = BarBondClass.DEFORMED) = ACIJoistSlab().designHordiSlab(
        fcu = 30.0, fy = 420.0, ribWidth = 120.0, ribSpacing = 500.0,
        totalThickness = 300.0, toppingThickness = 50.0, span = 4000.0,
        designMoment = moment, designShear = 10.0,
        loadCombination = LoadCombination.DEAD_LIVE,
        coverMm = 20.0, linkDiaMm = 8.0, mainBarDiaMm = 16.0,
        barBondClass = bond,
        supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
        loadingApplicability = ordinary)

    @Test fun `flexure governs and bars are really selected`() {
        // Mu = 24 kN.m: As = 245.2 mm2; As,min = max(0.25*sqrt(24)/420, 1.4/420)*120*264 = 105.6, so flexure governs.
        // 2 x phi12 = 226.2 is short; 2 x phi14 = 307.9 fits (40 + 16 + 28 + 26.67 = 110.67 <= 120).
        val r = ribRun(24.0)
        assertEquals(245.2, r.requiredReinforcement, 2.0)
        assertEquals(14.0, r.barDiameter, 1e-9)
        assertEquals(307.88, r.providedReinforcement, 0.5)
        // geometry, steel area and the declared deflection check all pass; the page stays INCOMPLETE on
        // the unassessed deflection, never SAFE.
        HordiPolicyAssertions.assertGeometryIsTheVerdict(r, "2 phi 14 selected on the 120 mm rib at Mu 24")
    }

    @Test fun `no bar arrangement means a marked ratio, not a printed 200 percent`() {
        // Mu = 200 kN.m on a 120 mm rib: As,req is far beyond 3 x phi25, so no arrangement fits and nothing is
        // provided. The 2.0 the engine keeps for other consumers must not reach the page as a percentage.
        val r = ribRun(200.0)
        assertEquals("nothing was provided", 0.0, r.providedReinforcement, 0.0)
        assertTrue("the placeholder must be marked", r.utilizationIsFailureMarker)
        assertEquals("the engine value stays untouched", 2.0, r.utilizationRatio, 0.0)
        assertNull("there is no ratio to print", com.civileg.app.domain.calculations.utils.UtilizationDisplay.displayRatio(r))
        val named = com.civileg.app.domain.calculations.utils.UtilizationDisplay.markerCheckName(r)
        assertNotNull("an n/a must never be anonymous", named)
        assertTrue("the marker repeats the words the page already shows: $named",
            named != null && r.warnings.contains(named))
    }

    @Test fun `minimum steel governs at low moment`() {
        // Mu = 2 kN.m: As,req = 17.9 mm2, so As,min = 105.6 governs; 2 x phi12 = 226.19, because the
        // layout refuses a single-bar row.
        val r = ribRun(2.0)
        assertEquals(105.60, r.requiredReinforcement, 0.3)
        assertEquals(12.0, r.barDiameter, 1e-9)
        assertEquals(226.19, r.providedReinforcement, 0.3)
    }

    // ── One rule, one place: the bar layout comes from BeamBarLayout ──
    @Test fun `a single-bar ACI row is refused with the bar-layout reason`() {
        // 100 mm rib, cover 20 (Table 20.6.1.3.1 minimum), 8 mm link: 100 - 2 x 28 = 44 mm usable, and
        // at the 26.67 mm clear spacing of 25.2.1 (20 mm aggregate) that holds one 12 mm bar per row.
        // Nothing else in this section fails: cover 20 and topping 70 meet Table 20.6.1.3.1 and 9.8.3.1,
        // h 350 is inside 3.5 x 100, the clear 300 mm is inside 9.8.1.4, phi*Vc 21.7 against Vu 5, and
        // l/h 11.4 against 16. So the refusal can only come from the layout.
        val r = ACIJoistSlab().designHordiSlab(
            fcu = 30.0, fy = 420.0, ribWidth = 100.0, ribSpacing = 400.0,
            totalThickness = 350.0, toppingThickness = 70.0, span = 4000.0,
            designMoment = 10.0, designShear = 5.0, loadCombination = LoadCombination.DEAD_LIVE,
            coverMm = 20.0, linkDiaMm = 8.0, mainBarDiaMm = 12.0,
            barBondClass = BarBondClass.DEFORMED,
            supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
            loadingApplicability = ordinary)
        assertTrue("the refusal must be the bar-layout sentence; warnings: ${r.warnings}",
            r.warnings.any { it.contains("At least two bars per row") })
        assertEquals(0.0, r.providedReinforcement, 1e-9)
        assertFalse("a single-bar row is not a designable section, so the verdict must not be safe", r.isSafe)
        assertEquals(true, r.assessedFailure)
        assertTrue("the reason the verdict carries must be the layout refusal; reasons: ${r.failedCheckReasons}",
            r.failedCheckReasons?.any { it.contains("At least two bars per row") } == true)
        assertEquals(HordiVerdict.Kind.FAIL, HordiVerdict.classify(r).kind)
    }

    // ── Bar surface: ACI 318M-14 20.2.2.4 with 20.2.1.4 and R20.2.1.4 ──
    @Test fun `a declared deformed surface is assessed and no longer caps the result`() {
        val r = ribRun(2.0)
        assertTrue(r.bondClassAssessed)
        assertEquals(BarBondClass.DEFORMED, r.barBondClass)
        assertTrue("a declared surface must not warn; warnings: ${r.warnings}",
            r.warnings.none { it.contains("Plain bars") || it.contains("not declared") })
        assertTrue("the surface is no longer an open input; needed: ${HordiVerdict.classify(r).inputsNeeded}",
            HordiVerdict.classify(r).inputsNeeded.none { it.contains("bar surface") })
        assertTrue(r.codeNotes.any { it.contains("Table 20.2.2.4a") })
    }

    @Test fun `an undeclared surface is a missing input, not a failure`() {
        // design() passes no barBondClass, so the surface is UNKNOWN.
        val r = design(3000.0, SlabSupportCondition.SIMPLY_SUPPORTED, ordinary)
        assertFalse(r.bondClassAssessed)
        assertEquals(false, r.assessedFailure) // missing input, not a failed check
        assertTrue(r.missingInputWarnings?.any { it.contains("Bar surface/bond class not declared") } == true)
        val v = HordiVerdict.classify(r)
        assertEquals(HordiVerdict.Kind.INCOMPLETE, v.kind)
        assertTrue("the open item must name the surface; needed: ${v.inputsNeeded}",
            v.inputsNeeded.any { it.contains("bar surface") })
        assertTrue("a missing input is never a failure reason; reasons: ${v.failReasons}", v.failReasons.isEmpty())
    }

    @Test fun `a declared plain surface fails, because plain bars are spiral reinforcement only`() {
        val r = ribRun(2.0, bond = BarBondClass.PLAIN)
        assertTrue("the declared surface is assessed, and it is the check that fails", r.bondClassAssessed)
        assertFalse(r.isSafe)
        assertEquals(true, r.assessedFailure)
        assertTrue(r.warnings.any { it.contains("Plain bars are not a permitted type") && it.contains("R20.2.1.4") })
        assertTrue(r.failedCheckReasons?.any { it.contains("Plain bars are not a permitted type") } == true)
        val v = HordiVerdict.classify(r)
        assertEquals(HordiVerdict.Kind.FAIL, v.kind)
        assertTrue(v.failReasons.any { it.contains("R20.2.1.4") })
    }
}
