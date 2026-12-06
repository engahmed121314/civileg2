package com.civileg.app.domain.calculations.aci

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
 * Hand checks for the flexural strength reduction factor of [ACIJoistSlab], taken from the strain
 * state instead of assumed (ACI 318M-14 21.2.2 with Table 21.2.2, εty per 21.2.2.1).
 *
 * Section for every case (mm): fcu 30 -> f'c = 0.8*30 = 24, fy 420, bw 150, rib spacing 250,
 * h 280, topping 70, cover 25, link 8, main bar dia 25 -> d = 280 - 25 - 25/2 = 242.5.
 *   beta1 = 0.85 (f'c <= 28), eps_cu = 0.003, eps_ty = 420/200000 = 0.0021
 *   As,min = max(0.25*sqrt(24)/420, 1.4/420)*150*242.5 = 0.0033333*150*242.5 = 121.25 mm2
 *   phi*Vc = 0.17*sqrt(24)*150*242.5/1000 * 1.1 (9.8.1.5) * 0.75 = 24.9926 kN (22.5.5.1 at Nu = 0)
 *
 * Strain state from the steel the engine provides: a = As fy / (0.85 f'c b), c = a / beta1,
 * eps_t = 0.003 (d - c) / c. Table 21.2.2, other transverse reinforcement: phi 0.90 at eps_t >= 0.005,
 * 0.65 at eps_t <= eps_ty, and phi = 0.65 + 0.25 (eps_t - eps_ty)/(0.005 - eps_ty) between.
 * phi*Mn = phi As fy (d - a/2).
 */
class ACIJoistSlabFlexurePhiTest {

    private fun design(designMoment: Double, designShear: Double = 15.0, fcu: Double = 30.0) = ACIJoistSlab().designHordiSlab(
        fcu = fcu,
        fy = 420.0,
        ribWidth = 150.0,
        ribSpacing = 250.0,
        totalThickness = 280.0,
        toppingThickness = 70.0,
        span = 3000.0, // l/h = 3000/280 = 10.7 <= 16 (Table 9.3.1.1, simply supported, fy 420)
        designMoment = designMoment,
        designShear = designShear,
        loadCombination = LoadCombination.DEAD_LIVE,
        coverMm = 25.0,
        linkDiaMm = 8.0,
        mainBarDiaMm = 25.0,
        barBondClass = BarBondClass.DEFORMED,
        supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
        loadingApplicability = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
    )

    @Test
    fun `tension controlled rib keeps phi 0_90 and fails nothing`() {
        // Mu 40: Rn = 40e6/(0.9*250*242.5^2) = 3.0254, m = 420/20.4 = 20.588,
        // rho = (1/20.588)*(1 - sqrt(1 - 2*20.588*3.0254/420)) = 0.007829, As = 474.6 ->
        // 2 phi 18 = 508.94 fits the rib (50 + 16 + 36 + 25 = 127 <= 150).
        // a = 41.91, c = 49.31, eps_t = 0.003*(242.5-49.31)/49.31 = 0.01175 >= 0.005, so phi = 0.90 and
        // phi*Mn = 0.9*508.94*420*(242.5-20.95)/1e6 = 42.62 kN.m >= 40.
        val r = design(designMoment = 40.0)
        assertEquals(474.6, r.requiredReinforcement, 1.0)
        assertEquals(508.94, r.providedReinforcement, 0.05)
        // The flexure note is the one that starts with "Flexure:", and its numbers are read as numbers: 0.90
        // and 42.6 as fragments also accept 0.900, 10.90 and 142.6. Tolerance 0.005 is half the last digit the
        // note prints for phi, 0.05 half the last digit for phi-Mn and Mu.
        val flex = r.codeNotes.first { it.startsWith("Flexure:") }
        assertEquals(0.90, noteValueAfter(flex, "φ = "), 0.005)
        assertEquals(42.6, noteValueAfter(flex, "φMn = "), 0.05)
        assertEquals(40.0, noteValueAfter(flex, "against Mu = "), 0.05)
        assertTrue("Unexpected warnings: ${r.warnings}", r.warnings.isEmpty())
        HordiPolicyAssertions.assertIncompleteNotCertified(r, "Mu 40 on the 150 mm rib is tension controlled")
        assertEquals(false, r.assessedFailure)
    }

    @Test
    fun `transition rib is derated below 0_90 and fails`() {
        // Mu 73: As required 949.4 -> 2 phi 25 = 981.75 (the largest arrangement that fits: 66 + 50 + 25 = 141).
        // a = 80.85, c = 95.12, eps_t = 0.003*(242.5-95.12)/95.12 = 0.00465, between eps_ty and 0.005,
        // so phi = 0.65 + 0.25*(0.00465-0.0021)/(0.005-0.0021) = 0.8697 -> 0.87.
        // phi*Mn = 0.8697*981.75*420*(242.5-40.42)/1e6 = 72.47 kN.m < 73 -> FAIL.
        // At the previously assumed 0.90 the same steel reads 74.99 kN.m and the rib was reported safe,
        // so this is exactly the case the assumption used to hide.
        val r = design(designMoment = 73.0)
        assertEquals(949.4, r.requiredReinforcement, 1.0)
        assertEquals(981.75, r.providedReinforcement, 0.05)
        val flex = r.codeNotes.first { it.startsWith("Flexure:") }
        assertEquals(0.87, noteValueAfter(flex, "φ = "), 0.005)
        assertEquals(0.00465, noteValueAfter(flex, "εt = "), 0.000005)
        assertEquals(72.5, noteValueAfter(flex, "φMn = "), 0.05)
        // The failure warning is the flexure one and must carry the same phi-Mn as the note, so the two cannot drift.
        val w = r.warnings.first { it.startsWith("Flexure:") }
        assertEquals(noteValueAfter(flex, "φMn = "), noteValueAfter(w, "φMn = "), 0.05)
        assertFalse(r.isSafe)
        assertEquals(true, r.assessedFailure)
    }

    @Test
    fun `phi falls as the rib is reinforced past the tension controlled limit`() {
        val phiOf = { notes: List<String> ->
            notes.first { it.startsWith("Flexure: φ = ") }.substringAfter("= ").substringBefore(" ")
        }
        assertEquals("0.90", phiOf(design(designMoment = 40.0).codeNotes))
        assertEquals("0.87", phiOf(design(designMoment = 73.0).codeNotes))
    }

    @Test
    fun `sqrt fc is capped at 8_3 MPa above f'c 69`() {
        // fcu 90 -> f'c 72, sqrt(f'c) = 8.4853 > 8.3, so 22.5.3.1 caps it: the row reads
        // 0.17*8.3*150*242.5/1000 = 51.325 kN, x1.1 (9.8.1.5) = 56.4576, x phi 0.75 = 42.3432 kN.
        // Uncapped it would read 0.17*8.4853*150*242.5/1000*1.1*0.75 = 43.2885 kN, 2.2 percent high.
        // Flexure at Mu 20 with f'c 72: As,min = 0.0050508*150*242.5 = 183.72, flexure needs 220.95,
        // 2 phi 12 = 226.19, eps_t 0.0966, phi 0.90, phi*Mn 20.47 >= 20, so only the shear row moves.
        val r = design(designMoment = 20.0, fcu = 90.0)
        assertEquals(42.3432, r.shearCapacity, 1e-4)
        assertTrue(r.codeNotes.any { it.contains("22.5.3.1") })
        HordiPolicyAssertions.assertIncompleteNotCertified(r, "f'c 72 caps sqrt f'c at 8.3 MPa")
    }

    @Test
    fun `shear row is untouched by the flexure factor`() {
        // 0.17*sqrt(24)*150*242.5/1000 = 30.2929 kN, x1.1 (9.8.1.5) = 33.3222, x phi 0.75 = 24.9917.
        val r = design(designMoment = 40.0)
        assertEquals(24.992603, r.shearCapacity, 1e-5)
        assertTrue(r.codeNotes.any { it.contains("22.5.5.1 at Nu = 0") })
    }
}
