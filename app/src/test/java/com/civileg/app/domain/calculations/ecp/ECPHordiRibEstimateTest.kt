package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * Hand-computed numeric reference for the ECP 203-2020 hordi rib estimate.
 * Values derived from the printed equations (Eq. 4-1/4-2, Eq. 4-9, Eq. 4-29,
 * Table 4-1) for the interface geometry defaults (cover 25, link 8, bar 12):
 * d = t − 39 mm, blockK = 0.67·(fcu/γc)·b, fyd = fy/γs.
 * Arithmetic checks only — not engineering acceptance.
 */
class ECPHordiRibEstimateTest {

    private fun design(
        t: Double = 250.0, topping: Double = 50.0, moment: Double, shear: Double = 5.0,
        // span never enters the flexure/shear arithmetic; 4000 keeps Ln/t = 16.0 <=
        // 16.47 (Table 4-10 ribbed, simply supported: 20 / (0.4+400/700) = 20.59 per note b, times delta 0.80 for b/B = 150/600 = 0.25 per note هـ, Fig 4-32) so the flexure-focused tests stay on the passing side.
        span: Double = 4000.0,
        support: com.civileg.app.domain.calculations.base.SlabSupportCondition =
            com.civileg.app.domain.calculations.base.SlabSupportCondition.SIMPLY_SUPPORTED,
        loading: com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability =
            com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS,
        bondClass: com.civileg.app.domain.entities.BarBondClass =
            com.civileg.app.domain.entities.BarBondClass.UNKNOWN
    ) =
        ECPHordiSlabDesign().designHordiSlab(
            fcu = 30.0, fy = 400.0, ribWidth = 150.0, ribSpacing = 600.0,
            totalThickness = t, toppingThickness = topping, span = span,
            designMoment = moment, designShear = shear, loadCombination = LoadCombination.DEAD_LIVE,
            barBondClass = bondClass, supportCondition = support, loadingApplicability = loading
        )

    @Test
    fun `reference case matches hand-computed Eq 4-1 4-2 4-9 and 4-29 values`() {
        // d = 211, blockK = 2010 N/mm, fyd = 347.826
        // disc = (2010·211)² − 2·2010·1e7 → asCalc = 144.86 mm²
        // Eq 4-9: μ-eq 97.51 < calc; floor 0.0015·150·250 = 56.25 (fcu 30, ECP 203-2025) → AsReq = 144.86
        // bars: ceil(144.86/113.097) = 2 → 226.19 mm²
        // Vc = 0.16·√20·150·211/1000 = 22.65 kN (concrete-only, eligible: 250 ≤ 250)
        val r = design(moment = 10.0,
            bondClass = com.civileg.app.domain.entities.BarBondClass.DEFORMED)
        assertEquals(144.86, r.requiredReinforcement, 0.5)
        assertEquals(226.19, r.providedReinforcement, 0.01)
        assertEquals(22.649, r.shearCapacity, 0.01)
        assertEquals(12.0, r.barDiameter, 0.0)
        assertTrue(r.isSafe)
        assertTrue(r.bondClassAssessed)
        assertEquals(com.civileg.app.domain.entities.BarBondClass.DEFORMED, r.barBondClass)
        // span 4000/250 = 16.0 <= 20.59 x 0.80 = 16.47: deemed-to-satisfy PASS (Table 4-10 with the T-section delta)
        assertTrue(r.serviceabilityAssessed)
        assertTrue(r.codeNotes.any { it.contains("Table 4-10") })
        assertTrue(r.engineeringAcceptance) // all three dimensions now qualified
        assertEquals(144.86 / 226.19, r.utilizationRatio, 0.01)
    }

