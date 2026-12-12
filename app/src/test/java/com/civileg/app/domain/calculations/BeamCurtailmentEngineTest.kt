package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.beam.BeamBarCurtailment
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the engine does with the bottom-bar curtailment of a single span, and what it does when it cannot.
 *
 * The placement numbers are pinned in BeamBarCurtailment's own terms elsewhere; this test is about the two ends of the
 * contract: a case whose cut-off cannot be solved refuses and says why, and a case it does solve carries a length that
 * matches its own two cut-offs and a bar count that keeps the one-third rule.
 *
 * The refusal is the important half. A propped cantilever carries hogging at one end and none at the other, so the two
 * cut-offs are not the same length and there is no single symmetric bar to schedule. Averaging them would be a
 * fabricated length on a money surface, which is the defect the SBC path already has in its span/3 and span/6
 * fallbacks; nothing of that kind travels here.
 */
class BeamCurtailmentEngineTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun beam(support: CalculatorEngine.SupportType) = engine.designBeam(
        width = 250.0, height = 600.0, span = 6.0, fcu = 30.0, fy = 420.0,
        deadLoad = 25.0, liveLoad = 15.0, preferredDiameter = 16,
        code = DesignCode.ECP, supportType = support
    )

    private fun curtailmentOf(support: CalculatorEngine.SupportType): BeamBarCurtailment.Result {
        val r = beam(support)
        return r.curtailment ?: error("every beam result must carry a curtailment row, even when it refuses one")
    }

    @Test
    fun aProppedCantileverRefusesACurtailmentInsteadOfAveragingItsTwoCutOffs() {
        val c = curtailmentOf(CalculatorEngine.SupportType.FIXED_HINGED)
        assertEquals(
            "a propped cantilever has no symmetric cut-off: ${c.reason}",
            BeamBarCurtailment.Status.NOT_COMPUTABLE, c.status
        )
        assertFalse("and no bar is reported as curtailed", c.isCurtailed)
        assertEquals("no bar length is invented", 0, c.barsCurtailed)
        assertEquals("no cut length is invented", 0.0, c.curtailedBarLengthMm, 1e-9)
        assertEquals("no cut-off position is invented", 0.0, c.cutFromSupportAxisMm, 1e-9)
        assertTrue("the result must say why: '${c.reason}'", c.reason.contains("not symmetric"))
    }

    @Test
    fun aCantileverIsNotCurtailedEither() {
        val c = curtailmentOf(CalculatorEngine.SupportType.CANTILEVER)
        assertFalse("a cantilever is in hogging over its whole length, so no bottom bar is released: ${c.reason}", c.isCurtailed)
        assertTrue("and it must say so: '${c.reason}'", c.reason.isNotEmpty())
    }

    @Test
    fun aCurtailedSpanCarriesALengthThatMatchesItsOwnCutOffs() {
        val c = curtailmentOf(CalculatorEngine.SupportType.HINGED_HINGED)
        if (!c.isCurtailed) {
            // A refusal is a legitimate answer for a case whose bottom steel is the code minimum, but it must be a
            // refusal with a sentence, never an empty result.
            assertTrue("a refusal carries a reason: '${c.reason}'", c.reason.isNotEmpty())
            return
        }
        assertEquals(
            "the cut length is the span less the two cut-offs the engine reported",
            6000.0 - 2.0 * c.cutFromSupportAxisMm, c.curtailedBarLengthMm, 1e-6
        )
        assertTrue(
            "the cut-off is inside the span and short of mid-span: ${c.cutFromSupportAxisMm} mm",
            c.cutFromSupportAxisMm > 0.0 && c.cutFromSupportAxisMm < 3000.0
        )
        assertTrue(
            "at least one third of the bottom layer runs into the support: ${c.barsKeptFullLength} of ${c.barsKeptFullLength + c.barsCurtailed}",
            c.barsKeptFullLength * 3 >= c.barsKeptFullLength + c.barsCurtailed
        )
        assertTrue(
            "and never fewer than two: ${c.barsKeptFullLength}",
            c.barsKeptFullLength >= 2
        )
        assertTrue("the extension is reported", c.extensionMm > 0.0)
        assertTrue(
            "the cut-off is the point where the bars that stay carry the moment, so it is inside the span's own moment range",
            c.momentAtCutKnM > 0.0 && c.momentAtCutKnM < c.maxMomentKnM
        )
    }
}
