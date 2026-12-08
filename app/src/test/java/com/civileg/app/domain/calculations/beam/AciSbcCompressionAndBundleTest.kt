package com.civileg.app.domain.calculations.beam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.sqrt

/**
 * SBC 304-CR-2018 25.4.9 (deformed bars in compression) and 25.6.1.5 (bundled bars).
 * Every expected number here is hand-evaluated from the printed formulas, not taken from the code's output.
 */
class AciSbcCompressionAndBundleTest {

    @Test
    fun compressionFormulaAt30And420And16() {
        // sqrt(30) = 5.47723; (a) 0.24*420/5.47723*16 = 294.46 mm; (b) 0.043*420*16 = 288.96 mm; (a) governs.
        val r = RcDevelopmentLength.aciSbcCompression(30.0, 420.0, 16.0)
        assertEquals(0.24 * 420.0 / sqrt(30.0) * 16.0, r.formulaLength, 1e-6)
        assertEquals(294.4556, r.formulaLength, 1e-3)
        assertEquals(200.0, r.minimum, 1e-9)
        assertEquals(r.formulaLength, r.length, 1e-9)
    }

    @Test
    fun confiningFactor075ShortensBothBranches() {
        // psi_r 0.75: (a) 220.84 mm, (b) 216.72 mm, still (a); exactly 0.75 of the unconfined length.
        val plain = RcDevelopmentLength.aciSbcCompression(30.0, 420.0, 16.0)
        val confined = RcDevelopmentLength.aciSbcCompression(30.0, 420.0, 16.0, confiningFactor = 0.75)
        assertEquals(220.8417, confined.formulaLength, 1e-3)
        assertEquals(0.75, confined.formulaLength / plain.formulaLength, 1e-9)
    }

    @Test
    fun twoHundredMillimetreMinimumGoverns() {
        // f'c 40, fy 240, db 10: (a) 91.07 mm, (b) 103.20 mm; 25.4.9.1(b) then takes it to 200 mm.
        val r = RcDevelopmentLength.aciSbcCompression(40.0, 240.0, 10.0)
        assertEquals(103.2, r.formulaLength, 1e-6)
        assertEquals(200.0, r.minimum, 1e-9)
        assertEquals(200.0, r.length, 1e-9)
    }

    @Test
    fun branchBAgainstBDoesNotFollowSquareRootOfFc() {
        // f'c 80, fy 420, db 20: (a) 242.89 mm with sqrt(fc') held at 8.3, (b) 0.043*420*20 = 361.20 mm governs.
        val r = RcDevelopmentLength.aciSbcCompression(80.0, 420.0, 20.0)
        assertEquals(0.043 * 420.0 * 20.0, r.formulaLength, 1e-9)
        assertEquals(361.2, r.formulaLength, 1e-6)
    }

    @Test
    fun branchAGovernsAtHighYield() {
        // f'c 30, fy 500, db 20: (a) 438.18 mm, (b) 430.00 mm; (a) governs.
        val r = RcDevelopmentLength.aciSbcCompression(30.0, 500.0, 20.0)
        assertEquals(438.1780, r.formulaLength, 1e-3)
        assertTrue(r.formulaLength > 0.043 * 500.0 * 20.0)
    }

    @Test
    fun basisNamesTheClausesAndNoPage() {
        val basis = RcDevelopmentLength.aciSbcCompression(30.0, 420.0, 16.0).basis
        assertTrue(basis, basis.contains("25.4.9.2"))
        assertTrue(basis, basis.contains("25.4.9.1(b)"))
        assertTrue(basis, !basis.contains("page", ignoreCase = true))
        assertTrue(basis, !basis.contains("p."))
    }

    @Test
    fun bundleFactorIsOneTwoThreeFour() {
        assertEquals(1.0, RcDevelopmentLength.aciSbcBundledFactor(1), 1e-9)
        assertEquals(1.0, RcDevelopmentLength.aciSbcBundledFactor(2), 1e-9)
        assertEquals(1.20, RcDevelopmentLength.aciSbcBundledFactor(3), 1e-9)
        assertEquals(1.33, RcDevelopmentLength.aciSbcBundledFactor(4), 1e-9)
    }

    @Test
    fun bundleOfFiveIsRefused() {
        // 25.6.1.1 limits a bundle to four bars; the factor must not invent a value for five.
        try {
            RcDevelopmentLength.aciSbcBundledFactor(5)
            fail("a five-bar bundle has no factor in 25.6.1.5")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("four"))
        }
        try {
            RcDevelopmentLength.aciSbcBundledFactor(0)
            fail("zero bars is not a bundle")
        } catch (expected: IllegalArgumentException) {
            // refused
        }
    }

    @Test
    fun threeBarBundleOnTheTensionLength() {
        // fc' 30, fy 420, db 25, other cases, large bar k = 1.1: ld = 420/(1.1*sqrt(30))*25 = 1742.75 mm;
        // 25.6.1.5 for three bars: 1.20 * 1742.75 = 2091.30 mm.
        val ld = RcDevelopmentLength.aciSbcTension(30.0, 420.0, 25.0, smallBarLimitMm = 20.0).length
        assertEquals(1742.7536, ld, 1e-3)
        assertEquals(2091.3043, ld * RcDevelopmentLength.aciSbcBundledFactor(3), 1e-3)
    }
}