    @Test
    fun `ductility Table 4-1 limit fails high moment even when quadratic solves`() {
        // M = 30 kN·m: asCalc = 519.4 → c/d = 0.5325 > 0.42 (fy=400)
        val r = design(moment = 30.0)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.contains("Table 4-1") })
    }

    @Test
    fun `rib outside shallow exception cannot be qualified by concrete-only engine`() {
        // t = 300 > max(250, 2.5·50, 75) = 250 → ECP 203-2025 §4-2-2-1-6-د-2 not met
        val r = design(t = 300.0, moment = 10.0)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.contains("4-2-2-1-6") })
    }

    @Test
    fun `concrete-only shear overload fails without offering links`() {
        // Vc = 22.65 kN; demand 30 kN → fail, enlarge-rib warning
        val r = design(moment = 10.0, shear = 30.0)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.contains("Eq. 4-29") })
        assertTrue(r.utilizationRatio > 1.0)
    }

    @Test
    fun `infeasible flexure reports infinity demand not a clamped bar count`() {
        val r = design(moment = 1000.0)
        assertFalse(r.isSafe)
        assertTrue(r.requiredReinforcement.isInfinite())
        assertTrue(r.warnings.any { it.contains("Flexure") })
    }

    @Test
    fun `no phi factors or ACI stress block remain in ECP path`() {
        // blockK uses 0.67·(fcu/γc); a 0.85·(fcu/γc) ACI-style block would give
        // blockK = 2550 and asCalc = 114.4 — distinct from the ECP 144.86 above.
        val r = design(moment = 10.0)
        assertEquals(144.86, r.requiredReinforcement, 0.5)
        assertTrue(r.codeNotes.any { it.contains("ECP 203-2025") })
        assertTrue(r.codeNotes.any { it.startsWith("ECP 203-2025 limit-state rib estimate") }) // the engine note is no longer the hardcoded 2020 constant
    }

    @Test
    fun `adopted layout ductility regression - bar round-up crosses Table 4-1`() {
        // M = 24.54 kN·m: asCalc = 399.97 → c/d(required) = 0.410 ≤ 0.42 passes;
        // adoption rounds up to 4φ12 = 452.39 mm² → c/d(adopted) = 0.464 > 0.42.
        // The adopted layout must fail even though the required area passed.
        val r = design(moment = 24.54)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.contains("Adopted layout") && it.contains("Table 4-1") })
    }

    @Test
    fun `user cover propagates into effective depth`() {
        // coverMm = 35 → d = 250 − 35 − 8 − 6 = 201 (vs default 211)
        // disc = (2010·201)² − 2·2010·1e7 → asCalc = 153.13 mm²
        val r = ECPHordiSlabDesign().designHordiSlab(
            fcu = 30.0, fy = 400.0, ribWidth = 150.0, ribSpacing = 600.0,
            totalThickness = 250.0, toppingThickness = 50.0, span = 4000.0,
            designMoment = 10.0, designShear = 5.0, loadCombination = LoadCombination.DEAD_LIVE,
            coverMm = 35.0,
            supportCondition = com.civileg.app.domain.calculations.base.SlabSupportCondition.SIMPLY_SUPPORTED,
            loadingApplicability = com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
        )
        assertEquals(153.13, r.requiredReinforcement, 0.5)
        assertTrue(r.codeNotes.any { it.contains("cover 35") })
    }

    @Test
    fun `minimum steel Eq 4-9 governs very small moments with conservative UNKNOWN bond floor`() {
        // M = 1 kN·m: capped asCalc = 14.3 < min; Eq 4-9 min(1.3·14.3, 97.5)=18.6.
        // Default barBondClass = UNKNOWN → conservative plain-bar floor
        // 0.0025·150·250 = 93.75 (not the deformed 56.25) → AsReq = 93.75 -> 1 bar by area, raised to the design reference minimum of 2 bars.
        // Regression (lead): UNKNOWN is unassessed — isSafe MUST be false and
        // bondClassAssessed false even though every numeric check passed.
        val r = design(moment = 1.0)
        assertEquals(93.75, r.requiredReinforcement, 0.5)
        assertEquals(226.19, r.providedReinforcement, 0.01) // 2 x 113.097 (was 1 bar = 113.10)
        assertFalse(r.isSafe)
        assertFalse(r.bondClassAssessed)
        assertEquals(com.civileg.app.domain.entities.BarBondClass.UNKNOWN, r.barBondClass)
        assertFalse(r.engineeringAcceptance)
        assertTrue(r.warnings.any { it.contains("cannot be accepted") })
        assertTrue(r.codeNotes.any { it.contains("ESTIMATE, not acceptance") })
    }

    @Test
    fun `declared DEFORMED bond class applies the deformed Eq 4-9 floor explicitly`() {
        // Same case with an explicit declaration: floor 0.0015·150·250 = 56.25 (fcu 30 gives 0.15%, ECP 203-2025).
        val r = ECPHordiSlabDesign().designHordiSlab(
            fcu = 30.0, fy = 400.0, ribWidth = 150.0, ribSpacing = 600.0,
            totalThickness = 250.0, toppingThickness = 50.0, span = 4000.0,
            designMoment = 1.0, designShear = 5.0, loadCombination = LoadCombination.DEAD_LIVE,
            barBondClass = com.civileg.app.domain.entities.BarBondClass.DEFORMED,
            supportCondition = com.civileg.app.domain.calculations.base.SlabSupportCondition.SIMPLY_SUPPORTED,
            loadingApplicability = com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
        )
        assertEquals(56.25, r.requiredReinforcement, 0.5)
        assertTrue(r.isSafe)
        assertTrue(r.bondClassAssessed)
        assertEquals(com.civileg.app.domain.entities.BarBondClass.DEFORMED, r.barBondClass)
        assertTrue(r.serviceabilityAssessed)
        assertTrue(r.engineeringAcceptance) // declared bond + passing deemed-to-satisfy
        assertTrue(r.codeNotes.any { it.contains("declared by caller") })
        assertFalse(r.codeNotes.any { it.contains("ESTIMATE, not acceptance") })
    }

    @Test
    fun `Table 4-10 deemed-to-satisfy failure fails the verdict, not only the flag`() {
        // span 6000/250 = 24 > 20/(0.4+400/700) = 20.59 (ribbed, simply supported)
        val r = design(moment = 10.0, span = 6000.0,
            bondClass = com.civileg.app.domain.entities.BarBondClass.DEFORMED)
        assertTrue(r.serviceabilityAssessed)
        // The failure is carried by assessedFailure; the flag reports only the checks that ran.
        assertTrue("a failed deemed-to-satisfy check must be a named failure", r.assessedFailure == true)
        assertEquals(com.civileg.app.domain.calculations.utils.HordiVerdict.Kind.FAIL,
            com.civileg.app.domain.calculations.utils.HordiVerdict.classify(r).kind)
        assertFalse(r.engineeringAcceptance)
        assertTrue(r.warnings.any { it.contains("Table 4-10") })
    }

    @Test
    fun `span beyond Table 4-10 applicability is explicit non-assessment not a pass`() {
        // span 6500 > 6000 cap: deemed-to-satisfy inapplicable; detailed calc required
        val r = design(moment = 10.0, span = 6500.0,
            bondClass = com.civileg.app.domain.entities.BarBondClass.DEFORMED)
        assertFalse(r.serviceabilityAssessed)
        assertFalse(r.engineeringAcceptance)
        // Not assessed is INCOMPLETE: nothing failed, and the flag alone would have read safe.
        assertTrue(r.assessedFailure != true)
        assertEquals(com.civileg.app.domain.calculations.utils.HordiVerdict.Kind.INCOMPLETE,
            com.civileg.app.domain.calculations.utils.HordiVerdict.classify(r).kind)
        assertTrue(r.warnings.any { it.startsWith("Enter the inputs for the deflection check") })
        assertTrue(r.warnings.any { it.contains("detailed deflection") })
    }

    @Test
    fun `cantilever deemed limit uses the 8 base ratio`() {
        // Note ب of Table 4-10 DIVIDES the Table 4-10 value by (0.40 + fy/700).
        // fy = 400: factor = 0.40 + 0.571429 = 0.971429; cantilever limit = 8 / 0.971429 = 8.235.
        // The rib is a T-section (note هـ, Fig 4-32): b/B = 150/600 = 0.25 <= 0.30 -> delta 0.80, limit = 6.588.
        // t = 250, span 1500: 1500/250 = 6.0 <= 6.588 -> deemed-to-satisfy passes.
        val ok = design(moment = 10.0, span = 1500.0,
            support = com.civileg.app.domain.calculations.base.SlabSupportCondition.CANTILEVER,
            bondClass = com.civileg.app.domain.entities.BarBondClass.DEFORMED)
        assertTrue(ok.serviceabilityAssessed)
        assertFalse(ok.warnings.any { it.contains("Table 4-10") })
        // t = 200, span 2000: 2000/200 = 10.0 > 6.588 -> fail (d = 161 still carries 10 kN·m and 5 kN)
        val r = design(t = 200.0, moment = 10.0, span = 2000.0,
            support = com.civileg.app.domain.calculations.base.SlabSupportCondition.CANTILEVER,
            bondClass = com.civileg.app.domain.entities.BarBondClass.DEFORMED)
        assertTrue(r.serviceabilityAssessed)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.contains("Table 4-10") })
        // 2100 mm cantilever exceeds the 2 m applicability cap -> not assessed
        val beyond = design(moment = 10.0, span = 2100.0,
            support = com.civileg.app.domain.calculations.base.SlabSupportCondition.CANTILEVER,
            bondClass = com.civileg.app.domain.entities.BarBondClass.DEFORMED)
        assertFalse(beyond.serviceabilityAssessed)
    }

    @Test
    fun `the flag answers only whether anything that ran failed, so non-assessment leaves it standing`() {
        val noSupport = design(moment = 10.0,
            support = com.civileg.app.domain.calculations.base.SlabSupportCondition.UNSPECIFIED,
            bondClass = com.civileg.app.domain.entities.BarBondClass.DEFORMED)
        // No check ran, so no check failed. The incomplete state is the other test's subject.
        assertTrue(noSupport.isSafe)
    }

    @Test
    fun `unselected support or undeclared loading means non-assessment never a pass`() {
        // Passing geometry but support UNSPECIFIED: the check MUST NOT run.
        val noSupport = design(moment = 10.0,
            support = com.civileg.app.domain.calculations.base.SlabSupportCondition.UNSPECIFIED,
            bondClass = com.civileg.app.domain.entities.BarBondClass.DEFORMED)
        assertFalse(noSupport.serviceabilityAssessed)
        assertFalse(noSupport.engineeringAcceptance)
        assertTrue(noSupport.warnings.any { it.contains("support condition not specified") })
        // Support selected but loading applicability UNDECLARED: still no check.
        val noLoading = design(moment = 10.0,
            loading = com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.UNDECLARED,
            bondClass = com.civileg.app.domain.entities.BarBondClass.DEFORMED)
        assertFalse(noLoading.serviceabilityAssessed)
        assertFalse(noLoading.engineeringAcceptance)
        assertTrue(noLoading.warnings.any { it.contains("not declared") })
        // Declared sensitive/irregular: table inapplicable, detailed calc required.
        val sensitive = design(moment = 10.0,
            loading = com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.SENSITIVE_OR_IRREGULAR,
            bondClass = com.civileg.app.domain.entities.BarBondClass.DEFORMED)
        assertFalse(sensitive.serviceabilityAssessed)
        assertFalse(sensitive.engineeringAcceptance)
        assertTrue(sensitive.warnings.any { it.contains("detailed deflection calculation required") })
    }

    @Test
    fun `adopted steel is at least 2 bars per the design reference p3 and the declared minimum-steel rib passes`() {
        // Hand: AsReq = 56.25 mm2 (Eq 4-9, deformed, fcu 30); one 12 mm bar = pi*144/4 = 113.10 -> ceil = 1 -> raised to 2:
        // As,prov = 2 x 113.097 = 226.19 mm2 >= 56.25. c/d = 226.19*347.83/2010/(0.8*211) = 0.232 <= 0.42 (Table 4-1, fy 400).
        val r = design(moment = 1.0, bondClass = com.civileg.app.domain.entities.BarBondClass.DEFORMED)
        assertEquals(56.25, r.requiredReinforcement, 0.5)
        assertEquals(226.19, r.providedReinforcement, 0.01)
        assertTrue(r.isSafe)
        assertTrue(r.warnings.none { it.contains("At least 2 bars") })
    }

    @Test
    fun `T-section delta follows Fig 4-32 and the summary shows base and adjusted limits`() {
        val d = com.civileg.app.domain.calculations.base.HordiDeemedToSatisfy
        assertEquals(0.80, d.ecpTSectionDelta(150.0, 600.0), 1e-9)   // b/B 0.25
        assertEquals(0.80, d.ecpTSectionDelta(150.0, 500.0), 1e-9)   // b/B 0.30
        assertEquals(0.80 + 0.20 * 0.2 / 0.7, d.ecpTSectionDelta(200.0, 400.0), 1e-9) // b/B 0.50
        assertEquals(1.0, d.ecpTSectionDelta(500.0, 500.0), 1e-9)
        val ss = com.civileg.app.domain.calculations.base.SlabSupportCondition.SIMPLY_SUPPORTED
        val ok = com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
        val r = d.ecp(4200.0, 250.0, 400.0, ss, ok, 150.0, 500.0) // 16.8 > 16.47
        assertTrue(r.assessed); assertFalse(r.safe)
        assertTrue(r.summary.contains("base limit 20.59") && r.summary.contains("delta 0.800") && r.summary.contains("adjusted limit 16.47"))
    }
}
