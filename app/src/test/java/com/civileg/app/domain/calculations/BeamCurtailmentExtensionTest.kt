package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.beam.BeamBarCurtailment
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The extension past the cut-off, pinned to the printed terms rather than to whatever the code produces.
 *
 * ECP 203/2025 4-2-5-4 (a) prints the lap length past a point of zero moment as the larger of
 * (0.3 d + 10 db), (0.3 d + L/20) and d. The figure numbered 25-4 labels the same distance as
 * (0.7 d or 10 db) or L/20. The print disagrees with itself, so the greater of every term either reading carries is
 * taken: d, 0.3 d + 10 db, 0.3 d + L/20, 0.7 d, 10 db, L/20.
 *
 * The case here is chosen so that the L/20 terms govern, which is the case the older two-term formula got wrong: a
 * 9.00 m span on a 250 x 500 beam. d is the design's own and it is derived, not typed: 500 less the ECP cover of 40,
 * less the link the shear design adopts (10 mm from 250 mm width up, ECPBeam's own rule), less half the largest bar the
 * flexure design landed on (22 mm here) = 439 mm. Then L/20 = 450 and 0.3 d + L/20 = 131.7 + 450 = 581.7 mm, against
 * 439 mm from d alone, 307.3 mm from 0.7 d and at most 220 mm from 10 db. A beam this slender is where the missing term
 * bites; on the 6.00 m test case of the curtailment row, d governs and this test would pass on the old formula, which
 * is why it does not use that case.
 */
class BeamCurtailmentExtensionTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun longSpan() = engine.designBeam(
        width = 250.0, height = 500.0, span = 9.0, fcu = 30.0, fy = 420.0,
        deadLoad = 8.0, liveLoad = 4.0, preferredDiameter = 16,
        code = DesignCode.ECP, supportType = CalculatorEngine.SupportType.HINGED_HINGED
    )

    @Test
    fun theExtensionIsTheGreaterOfEveryPrintedTermAndLOverTwentyGovernsHere() {
        val r = longSpan()
        val c = r.curtailment!!
        assertEquals(BeamBarCurtailment.Status.CURTAILED, c.status)
        // d is the design's own, and the two numbers it is made of are asserted here rather than assumed, so this
        // derivation cannot drift away from the engine's d without the test saying so.
        assertEquals("the link on a 250 mm wide ECP beam is the 10 mm one", 10.0, r.stirrups.diameter.toDouble(), 1e-9)
        val mainBarMm = maxOf(r.reinforcementTop.diameter, r.reinforcementBottom.diameter, 16).toDouble()
        assertEquals("the largest bar the design landed on", 22.0, mainBarMm, 1e-9)
        val d = 500.0 - 40.0 - r.stirrups.diameter - mainBarMm / 2.0
        assertEquals("d = 500 - 40 cover - 10 link - 11 half of a 22 mm bar", 439.0, d, 1e-9)
        val db = r.reinforcementBottom.diameter.toDouble()
        val spanMm = 9000.0
        // d = 439, 0.7 d = 307.3, L/20 = 450, 0.3 d + L/20 = 581.7. The 10 db term is at most 220 mm on this case.
        assertEquals(581.7, c.extensionMm, 0.05)
        assertEquals(
            "the extension is the greatest of every term either reading of the print carries",
            maxOf(d, 0.3 * d + 10.0 * db, 0.3 * d + spanMm / 20.0, 0.7 * d, 10.0 * db, spanMm / 20.0),
            c.extensionMm, 0.05
        )
        assertTrue("the L/20 term must exceed the d term on this case", c.extensionMm > d)
        assertTrue("the L/20 term must exceed 0.3 d + 10 db on this case", c.extensionMm > 0.3 * d + 10.0 * db)
    }

    @Test
    fun theCutIsMeasuredFromTheSupportAxisAndTheBarLengthFollowsFromIt() {
        val c = longSpan().curtailment!!
        assertEquals(BeamBarCurtailment.Status.CURTAILED, c.status)
        assertEquals(9000.0 - 2.0 * c.cutFromSupportAxisMm, c.curtailedBarLengthMm, 0.05)
        assertTrue("the cut-off must sit inside the span and short of mid-span",
            c.cutFromSupportAxisMm > 0.0 && c.cutFromSupportAxisMm < 4500.0)
        assertTrue("the extension is part of the cut-off", c.cutFromSupportAxisMm > c.extensionMm)
    }
}
