package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIBeam
import com.civileg.app.domain.calculations.sbc.SBCBeam
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.SupportCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Table 9.3.1.1, all four rows, in one place.
 *
 * The table prints a row for a member continuous at one end and simply supported at the other
 * (l/18.5 for beams). The app had no value for that case, so a propped beam was checked on the
 * simply supported row and the one-end row was silently dropped. This test pins all four rows for
 * both engines that read the table, so a row cannot go missing again without failing here.
 *
 * fy is 420 MPa, which makes 9.3.1.1.1's factor 0.4 + 420/700 = 1.0 exactly, so the ratio is the
 * plain span/depth over the row value and the expected numbers below are the table's own.
 */
class BeamDeflectionTable9311Test {

    private val span = 6000.0   // mm, passed in metres below
    private val totalDepth = 500.0
    private val fy = 420.0

    /** span/depth is 12.0 at these inputs, so the ratio against a row is 12 divided by the row. */
    private fun expectedRatio(row: Double) = 12.0 / row

    private fun aci(condition: SupportCondition) = ACIBeam().checkDeflection(
        span = span / 1000.0,
        totalDepth = totalDepth,
        reinforcementRatio = 0.01,
        supportCondition = condition,
        fy = fy
    )

    private fun sbc(condition: SupportCondition) = SBCBeam().checkDeflection(
        span = span / 1000.0,
        totalDepth = totalDepth,
        reinforcementRatio = 0.01,
        supportCondition = condition,
        fy = fy
    )

    @Test
    fun everyLaneSaysItIsAnExemptionRatherThanComputingZeroMillimetres() {
        // 9.3.1.1 permits omitting the calculation when the depth limit is met, so both lanes compare a ratio and
        // compute no deflection. The card prints the sentence and never the millimetre pair, which on this path is a
        // zero the engine deliberately did not fill: the ACI lane used to reach the sheet as "0.0 mm / 16.0 mm", which
        // reads as a pass by a huge margin rather than as a check that was never run in millimetres.
        val aciResult = aci(SupportCondition.SIMPLY_SUPPORTED)
        val sbcResult = sbc(SupportCondition.SIMPLY_SUPPORTED)
        for (r in listOf(aciResult, sbcResult)) {
            assertTrue("the lane must say no deflection was computed: ${r.message}", r.message.contains("not computed"))
            assertTrue("and name the table it checked: ${r.message}", r.message.contains("9.3.1.1"))
            assertEquals("no millimetre value is invented", 0.0, r.calculatedDeflection, 1e-9)
            assertTrue(
                "the ratio pair is what the card prints: ${r.ratioActual} / ${r.ratioLimit}",
                r.ratioActual > 0.0 && r.ratioLimit > 0.0
            )
        }
        // The two lanes differ on the allowable millimetre field, and the difference is real rather than an
        // oversight. ACI's result carries the Table 24.2.2 limit a computed deflection would be judged against -
        // span / 240, which is 25.0 mm at this 6.0 m span - because the limit exists even though this path does not
        // compute a deflection to compare it with. SBC fills nothing there: its limit is not implemented on that
        // side yet, which is its own row and not this one. Pinning both sides is the point - a change that zeroed
        // ACI's field would pass a looser assertion, and one that invented a limit for SBC would pass too.
        assertEquals("ACI carries the real L/240 limit", 25.0, aciResult.allowableDeflection, 1e-9)
        assertEquals("SBC fills nothing: its limit is not implemented there yet", 0.0, sbcResult.allowableDeflection, 1e-9)
    }

    @Test
    fun `ACI reads the four rows of Table 9_3_1_1`() {
        assertEquals(expectedRatio(16.0), aci(SupportCondition.SIMPLY_SUPPORTED).ratio, 1e-6)
        assertEquals(expectedRatio(18.5), aci(SupportCondition.ONE_END_CONTINUOUS).ratio, 1e-6)
        assertEquals(expectedRatio(21.0), aci(SupportCondition.CONTINUOUS).ratio, 1e-6)
        assertEquals(expectedRatio(8.0), aci(SupportCondition.CANTILEVER).ratio, 1e-6)
    }

    @Test
    fun `SBC reads the four rows of Table 9_3_1_1`() {
        assertEquals(expectedRatio(16.0), sbc(SupportCondition.SIMPLY_SUPPORTED).ratio, 1e-6)
        assertEquals(expectedRatio(18.5), sbc(SupportCondition.ONE_END_CONTINUOUS).ratio, 1e-6)
        assertEquals(expectedRatio(21.0), sbc(SupportCondition.CONTINUOUS).ratio, 1e-6)
        assertEquals(expectedRatio(8.0), sbc(SupportCondition.CANTILEVER).ratio, 1e-6)
    }

    @Test
    fun `the one end row sits between simply supported and both ends continuous`() {
        val simple = aci(SupportCondition.SIMPLY_SUPPORTED).ratio
        val oneEnd = aci(SupportCondition.ONE_END_CONTINUOUS).ratio
        val bothEnds = aci(SupportCondition.CONTINUOUS).ratio
        assertTrue("one end must be looser than simply supported", oneEnd < simple)
        assertTrue("one end must be stricter than both ends continuous", oneEnd > bothEnds)
    }

    @Test
    fun `a beam that only passes on the one end row passes there and fails on simply supported`() {
        // span/depth 18.0 passes l/18.5 and fails l/16: exactly the beam the missing row used to fail.
        val deepSpan = 18.0 * totalDepth / 1000.0
        val oneEnd = ACIBeam().checkDeflection(deepSpan, totalDepth, 0.01, SupportCondition.ONE_END_CONTINUOUS, fy)
        val simple = ACIBeam().checkDeflection(deepSpan, totalDepth, 0.01, SupportCondition.SIMPLY_SUPPORTED, fy)
        assertTrue(oneEnd.isSafe)
        assertFalse(simple.isSafe)
    }

    @Test
    fun `the beam selector maps one end fixed to the one end row`() {
        assertEquals(SupportCondition.ONE_END_CONTINUOUS, CalculatorEngine.SupportType.FIXED_HINGED.toDomain())
        assertEquals(SupportCondition.CANTILEVER, CalculatorEngine.SupportType.CANTILEVER.toDomain())
        assertEquals(SupportCondition.SIMPLY_SUPPORTED, CalculatorEngine.SupportType.HINGED_HINGED.toDomain())
        assertEquals(SupportCondition.SIMPLY_SUPPORTED, CalculatorEngine.SupportType.ROLLER_HINGED.toDomain())
        // Both ends fixed is continuous for the deflection table, so the continuous row applies.
        assertEquals(SupportCondition.CONTINUOUS, CalculatorEngine.SupportType.FIXED_FIXED.toDomain())
    }
}
