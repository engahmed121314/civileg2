package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

/**
 * ECP 203 6-4-7 (ح): the links' volume is at least 0.25 per cent of the concrete volume.
 *
 * The page used to print that this was not computed because the print states no length for the volume. The length is in
 * both the numerator and the denominator and cancels, so the rule is a minimum on A_st/s - 0.0025 x Ag / p - and these
 * cases hold it to hand figures on a section where it does not bind and on the section where it does.
 */
class EcpColumnTieVolumeTest {

    private fun design(b: Double, cover: Double, shear: Double, perimeter: Double?) = EcpColumnShear.design(
        shearKn = shear, axialKn = 500.0, widthMm = b, effectiveDepthMm = b - cover - 20.0,
        grossAreaMm2 = b * b, fcuMpa = 30.0, fyMpa = 360.0,
        largestLongitudinalBarMm = 20.0, smallestLongitudinalBarMm = 20.0,
        linkPerimeterMm = perimeter
    )

    private fun perimeterOf(b: Double, cover: Double) = 2.0 * ((b - 2 * cover) + (b - 2 * cover))

    @Test
    fun `a 300 square needs 0_281 and the detailing maximum provides 0_785`() {
        // p = 2 x (200 + 200) = 800 mm, Ag = 90000 mm2: 0.0025 x 90000 / 800 = 0.281 mm2/mm. Two Dia 10 legs at the
        // 200 mm detailing maximum give 157.08 / 200 = 0.785, so the volume rule is not what sizes the ties here -
        // which is why its absence went unnoticed on ordinary columns.
        val r = design(300.0, 50.0, 10.0, perimeterOf(300.0, 50.0))
        assertEquals("the clause's own minimum on a 300 square", 0.28125, r.minimumSteelPerSpacingMm2PerMm!!, 1e-6)
        val provided = 2.0 * PI * 10.0 * 10.0 / 4.0 / 200.0
        assertEquals(0.7854, provided, 1e-4)
        assertTrue("the detailing maximum satisfies the volume rule on an ordinary column", provided > r.minimumSteelPerSpacingMm2PerMm!!)
    }

    @Test
    fun `a 1200 square needs 0_818 and the same ties provide 0_785, so the rule is the one that fails`() {
        // p = 2 x (1100 + 1100) = 4400 mm, Ag = 1440000 mm2: 0.0025 x 1440000 / 4400 = 0.818 mm2/mm against the same
        // 0.785 provided. This is the section where 6-4-7 (ح) governs and nothing else on the page says so.
        val r = design(1200.0, 50.0, 400.0, perimeterOf(1200.0, 50.0))
        assertEquals("the clause's minimum on a 1200 square", 0.818182, r.minimumSteelPerSpacingMm2PerMm!!, 1e-5)
        val provided = 2.0 * PI * 10.0 * 10.0 / 4.0 / 200.0
        assertTrue("and the ties that pass on a 300 square fail here", provided < r.minimumSteelPerSpacingMm2PerMm!!)
    }

    @Test
    fun `a 1400 square is 20 per cent short`() {
        val r = design(1400.0, 50.0, 500.0, perimeterOf(1400.0, 50.0))
        assertEquals(0.942308, r.minimumSteelPerSpacingMm2PerMm!!, 1e-5)
    }

    @Test
    fun `no perimeter supplied is not computed, and says so by being null`() {
        // A caller that does not know the section's outline must not get a ratio formed on an invented perimeter.
        assertNull(design(300.0, 50.0, 10.0, null).minimumSteelPerSpacingMm2PerMm)
    }
}
