package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.aci.ACIBeam
import com.civileg.app.domain.calculations.ecp.ECPBeam
import com.civileg.app.domain.calculations.sbc.SBCBeam
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sqrt

/**
 * The page path designs a section that needs compression steel as a doubly reinforced section, and the compression
 * bars carry their development length on the same result.
 *
 * Every expected number is hand-evaluated from the printed clause formulas, not taken from the code's output.
 * Section used throughout: b = 250 mm, h = 500 mm, d = 444 mm, fcu = 25 MPa, fy = 420 MPa (a legal ECP Table 2-13
 * pair), f'c = 0.8 fcu = 20 MPa for the ACI and SBC cases.
 */
class DoublyReinforcedPagePathTest {

    private val b = 250.0
    private val h = 500.0
    private val d = 444.0
    private val fcu = 25.0
    private val fy = 420.0
    private val fs = fy / 1.15   // ECP gamma_s

    private fun ecp(mu: Double) = ECPBeam().calculateFlexureReinforcement(fcu, fy, b, d, h, mu, LoadCombination.DEAD_LIVE)
    private fun aci(mu: Double) = ACIBeam().calculateFlexureReinforcement(fcu, fy, b, d, h, mu, LoadCombination.DEAD_LIVE)
    private fun sbc(mu: Double) = SBCBeam().calculateFlexureReinforcement(fcu, fy, b, d, h, mu, LoadCombination.DEAD_LIVE)

    /** ECP 4-2-5-1 Eq 4-66 in compression, ribbed bar (Table 4-8 beta 0.45), minimum max(40 db, 300 mm). */
    private fun ecpCompressionLd(db: Double): Double {
        val fbu = 0.30 * sqrt(fcu / 1.5)
        return max(0.45 * (fy / 1.15) / (4.0 * fbu) * db, max(40.0 * db, 300.0))
    }

    /** SBC 304-CR-2018 / ACI 318M-14 25.4.9.2 in compression, psi_r = 1.0, lambda = 1, minimum 200 mm. */
    private fun aciSbcCompressionLd(db: Double): Double {
        val fcPrime = 0.8 * fcu
        val a = 0.24 * fy / sqrt(fcPrime) * db
        val bBranch = 0.043 * fy * db
        return max(max(a, bBranch), 200.0)
    }

    @Test
    fun ecpOverCapacitySectionIsDesignedWithCompressionSteel() {
        // K = 200e6/(25 x 250 x 444^2) = 0.1623 against K_bal = Rmax/gamma_c = 0.186/1.5 = 0.124 (ECP Table 4-4
        // for fy 420), so the section is past the single-reinforcement limit and needs compression steel.
        val r = ecp(200.0)
        assertTrue("compression steel required, As' = ${r.compressionSteelRequired}", r.compressionSteelRequired > 0.0)
        assertTrue("compression bars chosen", r.compressionNumberOfBars >= 2)
        assertTrue("compression bar diameter chosen", r.compressionBarDiameter > 0.0)

        // As1 = Mu_bal/(fs z1) with Mu_bal = 0.124 fcu b d^2 = 152.8 kN.m and z1 = d(0.5 + sqrt(0.25 - 0.124/0.893))
        // = 370.0 mm, so the tension steel alone is already 1130.6 mm2; a tension-only answer at the minimum would
        // be far below it.
        val muBal = 0.124 * fcu * b * d * d / 1e6
        val z1 = d * (0.5 + sqrt(0.25 - 0.124 / 0.893))
        val as1 = muBal * 1e6 / (fs * z1)
        assertTrue("tension steel ${r.astRequired} is not the doubly reinforced total ($as1 + excess)", r.astRequired >= as1 - 1.0)

        // As' from the excess: (Mu - Mu_bal)/(fs (d - d')), d' = 50 mm. The engine may take a shorter d, which only
        // raises this, so the clause value is a lower bound on the design.
        val asPrimeClause = (200.0 - muBal) * 1e6 / (fs * (d - 50.0))
        assertTrue(
            "As' ${r.compressionSteelRequired} is below the clause value $asPrimeClause",
            r.compressionSteelRequired >= asPrimeClause - 1.0
        )

        val providedCompression = r.compressionNumberOfBars * PI * r.compressionBarDiameter * r.compressionBarDiameter / 4.0
        assertTrue("provided compression bars $providedCompression do not cover As'", providedCompression >= r.compressionSteelRequired - 0.5)
        val providedTension = r.numberOfBars * PI * r.barDiameter * r.barDiameter / 4.0
        assertTrue("provided tension bars $providedTension do not cover As", providedTension >= r.astRequired - 0.5)
        assertNotNull(r.compressionBarString)
    }

