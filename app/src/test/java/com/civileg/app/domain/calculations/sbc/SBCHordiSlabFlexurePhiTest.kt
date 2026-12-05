package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.HordiPolicyAssertions
import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand checks for the flexural strength reduction factor of [SBCHordiSlabDesign], taken from the
 * strain state instead of assumed (SBC 304-CR-2018 21.2.2 with Table 21.2.1(a)).
 *
 * Section for every case (mm): fcu 30 -> f'c = 0.8*30 = 24, fy 420, bw 150, h 250, topping 60,
 * cover 25, link 8, main bar dia 12 -> d = 250 - 25 - 8 - 12/2 = 211, measured from the top of the
 * topping (the compression face) to the centre of the bars inside the link, the same convention the
 * ACI and ECP ribs use.
 *   beta1 = 0.85 (f'c <= 28), eps_cu = 0.003, eps_y = 420/200000 = 0.0021
 *   rho_bal = 0.85*0.85*(24/420)*(0.003/0.0051) = 0.024286, so 1.5*rho_bal = 0.036429
 *   As,min = max(0.25*sqrt(24)/420, 1.4/420)*150*211 = 0.003333*150*211 = 105.5 mm2
 *   Vc*phi = 0.17*sqrt(24)*150*211/1000 * 1.1 * 0.75 = 21.746 kN (22.5.6.1 at Nu = 0, 9.8.1.5)
 *
 * Strain state from the steel the engine provides: a = As fy / (0.85 f'c bw), c = a / beta1,
 * eps_t = 0.003 (d - c) / c, eps_ty = fy/Es = 0.0021 (21.2.2.1). Table 21.2.2, other transverse
 * reinforcement: phi 0.90 at eps_t >= 0.005, 0.65 at eps_t <= eps_ty, and
 * phi = 0.65 + 0.25 (eps_t - eps_ty)/(0.005 - eps_ty) between. phi*Mn = phi As fy (d - a/2).
 *
 * The demand of each case moved when d moved, because the section got deeper and the steel it needs
 * got smaller: a rib carries one layer here, so the moments below are the ones that still put the
 * provided steel into each of the three zones of Table 21.2.2 on this section.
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
        // Mu 10: Rn = 10e6/(0.9*150*211^2) = 1.6638, disc = 1 - 2*1.6638/20.4 = 0.83688,
        // rho = (20.4/420)*(1 - sqrt(0.83688)) = 0.004138, As = 130.96 -> 2 dia 12 = 226.19
        // (above As,min = 105.5, so the steel and not the minimum governs).
        // a = 226.19*420/3060 = 31.05, c = 36.53, eps_t = 0.003*(211-36.53)/36.53 = 0.01433
        // >= 0.005, so phi = 0.90 and phi*Mn = 0.9*226.19*420*(211-15.52)/1e6 = 16.71 kN.m
        val r = design(designMoment = 10.0)
        assertEquals(226.1947, r.providedReinforcement, 1e-3)
        assertTrue(r.codeNotes.any { it.contains("φ_flex = 0.90") })
        assertTrue(r.codeNotes.any { it.contains("φMn = 16.7 kN.m against Mu = 10.0 kN.m") })
        assertTrue("Unexpected warnings: ${r.warnings}", r.warnings.isEmpty())
        HordiPolicyAssertions.assertIncompleteNotCertified(r, "Mu 10 on the 150 mm rib keeps phi 0.90")
        assertFalse(r.assessedFailure!!)
    }

    @Test
    fun `transition rib is derated below 0_90 and fails`() {
        // Mu 35: Rn = 35e6/(0.9*150*211^2) = 5.8233, disc = 1 - 2*5.8233/20.4 = 0.42908,
        // rho = (20.4/420)*(1 - sqrt(0.42908)) = 0.016765, As = 530.29.
        // 3 dia 16 (603.2) would need a second row, so the engine takes the next diameter that fits one
        // row: 2 dia 20 = 628.32.
        // a = 628.32*420/3060 = 86.24, c = 101.46, eps_t = 0.003*(211-101.46)/101.46 = 0.00324
        // between eps_ty and 0.005, phi = 0.65 + 0.25*(0.00324-0.0021)/(0.005-0.0021) = 0.7482 -> 0.75.
        // phi*Mn = 0.7482*628.32*420*(211-43.12)/1e6 = 33.15 kN.m < 35.0 kN.m -> FAIL.
        // At the assumed 0.90 the same steel reads 39.87 kN.m, so this case is exactly the one the
        // assumption used to hide.
        val r = design(designMoment = 35.0)
        assertEquals(628.3185, r.providedReinforcement, 1e-3)
        assertTrue(r.codeNotes.any { it.contains("φ_flex = 0.75") })
        assertTrue(r.codeNotes.any { it.contains("εt = 0.00324") })
        assertTrue(r.codeNotes.any { it.contains("φMn = 33.1 kN.m against Mu = 35.0 kN.m") })
        assertTrue(r.warnings.any { it.startsWith("Flexure:") && it.contains("33.1 kN.m") })
        assertFalse(r.isSafe)
        assertTrue(r.assessedFailure!!)
    }

    @Test
    fun `compression controlled rib takes the printed 0_65 and fails`() {
        // Mu 45: Rn = 45e6/(0.9*150*211^2) = 7.4871, disc = 1 - 2*7.4871/20.4 = 0.26597,
        // rho = (20.4/420)*(1 - sqrt(0.26597)) = 0.023522 (< 1.5*rho_bal = 0.036429, so the
        // balanced-section gate stays satisfied), As = 744.47 -> 2 dia 25 = 981.75.
        // a = 981.75*420/3060 = 134.75, c = 158.53,
        // eps_t = 0.003*(211-158.53)/158.53 = 0.00099 <= eps_ty = 0.0021, so phi = 0.65 flat
        // (the printed Table 21.2.2 compression-controlled value, no interpolation).
        // phi*Mn = 0.65*981.75*420*(211-67.37)/1e6 = 38.49 kN.m < 45.0 kN.m -> FAIL.
        val r = design(designMoment = 45.0)
        assertEquals(981.7477, r.providedReinforcement, 1e-3)
        assertTrue(r.codeNotes.any { it.contains("φ_flex = 0.65") })
        assertTrue(r.codeNotes.any { it.contains("φMn = 38.5 kN.m against Mu = 45.0 kN.m") })
        assertTrue(r.warnings.any { it.startsWith("Flexure:") && it.contains("38.5 kN.m") })
        assertFalse(r.isSafe)
        assertTrue(r.assessedFailure!!)
    }

    @Test
    fun `phi falls as the rib is reinforced past the tension controlled limit`() {
        // Same section and steel sizing, only the demand changes: 0.90 -> 0.75 -> 0.65.
        val tensionControlled = design(designMoment = 10.0)
        val transition = design(designMoment = 35.0)
        val compressionControlled = design(designMoment = 45.0)
        val phiOf = { notes: List<String> ->
            notes.first { it.startsWith("φ_flex = ") }.substringAfter("= ").substringBefore(" ")
        }
        assertEquals("0.90", phiOf(tensionControlled.codeNotes))
        assertEquals("0.75", phiOf(transition.codeNotes))
        assertEquals("0.65", phiOf(compressionControlled.codeNotes))
    }

    @Test
    fun `shear stays the grounded 22_5_6_1 value with the flat joist factor`() {
        // The flexure change must not move the shear row. The value is derived here from the expression
        // rather than pasted from the engine, so any term that moves fails the comparison:
        //   0.17  the 22.5.6.1 coefficient, sqrt(24) f'c = 0.8 x 30, 150 the rib width, 211 the
        //   effective depth (h - cover - link - bar/2), 1.1 the 9.8.1.5 joist factor, 0.75 the shear phi.
        val r = design(designMoment = 10.0)
        val expected = 0.17 * kotlin.math.sqrt(24.0) * 150.0 * 211.0 / 1000.0 * 1.1 * 0.75
        assertEquals(expected, r.shearCapacity, 1e-9)
        assertTrue(r.codeNotes.any { it.contains("22.5.6.1 with Nu = 0") })
    }
}
