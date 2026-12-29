package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

/**
 * The circular section's own P-M model: the concrete as the circle, the bars on the ring, strain compatibility.
 *
 * The expected numbers come from a strain-compatibility model of exactly these mechanics validated against the app's
 * own rectangular diagram before it was applied to the circle: ECPColumn.generateInteractionDiagram on 400 x 400 with
 * Ast 1600, fcu 30, fy 420 gives 126.66 kN.m at Pu 1838.47, 72.77 at 2266.36, 7.28 at 2658.40 and 2717.63 kN at pure
 * compression, and the model reproduced 126.66, 72.55, 7.28 and 2717.63. The circle values below are that validated
 * model's, not this class's own output, so the test holds the class to an independent answer.
 */
class CircularSectionPmTest {

    private val fcu = 30.0
    private val fy = 420.0
    private val fc = 0.67 * fcu / 1.5
    private val fs = fy / 1.15
    private val diameterMm = 400.0
    private val barCount = 8
    private val barDiaMm = 16.0
    private val coverToCentreMm = 50.0
    private val bars = CircularSectionPm.ringBars(diameterMm, barCount, coverToCentreMm, barDiaMm)
    private val steelArea = barCount * PI * barDiaMm * barDiaMm / 4.0

    private fun capacityAt(puKn: Double) = CircularSectionPm.momentAtAxial(
        diameterMm = diameterMm, bars = bars,
        concreteStressMpa = fc, steelStressMpa = fs, steelModulusMpa = 200000.0,
        ultimateConcreteStrain = 0.003, beta1 = 0.8, axialKn = puKn, resistanceFactor = { 1.0 }
    )

    @Test
    fun `the bars sit on the ring the cover puts them on`() {
        val radius = diameterMm / 2.0 - coverToCentreMm
        bars.forEach { bar ->
            assertEquals("every bar is on the ring", radius,
                kotlin.math.sqrt(bar.xMm * bar.xMm + bar.yMm * bar.yMm), 1e-9)
        }
        assertEquals("the steel is the bars asked for", steelArea, bars.sumOf { it.areaMm2 }, 1e-9)
    }

    @Test
    fun `pure compression is the whole circle plus the steel, and nothing above it is formed`() {
        val curve = CircularSectionPm.curve(
            diameterMm, bars, fc, fs, 200000.0, 0.003, 0.8, CircularSectionPm.depthLadder(diameterMm)
        )
        val r = diameterMm / 2.0
        val expected = (fc * PI * r * r + steelArea * (fs - fc)) / 1000.0
        assertEquals("the curve's top is the section's own pure compression", expected, curve.last().axialKn, 1e-6)
        val above = capacityAt(expected + 50.0)
        assertFalse("a load above pure compression has no capacity to report", above.formed)
        assertTrue("and it says why: ${above.reason}", above.reason.contains("pure compression"))
    }

    @Test
    fun `the capacity at an axial load is the validated model's number`() {
        // 110.6 kN.m at Pu 1000 kN for D 400, 8 Dia 16 on a ring at r = 150, fcu 30, fy 420.
        assertEquals(110.6, capacityAt(1000.0).designMomentKnM, 0.15)
        assertTrue("capacity falls as the axial load rises",
            capacityAt(1500.0).designMomentKnM < capacityAt(1000.0).designMomentKnM)
        assertTrue("and rises again below it",
            capacityAt(500.0).designMomentKnM > capacityAt(1000.0).designMomentKnM)
    }

    @Test
    fun `the ring is weaker than the equal-area square, which is why the square does not fail safe`() {
        val ring = capacityAt(1000.0).designMomentKnM
        val side = kotlin.math.sqrt(PI * diameterMm * diameterMm / 4.0)
        val a = steelArea * fs / (fc * side)
        val z = minOf(0.95 * (side - coverToCentreMm), (side - coverToCentreMm) - a / 2.0)
        val equalAreaSquare = steelArea * fs * z / 1e6
        assertTrue(
            "the equal-area square reads ${"%.1f".format(equalAreaSquare)} against the ring's ${"%.1f".format(ring)}",
            equalAreaSquare > ring * 1.20
        )
    }

    @Test
    fun `a bar count that does not fit on the ring is refused, not placed`() {
        // The refusal is a value now, not a throw: ringBars returns no bars and ringRefusal carries the sentence.
        val tooMany = CircularSectionPm.ringRefusal(diameterMm, 400, coverToCentreMm, barDiaMm)
        assertNotNull("400 Dia 16 bars cannot sit on a 300 mm ring", tooMany)
        assertTrue("and the refusal names the bars: $tooMany", tooMany!!.contains("Dia 16"))
        assertTrue("and it returns no bars at all",
            CircularSectionPm.ringBars(diameterMm, 400, coverToCentreMm, barDiaMm).isEmpty())
        assertNotNull("a cover past the radius leaves no ring",
            CircularSectionPm.ringRefusal(diameterMm, 8, 210.0, barDiaMm))
    }
}