    @Test
    fun ecpCompressionBarsCarryTheirDevelopmentLength() {
        val r = ecp(200.0)
        assertEquals(ecpCompressionLd(r.compressionBarDiameter), r.compressionDevelopmentLengthMm, 0.5)
        // Dia 16: 0.45 x (420/1.15)/(4 x 0.30 x sqrt(25/1.5)) x 16 = 536.7 mm, so the 40 db = 640 mm minimum governs.
        assertEquals(640.0, r.compressionDevelopmentLengthMm, 0.5)
    }

    @Test
    fun ecpSinglyReinforcedSectionCarriesNoCompressionSteel() {
        // K = 60e6/(25 x 250 x 444^2) = 0.0487, well under K_bal: the design is singly reinforced and says so.
        val r = ecp(60.0)
        assertEquals(0.0, r.compressionSteelRequired, 1e-9)
        assertEquals(0, r.compressionNumberOfBars)
        assertEquals(0.0, r.compressionDevelopmentLengthMm, 1e-9)
        assertTrue("a singly reinforced section still gets tension bars", r.numberOfBars > 0)
    }

    @Test
    fun aciOverCapacitySectionIsDesignedWithCompressionSteel() {
        // Rn = 260e6/(0.9 x 250 x 444^2) = 5.86, m = 420/(0.85 x 20) = 24.71, so
        // rho = (1 - sqrt(1 - 2 m Rn/fy))/m = 0.01792 against rho_max,tc = 0.85 x 0.85 x (20/420) x 0.375 = 0.01290.
        val r = aci(260.0)
        assertTrue("compression steel required, As' = ${r.compressionSteelRequired}", r.compressionSteelRequired > 0.0)
        assertTrue("compression bars chosen", r.compressionNumberOfBars >= 2)
        assertEquals(aciSbcCompressionLd(r.compressionBarDiameter), r.compressionDevelopmentLengthMm, 0.5)
        // Dia 16 on f'c = 20: 0.24 x 420/sqrt(20) x 16 = 360.6 mm against 0.043 x 420 x 16 = 289.0 mm.
        assertEquals(360.6, r.compressionDevelopmentLengthMm, 0.5)
    }

    @Test
    fun sbcOverCapacitySectionIsDesignedWithCompressionSteel() {
        val r = sbc(260.0)
        assertTrue("compression steel required, As' = ${r.compressionSteelRequired}", r.compressionSteelRequired > 0.0)
        assertTrue("compression bars chosen", r.compressionNumberOfBars >= 2)
        assertEquals(aciSbcCompressionLd(r.compressionBarDiameter), r.compressionDevelopmentLengthMm, 0.5)
    }

    @Test
    fun aciAndSbcSinglyReinforcedSectionsCarryNoCompressionSteel() {
        assertEquals(0.0, aci(120.0).compressionSteelRequired, 1e-9)
        assertEquals(0.0, sbc(120.0).compressionSteelRequired, 1e-9)
        assertEquals(0.0, aci(120.0).compressionDevelopmentLengthMm, 1e-9)
        assertEquals(0.0, sbc(120.0).compressionDevelopmentLengthMm, 1e-9)
    }
}
