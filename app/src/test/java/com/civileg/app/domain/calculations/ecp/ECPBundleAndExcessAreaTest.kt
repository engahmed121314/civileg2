package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * Bundled bars and the excess-area reduction of the ECP development length.
 *
 * Both come from the development length clause and its items: item و gives the equivalent diameter of a bundle,
 * 1.40 phi for two bars and 1.70 phi for three and nothing for four; item ز permits Ld to be multiplied by
 * As required / As provided in a member in bending where the steel provided exceeds the steel required.
 *
 * Every expected number below is worked out from Eq [4-66] and Eq [4-67] by hand, never read back from the engine.
 * They were not run by the author.
 */
class ECPBundleAndExcessAreaTest {

    /** Eq [4-67]: fbu = 0.30 sqrt(fcu / gammaC), gammaC 1.5. */
    private fun fbu(fcu: Double) = 0.30 * sqrt(fcu / 1.5)

    @Test
    fun twoBarBundle_uses140Phi() {
        // phi_e = 1.40 * 16 = 22.4 mm; Ld = 0.75 * (400/1.15) / (4 * 1.2247) * 22.4 = 1192.8 mm,
        // above the 40 * 22.4 = 896 mm minimum, so the formula is what shows.
        val single = RcDevelopmentLength.ecpTension(fcuMpa = 25.0, fyMpa = 400.0, dbMm = 16.0)
        val bundle = RcDevelopmentLength.ecpTension(fcuMpa = 25.0, fyMpa = 400.0, dbMm = 16.0, barsInBundle = 2)

        assertEquals(22.4, RcDevelopmentLength.bundleEquivalentDiameterMm(16.0, 2), 1e-9)
        assertEquals(1192.8, bundle.formulaLength, 1.0)
        assertEquals(896.0, bundle.minimum, 1e-9)
        assertEquals(1192.8, bundle.length, 1.0)
        assertEquals("the bundle length is 1.40 times the single bar's", 1.40, bundle.formulaLength / single.formulaLength, 1e-9)
    }

    @Test
    fun threeBarBundle_uses170Phi() {
        // phi_e = 1.70 * 16 = 27.2 mm; Ld = 53.25 * 27.2 = 1448.4 mm against the 40 * 27.2 = 1088 mm minimum.
        val single = RcDevelopmentLength.ecpTension(fcuMpa = 25.0, fyMpa = 400.0, dbMm = 16.0)
        val bundle = RcDevelopmentLength.ecpTension(fcuMpa = 25.0, fyMpa = 400.0, dbMm = 16.0, barsInBundle = 3)

        assertEquals(27.2, RcDevelopmentLength.bundleEquivalentDiameterMm(16.0, 3), 1e-9)
        assertEquals(1448.4, bundle.formulaLength, 1.0)
        assertEquals(1088.0, bundle.minimum, 1e-9)
        assertEquals(1.70, bundle.formulaLength / single.formulaLength, 1e-9)
    }

    @Test
    fun fourBarBundle_isRefusedBecauseThePrintGivesNoFactorForIt() {
        val thrown = assertThrows(IllegalArgumentException::class.java) {
            RcDevelopmentLength.ecpTension(fcuMpa = 25.0, fyMpa = 400.0, dbMm = 16.0, barsInBundle = 4)
        }
        assertTrue(
            "the message must say the print gives no factor for four bars, not that the input is odd: ${thrown.message}",
            thrown.message.orEmpty().contains("none for four")
        )
        assertThrows(IllegalArgumentException::class.java) {
            RcDevelopmentLength.bundleEquivalentDiameterMm(16.0, 5)
        }
    }

    @Test
    fun compressionBundle_usesTheEquivalentDiameterInTheFormulaAndTheMinimum() {
        // phi_e = 22.4 mm; formula = 0.45 * (500/1.15) / (4 * 1.2247) * 22.4 = 894.6 mm,
        // under the 40 * 22.4 = 896 mm minimum, so the minimum governs here.
        val r = RcDevelopmentLength.ecpCompression(fcuMpa = 25.0, fyMpa = 500.0, dbMm = 16.0, barsInBundle = 2)
        assertEquals(894.6, r.formulaLength, 1.0)
        assertEquals(896.0, r.minimum, 1e-9)
        assertEquals(896.0, r.length, 1e-9)
    }

    @Test
    fun excessAreaReduction_multipliesTheFormulaLength() {
        // fcu 30, fy 500, phi 20: Ld = 0.75 * (500/1.15) / (4 * 1.3416) * 20 = 1215.2 mm, minimum 800 mm.
        // At As required / As provided = 0.70 the formula falls to 850.7 mm, still above the minimum.
        val full = RcDevelopmentLength.ecpTension(fcuMpa = 30.0, fyMpa = 500.0, dbMm = 20.0)
        val reduced = RcDevelopmentLength.ecpTension(
            fcuMpa = 30.0, fyMpa = 500.0, dbMm = 20.0, asRequiredOverAsProvided = 0.70
        )
        assertEquals(1215.2, full.formulaLength, 1.0)
        assertEquals(850.7, reduced.formulaLength, 1.0)
        assertEquals(800.0, reduced.minimum, 1e-9)
        assertEquals(850.7, reduced.length, 1.0)
        assertTrue("the reduction note names the item", reduced.basis.contains("item ز"))
    }

    @Test
    fun excessAreaReduction_doesNotReduceTheMinimum() {
        // The same bar at As required / As provided = 0.50: the formula falls to 607.6 mm, under the 800 mm
        // minimum, which is not reduced. The print does not say the minimum moves, so it does not move here.
        val r = RcDevelopmentLength.ecpTension(
            fcuMpa = 30.0, fyMpa = 500.0, dbMm = 20.0, asRequiredOverAsProvided = 0.50
        )
        assertEquals(607.6, r.formulaLength, 1.0)
        assertEquals(800.0, r.length, 1e-9)
    }

    @Test
    fun excessAreaRatio_aboveOneOrZeroIsRefusedRatherThanClamped() {
        // Above 1.0 would be steel provided less than steel required, which the item does not permit.
        assertThrows(IllegalArgumentException::class.java) {
            RcDevelopmentLength.ecpTension(fcuMpa = 30.0, fyMpa = 500.0, dbMm = 20.0, asRequiredOverAsProvided = 1.20)
        }
        assertThrows(IllegalArgumentException::class.java) {
            RcDevelopmentLength.ecpTension(fcuMpa = 30.0, fyMpa = 500.0, dbMm = 20.0, asRequiredOverAsProvided = 0.0)
        }
    }

    @Test
    fun defaults_areUnchangedForASingleBarWithNoReduction() {
        // The numbers the caller got before this change: fcu 30, fy 400, phi 16 straight ribbed bar.
        val r = RcDevelopmentLength.ecpTension(fcuMpa = 30.0, fyMpa = 400.0, dbMm = 16.0)
        assertEquals(48.61 * 16.0, r.formulaLength, 1.0)
        assertEquals(640.0, r.minimum, 1e-9)
        assertTrue("a single bar carries no bundle note", !r.basis.contains("bundle"))
        assertTrue("no reduction note when no ratio is given", !r.basis.contains("item ز"))
    }
}
