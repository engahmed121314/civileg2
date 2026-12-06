package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.HordiPolicyAssertions
import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.calculations.noteValueAfter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand checks for the flexural strength reduction factor of [SBCHordiSlabDesign], taken from the
 * strain state instead of assumed (SBC 304-CR-2018 21.2.2 with Table 21.2.1(a)).
 *
 * Section for every case (mm): fcu 30 -> f'c = 0.8*30 = 24, fy 420, bw 150, h 250, topping 60,
 * cover 25, main bar dia 12 -> d = (250 - 60) - 25 - 6 = 159.
 *   beta1 = 0.85 (f'c <= 28), eps_cu = 0.003, eps_y = 420/200000 = 0.0021
 *   rho_bal = 0.85*0.85*(24/420)*(0.003/0.0051) = 0.024286, so 1.5*rho_bal = 0.036429
 *   As,min = max(0.25*sqrt(24)/420, 1.4/420)*150*159 = 0.003333*150*159 = 79.5 mm2
 *   Vc*phi = 0.17*sqrt(24)*150*159/1000 * 1.1 * 0.75 = 16.387 kN (22.5.6.1 at Nu = 0, 9.8.1.5)
 *
 * Strain state from the steel the engine provides: a = As fy / (0.85 f'c bw), c = a / beta1,
 * eps_t = 0.003 (d - c) / c, eps_ty = fy/Es = 0.0021 (21.2.2.1). Table 21.2.2, other transverse
 * reinforcement: phi 0.90 at eps_t >= 0.005, 0.65 at eps_t <= eps_ty, and
 * phi = 0.65 + 0.25 (eps_t - eps_ty)/(0.005 - eps_ty) between. phi*Mn = phi As fy (d - a/2).
 */
class SBCHordiSlabFlexurePhiTest {

    private fun design(designMoment: Double, designShear: Double = 10.0) = SBCHordiSlabDesign().designHordiSlab(
        fcu = 30.0,
        fy = 420.0,
        ribWidth = 150.0,
        ribSpacing = 600.0,
        totalThickness = 250.0,
        toppingThickness = 60.0,
        span = 3500.0, // l/h = 3500/250 = 14 <= 16 (Table 9.3.1.1, simply supported, fy 420)
        designMoment = designMoment,
        designShear = designShear,
        loadCombination = LoadCombination.DEAD_LIVE,
        coverMm = 25.0,
        linkDiaMm = 8.0,
        mainBarDiaMm = 12.0,
        barBondClass = BarBondClass.DEFORMED,
        supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
        loadingApplicability = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
    )

    @Test
    fun `tension controlled rib keeps phi 0_90 and fails nothing`() {
        // Mu 10: Rn = 10e6/(0.9*150*159^2) = 2.9300, disc = 1 - 2*2.93/20.4 = 0.71275,
        // rho = (20.4/420)*(1 - sqrt(0.71275)) = 0.007565, As = 180.44 -> 2 dia 12 = 226.19.
        // a = 226.19*420/3060 = 31.05, c = 36.53, eps_t = 0.003*(159-36.53)/36.53 = 0.01006
        // >= 0.005, so phi = 0.90 and phi*Mn = 0.9*226.19*420*(159-15.52)/1e6 = 12.27 kN.m
        val r = design(designMoment = 10.0)
        assertEquals(226.1947, r.providedReinforcement, 1e-3)
        // The strain-state note is the one that starts with "phi_flex = "; the flexure line is the one that
        // starts with "Flexure format:". Read as numbers: 0.90 and 12.3 as fragments also accept 0.900 and 112.3.
        val phiNote = r.codeNotes.first { it.startsWith("φ_flex = ") }
        assertEquals(0.90, noteValueAfter(phiNote, "φ_flex = "), 0.005)
        val flex = r.codeNotes.first { it.startsWith("Flexure format:") }
        assertEquals(12.3, noteValueAfter(flex, "φMn = "), 0.05)
        assertEquals(10.0, noteValueAfter(flex, "against Mu = "), 0.05)
        assertTrue("Unexpected warnings: ${r.warnings}", r.warnings.isEmpty())
        HordiPolicyAssertions.assertIncompleteNotCertified(r, "Mu 10 on the 150 mm rib keeps phi 0.90")
        assertFalse(r.assessedFailure!!)
    }

    @Test
    fun `transition rib is derated below 0_90 and fails`() {
        // Mu 20: rho = 0.016889, As = 402.80 -> 4 dia 12 = 452.39 (the engine takes the first diameter
        // whose bars fit the rib width, so 4 dia 12 in two rows).
        // a = 62.09, c = 73.05, eps_t = 0.00353 between eps_ty and 0.005,
        // phi = 0.65 + 0.25*(0.00353-0.0021)/(0.005-0.0021) = 0.7733 -> 0.77.
        // phi*Mn = 0.7733*452.39*420*(159-31.05)/1e6 = 18.80 kN.m < 20.0 kN.m -> FAIL.
        // At the old assumed 0.90 the same steel reads 21.89 kN.m, so this case is exactly the one
        // the assumption used to hide.
        val r = design(designMoment = 20.0)
        assertEquals(452.3893, r.providedReinforcement, 1e-3)
        // The strain-state note is the one that starts with "phi_flex = "; the flexure line is the one that
        // starts with "Flexure format:". Read as numbers: 0.90 and 12.3 as fragments also accept 0.900 and 112.3.
        val phiNote = r.codeNotes.first { it.startsWith("φ_flex = ") }
        assertEquals(0.77, noteValueAfter(phiNote, "φ_flex = "), 0.005)
        assertEquals(0.00353, noteValueAfter(phiNote, "εt = "), 0.000005)
        val flex = r.codeNotes.first { it.startsWith("Flexure format:") }
        assertEquals(18.8, noteValueAfter(flex, "φMn = "), 0.05)
        assertEquals(20.0, noteValueAfter(flex, "against Mu = "), 0.05)
        // The failure warning is the flexure one and must carry the same phi-Mn as the note, so the two cannot drift.
        val w = r.warnings.first { it.startsWith("Flexure:") }
        assertEquals(noteValueAfter(flex, "φMn = "), noteValueAfter(w, "φMn = "), 0.05)
        assertFalse(r.isSafe)
        assertTrue(r.assessedFailure!!)
    }

    @Test
    fun `compression controlled rib takes the printed 0_65 and fails`() {
        // Mu 27: rho = 0.025563 (< 1.5*rho_bal = 0.036429, so the balanced-section gate stays satisfied),
        // As = 609.67 -> 6 dia 12 = 678.58. a = 93.14, c = 109.58,
        // eps_t = 0.003*(159-109.58)/109.58 = 0.001353 <= eps_ty = 0.0021, so phi = 0.65 flat
        // (the printed Table 21.2.2 compression-controlled value, no interpolation).
        // phi*Mn = 0.65*678.58*420*(159-46.57)/1e6 = 20.83 kN.m < 27.0 kN.m -> FAIL.
        val r = design(designMoment = 27.0)
        assertEquals(678.5840, r.providedReinforcement, 1e-3)
        // The strain-state note is the one that starts with "phi_flex = "; the flexure line is the one that
        // starts with "Flexure format:". Read as numbers: 0.90 and 12.3 as fragments also accept 0.900 and 112.3.
        val phiNote = r.codeNotes.first { it.startsWith("φ_flex = ") }
        assertEquals(0.65, noteValueAfter(phiNote, "φ_flex = "), 0.005)
        val flex = r.codeNotes.first { it.startsWith("Flexure format:") }
        assertEquals(20.8, noteValueAfter(flex, "φMn = "), 0.05)
        assertEquals(27.0, noteValueAfter(flex, "against Mu = "), 0.05)
        // The failure warning is the flexure one and must carry the same phi-Mn as the note, so the two cannot drift.
        val w = r.warnings.first { it.startsWith("Flexure:") }
        assertEquals(noteValueAfter(flex, "φMn = "), noteValueAfter(w, "φMn = "), 0.05)
        assertFalse(r.isSafe)
        assertTrue(r.assessedFailure!!)
    }

    @Test
    fun `phi falls as the rib is reinforced past the tension controlled limit`() {
        // Same section and steel sizing, only the demand changes: 0.90 -> 0.77 -> 0.65.
        val tensionControlled = design(designMoment = 10.0)
        val transition = design(designMoment = 20.0)
        val compressionControlled = design(designMoment = 27.0)
        val phiOf = { notes: List<String> ->
            notes.first { it.startsWith("φ_flex = ") }.substringAfter("= ").substringBefore(" ")
        }
        assertEquals("0.90", phiOf(tensionControlled.codeNotes))
        assertEquals("0.77", phiOf(transition.codeNotes))
        assertEquals("0.65", phiOf(compressionControlled.codeNotes))
    }

    @Test
    fun `shear stays the grounded 22_5_6_1 value with the flat joist factor`() {
        // The flexure change must not move the shear row. The value is derived here from the expression
        // rather than pasted from the engine, so any term that moves fails the comparison:
        //   0.17  the 22.5.6.1 coefficient, sqrt(24) f'c = 0.8 x 30, 150 the rib width, 159 the
        //   effective depth, 1.1 the 9.8.1.5 joist factor, 0.75 the shear phi.
        // A hand value of 16.386959 came from rounding sqrt(24) to 4.899 (that rounding gives 16.38697);
        // the exact expression gives 16.386902667488755, which is what the engine computes.
        val r = design(designMoment = 10.0)
        val expected = 0.17 * kotlin.math.sqrt(24.0) * 150.0 * 159.0 / 1000.0 * 1.1 * 0.75
        assertEquals(expected, r.shearCapacity, 1e-9)
        assertTrue(r.codeNotes.any { it.contains("22.5.6.1 with Nu = 0") })
    }
}
