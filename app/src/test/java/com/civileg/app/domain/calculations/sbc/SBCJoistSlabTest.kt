package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.aci.ACIJoistSlab
import com.civileg.app.domain.calculations.ecp.ECPHordiSlabDesign
import com.civileg.app.domain.calculations.utils.HordiVerdict
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * Golden vectors, boundary and input-guard coverage for [SBCJoistSlab].
 *
 * SBC 304-CR-18 is ACI 318-14 format (phi factors only, no gamma_c/gamma_s):
 *  - fc' = 0.8*fcu, fy direct; phi 0.9 flexure / 0.75 shear (Table 21.2.1)
 *  - Vc = 0.17*sqrt(fc')*bw*d (22.5.6.1), joist factor 1.1 FLAT
 *    (9.8.1.5) — not the old invented spacing-gated interpolation
 *  - geometry: rib >= 100 mm, rib depth <= 3.5*width, clear spacing <= 750 mm,
 *    topping >= max(clear/12, 40 mm) (9.8.1.2-.4 / 9.8.2.1.1)
 *  - As,min per 9.6.1.2; beff per Table 6.3.2.1
 *
 * This file previously characterized the pre-fix partial-factor engine
 * (gamma_c=1.5/gamma_s=1.15, 0.25 shear coefficient, metres/millimetre span
 * mismatch, invented 8.4.x cites); those expectations were stale and have been
 * re-derived from the corrected engine and the SBC text.
 *
 * `span` is treated by this engine as metres (`span * 1000 / 4`), although the
 * `HordiSlabDesign` interface comments and existing callers use mm. That unit
 * mismatch is flagged as a follow-up, not changed in this batch. The engine is
 * NOT the live factory SBC path (CalculationFactory returns SBCHordiSlabDesign).
 */
class SBCJoistSlabTest {

    private fun design(
        fcu: Double = 30.0,
        fy: Double = 420.0,
        ribWidth: Double = 150.0,
        ribSpacing: Double = 600.0,
        totalThickness: Double = 250.0,
        toppingThickness: Double = 60.0,
        // default 3.0 (engine reads span as metres): l/h = 3000/250 = 12 <= 16
        // (Table 9.3.1.1 SS, fy=420 factor 1.0) so characterization tests stay on
        // the passing side; beff is min(ribSpacing, span*250+bw) and unchanged
        // for span >= 1.8.
        span: Double = 3.0,
        designMoment: Double = 45.0,
        designShear: Double = 25.0,
        supportCondition: com.civileg.app.domain.calculations.base.SlabSupportCondition =
            com.civileg.app.domain.calculations.base.SlabSupportCondition.SIMPLY_SUPPORTED,
        loadingApplicability: com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability =
            com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
    ) = SBCJoistSlab().designHordiSlab(
        fcu = fcu,
        fy = fy,
        ribWidth = ribWidth,
        ribSpacing = ribSpacing,
        totalThickness = totalThickness,
        toppingThickness = toppingThickness,
        span = span,
        designMoment = designMoment,
        designShear = designShear,
        loadCombination = LoadCombination.DEAD_LIVE,
        supportCondition = supportCondition,
        loadingApplicability = loadingApplicability
    )

    private fun expectGuard(name: String, block: () -> Unit) {
        val error = try {
            block()
            null
        } catch (e: IllegalArgumentException) {
            e
        }
        assertNotNull("Expected InputGuard failure for '$name'", error)
        assertTrue("Guard message must name '$name'", error!!.message!!.contains("Input '$name'"))
    }

    @Test
    fun `golden vector flange case fcd fsd as and shear`() {
        // Mu=35 / Vu=20 so the golden vector is a fully passing design under the
        // corrected engine (Vc = 22.67 kN with the flat 1.1 joist factor).
        val r = design(designMoment = 35.0, designShear = 20.0)

        // Hand computation: fc'=0.8*30=24, fsd=420, d=250-20-10=220,
        // beff=min(600, 3*1000/4+150)=600,
        // MuFlange=0.9*0.85*24*600*60*(220-30)=125.58 kNm > 35 -> NA in flange.
        // Rn=35e6/(0.9*600*220^2)=1.3392, m=420/(0.85*24)=20.588,
        // rho=(1-sqrt(1-2*m*Rn/fsd))/m=3.3006e-3, As=rho*600*220=435.68.
        assertEquals(435.6783, r.requiredReinforcement, 1e-3)
        assertEquals(452.3893, r.providedReinforcement, 1e-3)
        assertEquals(12.0, r.barDiameter, 1e-9)
        assertEquals(600.0, r.barSpacing, 1e-9)
        // Vc = 0.17*sqrt(24)*150*220/1000 * 0.75 * 1.1 = 22.6737
        assertEquals(22.673702, r.shearCapacity, 1e-5)
        assertEquals(20.0 / 22.673702, r.utilizationRatio, 1e-5)
        assertTrue(r.isSafe)
        assertTrue("Unexpected warnings: ${r.warnings}", r.warnings.isEmpty())

        val notes = r.codeNotes.joinToString("\n")
        assertTrue(notes.contains("neutral axis in flange"))
        assertTrue(notes.contains("fcd="))
        assertTrue(notes.contains("beff=600 mm"))
        assertTrue(notes.contains("Table 21.2.1"))
        assertTrue(notes.contains("Table 6.3.2.1"))
        assertTrue(notes.contains("joist factor="))
        assertFalse(notes.contains("8.4."))
    }

    @Test
    fun `neutral axis transition at Mu flange boundary and web fallback`() {
        // MuFlange = 125.5824 kNm for the default section.
        val atBoundary = design(designMoment = 125.58, designShear = 10.0)
        assertTrue(atBoundary.codeNotes.any { it.contains("neutral axis in flange") })
        assertEquals(1748.5317, atBoundary.requiredReinforcement, 1e-2)

        val justAbove = design(designMoment = 125.59, designShear = 10.0)
        assertTrue(justAbove.codeNotes.any { it.contains("neutral axis in web") })
        assertEquals(1748.6971, justAbove.requiredReinforcement, 1e-2)
        assertTrue(justAbove.warnings.any { it.contains("ρ=") && it.contains("over-reinforced") })

        // disc < 0 needs Mu/0.9 - Mflange > 74.0 kNm on the web: Mu=170 crosses it.
        val compressionFailure = design(designMoment = 170.0, designShear = 10.0)
        assertEquals(2136.4286, compressionFailure.requiredReinforcement, 1e-2)
        assertTrue(compressionFailure.warnings.any { it.contains("compression failure", ignoreCase = true) })
    }

    @Test
    fun `geometry limits at inclusive boundaries and just beyond`() {
        val atMinimums = design(ribWidth = 100.0, ribSpacing = 800.0, designMoment = 30.0, designShear = 10.0)
        assertTrue("Unexpected warnings: ${atMinimums.warnings}", atMinimums.warnings.isEmpty())
        assertTrue(atMinimums.isSafe)

        val narrow = design(ribWidth = 99.9, ribSpacing = 800.0, designMoment = 30.0, designShear = 10.0)
        assertTrue(narrow.warnings.any { it.contains("9.8.1.2") })
        assertFalse(narrow.isSafe)

        // 9.8.1.3 limits the OVERALL depth, not the stem below the topping: t=350 -> 350 = 3.5*100
        // (inclusive, stem 290), t=351 over. The old stem reading passed t=410 (stem 350) and is gone.
        val depthAtLimit = design(totalThickness = 350.0, ribWidth = 100.0, ribSpacing = 800.0, designMoment = 30.0, designShear = 10.0)
        assertFalse(depthAtLimit.warnings.any { it.contains("9.8.1.3") })
        val tooDeep = design(totalThickness = 351.0, ribWidth = 100.0, ribSpacing = 800.0, designMoment = 30.0, designShear = 10.0)
        assertTrue(tooDeep.warnings.any { it.contains("9.8.1.3") })
        val stemReadingCase = design(totalThickness = 410.0, ribWidth = 100.0, ribSpacing = 800.0, designMoment = 30.0, designShear = 10.0)
        assertTrue(stemReadingCase.warnings.any { it.contains("9.8.1.3") })

        // clear spacing limit 750 mm: ribSpacing 900 -> clear 750 (inclusive), 900.1 over.
        val spacingAtLimit = design(ribSpacing = 900.0, designMoment = 30.0, designShear = 10.0)
        assertFalse(spacingAtLimit.warnings.any { it.contains("9.8.1.4") })
        val spacingOver = design(ribSpacing = 900.1, designMoment = 30.0, designShear = 10.0)
        assertTrue(spacingOver.warnings.any { it.contains("9.8.1.4") })

        // topping limit max(clear/12, 40): default clear = 450 -> 40 governs.
        val toppingAtLimit = design(toppingThickness = 40.0, designMoment = 30.0, designShear = 10.0)
        assertFalse(toppingAtLimit.warnings.any { it.contains("9.8.2.1.1") })
        val toppingUnder = design(toppingThickness = 39.9, designMoment = 30.0, designShear = 10.0)
        assertTrue(toppingUnder.warnings.any { it.contains("9.8.2.1.1") })
    }

    @Test
    fun `shear capacity boundary and joist enhancement factor cap`() {
        // Vc(150,220) = 22.6737018 kN exactly; sit just below and just above it.
        val safe = design(designMoment = 35.0, designShear = 22.6737)
        assertTrue(safe.isSafe)
        assertEquals(1.0, safe.utilizationRatio, 1e-5)

        val unsafe = design(designMoment = 35.0, designShear = 22.674)
        assertFalse(unsafe.isSafe)
        assertTrue(unsafe.warnings.any { it.contains("Design shear") })

        // SBC 304 9.8.1.5: the 1.1 joist factor is FLAT — it does not
        // depend on how close the ribs are. The old spacing-gated interpolation
        // (39.66 / 40.58 kN) had no code basis; both cases give 0.17*sqrt(24)*200*220/1000*0.75*1.1.
        val enhanced = design(ribWidth = 200.0, ribSpacing = 250.0, designMoment = 30.0, designShear = 10.0)
        assertEquals(30.231602, enhanced.shearCapacity, 1e-4)
        assertTrue(enhanced.codeNotes.any { it.contains("joist factor=") })

        val capped = design(ribWidth = 200.0, ribSpacing = 200.0, designMoment = 30.0, designShear = 10.0)
        assertEquals(30.231602, capped.shearCapacity, 1e-4)
    }

    @Test
    fun `joist factor is not taken outside the 981 limits`() {
        // 200 mm ribs at 1000 mm pitch are 800 mm clear, outside the 750 mm of 9.8.1.4, so 9.8.1.8 sends the
        // section to slab-and-beam design and 9.8.1.5 does not reach it: the same section reports Vc without the
        // 1.1, 30.231602 / 1.1 = 27.483274 kN, and the note records the factor it used.
        val outOfLimits = design(ribWidth = 200.0, ribSpacing = 1000.0, designMoment = 30.0, designShear = 10.0)
        assertEquals(30.231602 / 1.1, outOfLimits.shearCapacity, 1e-4)
        assertTrue(outOfLimits.codeNotes.any { it.contains("joist factor=1.00") })
    }

    @Test
    fun `input guards reject zero negative and non finite values`() {
        expectGuard("fcu") { design(fcu = 0.0) }
        expectGuard("fcu") { design(fcu = Double.NaN) }
        expectGuard("fy") { design(fy = -420.0) }
        expectGuard("ribWidth") { design(ribWidth = 0.0) }
        expectGuard("ribSpacing") { design(ribSpacing = 0.0) }
        expectGuard("totalThickness") { design(totalThickness = 0.0) }
        expectGuard("toppingThickness") { design(toppingThickness = 0.0) }
        expectGuard("span") { design(span = 0.0) }
        expectGuard("designMoment") { design(designMoment = -1.0) }
        expectGuard("designShear") { design(designShear = -1.0) }
    }

    @Test
    fun `cross code divergence shear coefficient geometry limits and reinforcement`() {
        val sbc = SBCJoistSlab()
        val aci = ACIJoistSlab()
        val ecp = ECPHordiSlabDesign()

        fun run(engine: com.civileg.app.domain.calculations.base.HordiSlabDesign, spacing: Double) =
            engine.designHordiSlab(
                fcu = 30.0, fy = 420.0, ribWidth = 150.0, ribSpacing = spacing,
                totalThickness = 250.0, toppingThickness = 60.0, span = 6.0,
                designMoment = 45.0, designShear = 10.0,
                loadCombination = LoadCombination.DEAD_LIVE,
                // Deflection conditions declared so this test isolates shear/geometry/reinforcement
                // divergence: an undeclared deflection check can never be SAFE (ECP Table 4-10 / ACI 9.3.1.1 gate).
                supportCondition = com.civileg.app.domain.calculations.base.SlabSupportCondition.SIMPLY_SUPPORTED,
                loadingApplicability = com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
            )

        val sbcResult = run(sbc, 600.0)
        val aciResult = run(aci, 600.0)
        val ecpResult = run(ecp, 600.0)

        // Per-code shear formats with their own hand-computed expectations:
        // SBC 0.17*sqrt(0.8fcu)*bw*d * phi 0.75 * flat joist 1.1, d=220 (fixed cover20+halfBar10);
        // ACI same formula but d=250-25-6=219 (caller cover + bar radius);
        // ECP Eq 4-29 concrete-only 0.16*sqrt(fcu/γc)*bw*d with NO phi and d=211
        // from interface defaults (cover25+link8+bar12/2).
        assertEquals(0.17 * sqrt(30.0 * 0.8) * 150.0 * 220.0 / 1000.0 * 0.75 * 1.1, sbcResult.shearCapacity, 1e-9)
        // ACI hordi path now carries its own row: 0.17*sqrt(24)*150*219/1000 = 27.358 kN, x1.1 (9.8.1.5)
        // = 30.094 kN, x phi 0.75 = 22.5706 kN (22.5.5.1 at Nu = 0).
        assertEquals(22.570640, aciResult.shearCapacity, 1e-5)
        assertTrue(aciResult.warnings.none { it.contains("NOT ASSESSED") })
        assertFalse(aciResult.isSafe) // no bar arrangement fits this rib, which is a real failure
        assertEquals(0.16 * sqrt(30.0 / 1.5) * 150.0 * 211.0 / 1000.0, ecpResult.shearCapacity, 1e-9)

        // Different flexural widths: ECP web-only estimate (no flange credit) cannot
        // solve this demand on a 150 mm rib and must say so; SBC effective-flange
        // T-section (d=220) needs slightly less steel than ACI full-spacing (d=219).
        assertTrue(ecpResult.requiredReinforcement.isInfinite())
        assertFalse(ecpResult.isSafe)
        assertTrue(ecpResult.warnings.any { it.contains("Flexure") })
        assertEquals(566.1193, sbcResult.requiredReinforcement, 1e-3)
        assertEquals(568.9566, aciResult.requiredReinforcement, 1e-3)
        assertTrue(aciResult.requiredReinforcement > sbcResult.requiredReinforcement)

        // Geometry: SBC 304 9.8.1.4 and ACI 318M-14 9.8.1.4 are the SAME adopted
        // text (clear spacing <= 750 mm), so BOTH reject clear 800 mm now — the
        // old "SBC rejects, ACI accepts" divergence was an artifact of the ACI
        // engine's unconverted 30 in = 762 mm limit. The ECP estimate reports the
        // unsolvable web-only flexure demand explicitly (infinite required area).
        val sbcWide = run(sbc, 950.0)
        val aciWide = run(aci, 950.0)
        val ecpWide = run(ecp, 950.0)
        assertTrue(sbcWide.warnings.any { it.contains("9.8.1.4") })
        assertFalse(sbcWide.isSafe)
        // ACI wide case: clear spacing 800 mm > 750 mm, so the geometry check fails it and, per 9.8.1.8, the
        // section is not joist construction, so the 9.8.1.5 1.1 factor does not reach it. Hand: Vc =
        // 0.17 x sqrt(24) x 150 x 219 = 27.3584 kN, phi 0.75 gives 20.518763 kN without the factor (22.570640
        // with it, which is what a joist section inside the 9.8.1.2 to 9.8.1.4 limits gets).
        assertEquals(20.518763, aciWide.shearCapacity, 1e-5)
        assertTrue(aciWide.warnings.none { it.contains("NOT ASSESSED") })
        assertFalse(aciWide.isSafe)
        assertFalse(ecpWide.isSafe)
        assertTrue(ecpWide.providedReinforcement < ecpWide.requiredReinforcement)
        assertTrue(ecpWide.utilizationRatio > 1.0)
        assertTrue(ecpWide.warnings.any { it.contains("less than") })
    }

    @Test
    fun `effective flange width uses span over four when smaller than spacing`() {
        // span 1.5 -> beff = min(600, 1500/4+150) = 525
        val shortSpan = design(span = 1.5)
        assertTrue(shortSpan.codeNotes.any { it.contains("beff=525 mm") })
        // Hand: Rn=45e6/(0.9*525*220^2)=1.9677, rho=4.9359e-3, As=rho*525*220=570.09
        assertEquals(570.0921, shortSpan.requiredReinforcement, 1e-3)

        val longSpan = design(span = 6.0)
        assertTrue(longSpan.codeNotes.any { it.contains("beff=600 mm") })
    }

    @Test
    fun `Table 9-3-1-1 deemed-to-satisfy failure gates isSafe`() {
        // l/h = 6000/250 = 24 > 16 (simply supported, fy=420) -> fail
        val r = design(span = 6.0)
        assertFalse(r.serviceabilityAssessed)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.contains("Table 9.3.1.1") })
        // both ends continuous: limit 21; l/h = 4000/250 = 16 <= 21 -> pass
        val cont = design(span = 4.0,
            supportCondition = com.civileg.app.domain.calculations.base.SlabSupportCondition.BOTH_ENDS_CONTINUOUS)
        assertFalse(cont.serviceabilityAssessed)
        assertTrue(cont.warnings.none { it.contains("Table 9.3.1.1") })
    }

    @Test
    fun `ACI deemed-to-satisfy applies Table 9-3-1-1 with own citation and gate`() {
        val aci = ACIJoistSlab()
        val fail = aci.designHordiSlab(
            fcu = 30.0, fy = 420.0, ribWidth = 150.0, ribSpacing = 600.0,
            totalThickness = 250.0, toppingThickness = 60.0, span = 6000.0,
            designMoment = 45.0, designShear = 10.0, loadCombination = LoadCombination.DEAD_LIVE,
            supportCondition = com.civileg.app.domain.calculations.base.SlabSupportCondition.SIMPLY_SUPPORTED,
            loadingApplicability = com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
        )
        // l/h = 6000/250 = 24 against the 16 of Table 9.3.1.1, so the ratio was computed and it fails.
        assertTrue("the l/h ratio was computed, so the check was assessed", fail.serviceabilityAssessed)
        assertFalse("the beam table applied to a joist is not a code acceptance",
            fail.serviceabilityCodeAcceptance == true)
        assertFalse(fail.isSafe)
        assertTrue(fail.warnings.any { it.contains("ACI 318M-14 Table 9.3.1.1") })
        // A ratio that fails is a failed check, not an unassessed one.
        assertEquals(HordiVerdict.Kind.FAIL, HordiVerdict.classify(fail).kind)
        val unselected = aci.designHordiSlab(
            fcu = 30.0, fy = 420.0, ribWidth = 150.0, ribSpacing = 600.0,
            totalThickness = 250.0, toppingThickness = 60.0, span = 6000.0,
            designMoment = 45.0, designShear = 10.0, loadCombination = LoadCombination.DEAD_LIVE,
            supportCondition = com.civileg.app.domain.calculations.base.SlabSupportCondition.UNSPECIFIED,
            loadingApplicability = com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
        )
        assertFalse(unselected.serviceabilityAssessed)
    }

    @Test
    fun `zero moment and shear are allowed by guards and produce finite output`() {
        val r = design(designMoment = 0.0, designShear = 0.0)
        assertEquals(0.0, r.requiredReinforcement, 1e-9)
        // As,min (9.6.1.2) = 1.4/420*150*220 = 110 mm2 -> 1 x phi12
        assertEquals(113.0973, r.providedReinforcement, 1e-3)
        assertEquals(0.0, r.utilizationRatio, 1e-9)
        assertTrue(r.isSafe)
        assertTrue(r.warnings.isEmpty())
        assertEquals(0.17 * sqrt(24.0) * 150.0 * 220.0 / 1000.0 * 0.75 * 1.1, r.shearCapacity, 1e-9)
    }
}
