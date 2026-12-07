package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.HordiPolicyAssertions
import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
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
        // Shear row, ACI 318M-14 22.5.5.1 at Nu = 0: f'c = 24, λ = 1.0, bw = 150, d = 219 ->
        // Vc = 0.17 x sqrt(24) x 150 x 219 / 1000 = 27.358 kN, x 1.1 (9.8.1.5) = 30.094 kN,
        // x phi 0.75 (Table 21.2.1) = 22.571 kN. Vu 15 kN passes.
        assertEquals(22.570640, r.shearCapacity, 1e-5)
        HordiPolicyAssertions.assertIncompleteNotCertified(r,
            "l/h 12 against 16, and every check this engine performs passes")
        assertEquals(false, r.assessedFailure)
        // Hand case: fc' = 0.8 x 30 = 24 MPa, d = 250 - 25 - 12/2 = 219 mm, b = 600 mm, bw = 150 mm.
        // As,min = greater of 0.25*sqrt(24)/420 and 1.4/420, times bw*d = 0.0033333 x 150 x 219 = 109.5 mm2,
        // and it governs over the flexural 60.7 mm2. 1 phi12 = 113.10 fits the rib (56 + 12 = 68 <= 150).
        assertEquals(109.5, r.requiredReinforcement, 0.05)
        assertEquals(113.10, r.providedReinforcement, 0.05)
        assertEquals(109.5 / (Math.PI * 6.0 * 6.0), r.utilizationRatio, 1e-6)
    }

    @Test fun `shear boundary sits on the 22-5-5-1 capacity and gates isSafe`() {
        // The same section: phi*Vc = 22.570640 kN. Just below passes, just above fails and is reported.
        val below = design(3000.0, SlabSupportCondition.SIMPLY_SUPPORTED, ordinary, shear = 22.570)
        assertTrue(below.warnings.none { it.startsWith("Shear:") })
        assertEquals(false, below.assessedFailure)
        HordiPolicyAssertions.assertIncompleteNotCertified(below, "Vu 22.570 kN sits just under phiVc")

        val above = design(3000.0, SlabSupportCondition.SIMPLY_SUPPORTED, ordinary, shear = 22.571)
        assertFalse(above.isSafe)
        assertEquals(true, above.assessedFailure)
        assertTrue(above.warnings.any { it.startsWith("Shear:") && it.contains("22.5.5.1") })
        // The note carries the clause chain the row is written from, with no page reference.
        assertTrue(above.codeNotes.any { it.contains("22.5.5.1 at Nu = 0") && it.contains("9.8.1.5") && it.contains("Table 21.2.1") })
    }

    @Test fun `declared failing deflection check is not safe with the failure warning`() {
        // span 6000 mm: l/h = 6000/250 = 24 > 16
        val r = design(6000.0, SlabSupportCondition.SIMPLY_SUPPORTED, ordinary)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.contains("Deflection deemed-to-satisfy FAILED") })
        assertEquals(true, r.assessedFailure)
    }

    // Bar selection and rib minimum steel, ACI 318M-14 9.6.1.2 (SBC 304-CR-2018 twin).
    // fc' = 0.8 fcu = 24, d = 300 - 25 - 16/2 = 267 mm, b = 500 mm, bw = 120 mm.
    private fun ribRun(moment: Double) = ACIJoistSlab().designHordiSlab(
        fcu = 30.0, fy = 420.0, ribWidth = 120.0, ribSpacing = 500.0,
        totalThickness = 300.0, toppingThickness = 50.0, span = 4000.0,
        designMoment = moment, designShear = 10.0,
        loadCombination = LoadCombination.DEAD_LIVE,
        coverMm = 25.0, linkDiaMm = 8.0, mainBarDiaMm = 16.0,
        barBondClass = BarBondClass.DEFORMED,
        supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
        loadingApplicability = ordinary)

    @Test fun `flexure governs and bars are really selected`() {
        // Mu = 24 kN.m: As = 242.4 mm2; As,min = max(0.25*sqrt(24)/420, 1.4/420)*120*267 = 106.8, so flexure governs.
        // 2 x phi12 = 226.2 is short; 2 x phi14 = 307.9 fits (50 + 16 + 28 + 25 = 119 <= 120).
        val r = ribRun(24.0)
        assertEquals(242.4, r.requiredReinforcement, 2.0)
        assertEquals(14.0, r.barDiameter, 1e-9)
        assertEquals(307.88, r.providedReinforcement, 0.5)
        // geometry, steel area and the declared deflection check all pass; the page stays INCOMPLETE on
        // the unassessed deflection, never SAFE.
        HordiPolicyAssertions.assertIncompleteNotCertified(r, "2 phi 14 selected on the 120 mm rib at Mu 24")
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
        // Mu = 2 kN.m: As,req = 19.9 mm2, so As,min = 106.8 governs; 1 x phi12 = 113.1.
        val r = ribRun(2.0)
        assertEquals(106.80, r.requiredReinforcement, 0.3)
        assertEquals(12.0, r.barDiameter, 1e-9)
        assertEquals(113.10, r.providedReinforcement, 0.3)
    }
}
