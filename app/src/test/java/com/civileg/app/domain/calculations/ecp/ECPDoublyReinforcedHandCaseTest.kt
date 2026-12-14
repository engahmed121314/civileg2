package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The doubly reinforced design against Table 4-1, on the grade-420 row read from the print.
 *
 * Table 4-1, read at 900 dpi on the held ECP 203/2025 scan: grade 420 gives Rmax 0.186, c_max/d 0.41 and
 * mu_max 4.08e-4 fcu.
 * Eq 4-4 divides Rmax by gamma_c, so the singly reinforced limit at grade 420 is K = 0.186/1.5 = 0.124, and
 * Mu,max = 0.124 fcu b d^2.
 *
 * The case: 300 x 400, fcu 30, fy 420, cover 40, stirrup 8, 18 mm bars, mu 184 kN.m, so d = 400 - 40 - 8 - 9 =
 * 343 mm and d' = 57 mm.
 *   K = 184e6 / (30 x 300 x 343^2) = 0.1738, above the 0.124 limit, so compression steel is required
 *   Mu,max = 0.124 x 30 x 300 x 343^2 / 1e6 = 131.3 kN.m; excess = 52.7 kN.m
 *   c at the limit = 0.41d = 140.6 mm; eps_s' = 0.0035 (140.6 - 57)/140.6 = 0.002081 -> fs' = 416 MPa, above
 *   fy/gamma_s = 365.2, so fs' = 365.2 MPa
 *   As' = 52.7e6 / (365.2 x 286) = 505 mm2 = 5.05 cm2
 *   z at the limit = 343 (0.5 + sqrt(0.25 - 0.124/0.893)) = 285.8 mm
 *   As = 131.3e6/(365.2 x 285.8) + 505 = 1258 + 505 = 1763 mm2 = 17.63 cm2
 *
 * The assertions below are written against the depth the engine itself forms, so a disagreement is about the
 * print's numbers or the engine's method and never about my assumption on d.
 */
class ECPDoublyReinforcedHandCaseTest {

    private val result = ECPDoublyReinforcedBeam().design(
        mu = 184.0, b = 300.0, h = 400.0, fcu = 30.0, fy = 420.0,
        cover = 40.0, tensionBarDia = 18, compBarDia = 18
    )

    @Test
    fun theSinglyReinforcedLimitIsTable41sGrade420RowOverGammaC() {
        // K_max = Rmax/gamma_c = 0.186/1.5 = 0.124, so Mu,max = 0.124 fcu b d^2 on the engine's own d.
        val expected = 0.186 / 1.5 * 30.0 * 300.0 * result.d * result.d / 1e6
        assertEquals(expected, result.muMaxSingle, 1e-6)
        assertTrue("184 kN.m is above the singly reinforced limit at this section", result.needsCompressionSteel)
    }

    @Test
    fun theCompressionSteelIsTheExcessOverThatLimitInTheSteelCouple() {
        // As' = excess / (fs' (d - d')), fs' capped at fy/gamma_s = 365.2 MPa, in cm2 because that is the unit the
        // result reports. At d 343 this is the 505 mm2 worked in the class comment.
        val excess = (184.0 - result.muMaxSingle) * 1e6
        val expectedCm2 = excess / (365.2 * (result.d - result.dPrime)) / 100.0
        assertEquals(expectedCm2, result.asCompression, 1e-6)
    }

    @Test
    fun theTensionSteelCarriesTheLimitThroughTheLeverArmPlusTheCompressionCouple() {
        // As = Mu,max / (fs z) + As', with z = d (0.5 + sqrt(0.25 - K_max/0.893)) at the limit.
        val kMax = 0.186 / 1.5
        val z = result.d * (0.5 + kotlin.math.sqrt(0.25 - kMax / 0.893))
        val expectedCm2 = (result.muMaxSingle * 1e6 / (365.2 * z) + result.asCompression * 100.0) / 100.0
        assertEquals(expectedCm2, result.asRequired, 1e-6)
    }
}
