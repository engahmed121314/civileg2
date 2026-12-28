package com.civileg.app.domain.calculations.sbc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * The SBC column shear design must take its effective depth from the section it is designing.
 *
 * It used to be `d = depth - cover - 10.0 - 8.0`, an 18 mm deduction that stood in for a Dia 10 tie and a Dia 16
 * bar whatever the member was. That is exactly the effective depth of a 300 deep column with 50 cover, a Dia 10
 * tie and Dia 16 bars - 232 mm - and of nothing else. Every other section was designed on a depth it does not
 * have, always 18 - (tie + bar/2) mm too deep, so Vc, the required A_sv/s, the capacity and the utilization were
 * all formed on the wrong depth in the unsafe direction.
 *
 * The numbers below are the design's own phiVc in kN. The value the old constant produced sits beside each
 * assertion so the tolerance can be read as what it is: wide enough for the correct depth, too tight for the
 * constant's.
 */
class SbcColumnEffectiveDepthTest {

    private val column = SBCColumn()

    private fun phiVc(width: Double, depth: Double, bar: Double, tie: Double = 10.0): Double =
        column.calculateShearDesign(
            Vu = 150.0,
            width = width,
            depth = depth,
            fcu = 30.0,
            fy = 420.0,
            cover = 50.0,
            longitudinalBarDia = bar,
            tieDiaMm = tie,
        ).phiVc

    @Test
    fun `a 300 deep column on Dia 20 bars uses its own effective depth`() {
        // d = 300 - 50 - 10 - 20/2 = 230 mm. The old constant read 232 mm and gave phiVc = 43.47 kN.
        assertEquals(43.10, phiVc(width = 300.0, depth = 300.0, bar = 20.0), 0.10)
    }

    @Test
    fun `a 600 deep column on Dia 25 bars uses its own effective depth`() {
        // d = 600 - 50 - 10 - 25/2 = 527.5 mm. The old constant read 532 mm and gave phiVc = 199.38 kN.
        assertEquals(197.69, phiVc(width = 600.0, depth = 600.0, bar = 25.0), 0.50)
    }

    @Test
    fun `the section the old constant was written for is unchanged`() {
        // d = 300 - 50 - 10 - 16/2 = 232 mm, which is where 232 came from. This case agrees with the old code.
        assertEquals(43.47, phiVc(width = 300.0, depth = 300.0, bar = 16.0), 0.10)
    }

    @Test
    fun `a tie the section cannot hold refuses instead of falling back`() {
        // d = 300 - 50 - 10 - 500/2 = -10 mm: no effective depth exists, so there is no shear design to report.
        assertThrows(IllegalArgumentException::class.java) {
            phiVc(width = 300.0, depth = 300.0, bar = 500.0)
        }
    }
}
