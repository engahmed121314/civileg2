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
 * ECP 203/2025 4-2-5-4 (a) on printed page 4-56 prints the lap length past a point of zero moment as the larger of
 * (0.3 d + 10 db), (0.3 d + L/20) and d. The figure numbered 25-4 on printed page 4-55 labels the same distance as
 * (0.7 d or 10 db) or L/20. The print disagrees with itself, so the greater of every term either reading carries is
 * taken: d, 0.3 d + 10 db, 0.3 d + L/20, 0.7 d, 10 db, L/20.
 *
 * The case here is chosen so that the L/20 terms govern, which is the case the older two-term formula got wrong: a
 * 9.00 m span on a 250 x 500 beam, so d = 500 - 40 cover - 8 stirrup - 8 half of a 16 mm bar = 444 mm, and
 * 0.3 d + L/20 = 133.2 + 450 = 583.2 mm against 444 mm from d alone and 293.2 mm from 0.3 d + 10 db. A beam this
 * slender is where the missing term bites; on the 6.00 m test case of the curtailment row, d governs and this test
 * would pass on the old formula, which is why it does not use that case.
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
        val c = longSpan().curtailment!!
        assertEquals(BeamBarCurtailment.Status.CURTAILED, c.status)
        // d = 444, 0.3 d + 10 db = 293.2, 0.7 d = 310.8, 10 db = 160, L/20 = 450, 0.3 d + L/20 = 583.2
        assertEquals(583.2, c.extensionMm, 0.05)
        assertTrue("the L/20 term must exceed the d term on this case", c.extensionMm > 444.0)
        assertTrue("the L/20 term must exceed 0.3 d + 10 db on this case", c.extensionMm > 293.2)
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
