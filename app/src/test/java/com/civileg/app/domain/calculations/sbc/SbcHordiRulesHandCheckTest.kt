package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * Hand checks for the SBC 304-CR-2018 hordi (one-way joist) engine
 * [SBCHordiSlabDesign], every value cited to the printed 2018 text.
 *
 * Rib min steel, 9.6.1.2: As,min = greater of
 *   (a) 0.25*sqrt(f'c)/fy and (b) 1.4/fy, times bw*d.
 *   Here f'c = 0.8*fcu (the engine's disclosed conversion) and
 *   d = (300-60) - 25 - 12/2 = 209 mm, bw = 120 mm.
 *   Case fy=400, f'c=24: (a) 0.25*sqrt(24)/400 = 0.0030619, (b) 1.4/400 = 0.0035
 *     -> As,min = 0.0035*120*209 = 87.78 mm2 (the fix: leg (b) was missing).
 *   Case fy=400, f'c=40: (a) 0.25*sqrt(40)/400 = 0.0039528 > (b) 0.0035
 *     -> As,min = 0.0039528*120*209 = 99.14 mm2.
 *
 * Joist limits, 9.8.1.4 + 9.8.3.1: CLEAR rib spacing <= 750 mm;
 * topping >= max(50 mm, clear spacing/12). Cover: Table 20.6.1.3.1 (printed
 *), slabs/joists/walls not exposed: 20 mm.
 */
class SbcHordiRulesHandCheckTest {

    private fun design(
        fcu: Double = 30.0,
        fy: Double = 400.0,
        ribWidth: Double = 120.0,
        ribSpacing: Double = 500.0,
        totalThickness: Double = 300.0,
        toppingThickness: Double = 60.0,
        coverMm: Double = 25.0,
        loadCombination: LoadCombination = LoadCombination.DEAD_LIVE
    ) = SBCHordiSlabDesign().designHordiSlab(
        fcu = fcu,
        fy = fy,
        ribWidth = ribWidth,
        ribSpacing = ribSpacing,
        totalThickness = totalThickness,
        toppingThickness = toppingThickness,
        span = 3000.0,
        designMoment = 0.0, // zero moment: required As is pure minimum steel
        designShear = 10.0,
        loadCombination = loadCombination,
        coverMm = coverMm,
        linkDiaMm = 8.0,
        mainBarDiaMm = 12.0,
        barBondClass = BarBondClass.DEFORMED,
        supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
        loadingApplicability = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
    )

    @Test
    fun joistShearFactor_appliesInsideThe981LimitsAndNotOutsideThem() {
        // Hand check, 9.8.1.5 ("Vc shall be permitted to be taken as 1.1 times the value calculated in 22.5"),
        // with f'c = 0.8 x 30 = 24 MPa, bw = 120 mm, d = (300 - 60) - 25 - 12/2 = 209 mm:
        //   Vc = 0.17 x sqrt(24) x 120 x 209 / 1000 = 20.887 kN, x1.1 = 22.976 kN, phi 0.75 -> 17.232 kN.
        val inside = design(ribSpacing = 500.0)   // 380 mm clear, inside the 750 mm of 9.8.1.4
        assertEquals(17.232, inside.shearCapacity, 0.005)

        // 900 mm pitch with 120 mm ribs is 780 mm clear: outside 9.8.1.4, so 9.8.1.8 applies and 9.8.1.5 does
        // not reach the section. Same Vc before the factor, so phi Vc = 20.887 x 0.75 = 15.665 kN.
        val outside = design(ribSpacing = 900.0)
        assertEquals(15.665, outside.shearCapacity, 0.005)
    }

    @Test
    fun minSteel_legB_governs_fy400_fc24() {
        val r = design()
        assertEquals(0.0035 * 120.0 * 209.0, r.requiredReinforcement, 1e-9)
    }

    @Test
    fun minSteel_legA_governs_fy400_fc40() {
        val r = design(fcu = 50.0)
        assertEquals(0.25 * sqrt(40.0) / 400.0 * 120.0 * 209.0, r.requiredReinforcement, 1e-9)
    }

    @Test
    fun clearSpacing_730_ok_noJoistWarning() {
        // pitch 850, bw 120 -> clear 730 <= 750 (9.8.1.4); the old 700 mm pitch cap warned here
        val r = design(ribSpacing = 850.0)
        assertFalse(r.warnings.any { it.contains("9.8.1.4") })
    }

    @Test
    fun clearSpacing_770_warns_9814() {
        // pitch 870, bw 100 -> clear 770 > 750 (9.8.1.4)
        val r = design(ribWidth = 100.0, ribSpacing = 870.0)
        assertTrue(r.warnings.any { it.contains("9.8.1.4") })
    }

    @Test
    fun topping_min_by_clearSpacing_over_12() {
        // clear 800 -> topping min = max(50, 800/12 = 66.67) = 66.7 mm (9.8.3.1); topping 60 warns
        val r = design(ribWidth = 100.0, ribSpacing = 900.0, toppingThickness = 60.0)
        assertTrue(r.warnings.any { it.contains("9.8.3.1") && it.contains("66.7") })
    }

    @Test
    fun topping_55_ok_when_50_governs() {
        // clear 380 -> 380/12 = 31.7 -> 50 mm governs; topping 55 passes
        val r = design(toppingThickness = 55.0)
        assertFalse(r.warnings.any { it.contains("9.8.3.1") })
    }

    @Test
    fun cover_20_is_the_printed_joist_minimum() {
        val ok = design(coverMm = 20.0)
        assertFalse(ok.warnings.any { it.contains("20.6.1.3.1") })
        val under = design(coverMm = 19.0)
        assertTrue(under.warnings.any { it.contains("20.6.1.3.1") })
    }

    @Test
    fun noUnsourcedSeismicNotes() {
        val r = design(loadCombination = LoadCombination.DEAD_LIVE_EARTHQUAKE)
        assertFalse(r.codeNotes.any { it.contains("304-21") })
    }

    @Test
    fun shear_phiVc_handCheck_22_5_6_1_Nu0_joist_factor() {
        // fc' = 0.8*30 = 24; bw = 120, d = 209 (same section as the min-steel check)
        // Vc = 0.17*1.0*sqrt(24)*120*209 = 20.888 kN; x1.1 (9.8.1.5) = 22.977; x phi 0.75 = 17.232 kN
        val r = design()
        assertEquals(17.232, r.shearCapacity, 0.01)
        assertFalse(r.warnings.any { it.startsWith("Shear:") }) // Vu = 10 kN is below 17.23 kN
        assertTrue(r.codeNotes.any { it.contains("22.5.6.1 with Nu = 0") })
    }
}
