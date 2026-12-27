// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.aci.ACIBeam
import com.civileg.app.domain.calculations.ecp.ECPBeam
import com.civileg.app.domain.calculations.sbc.SBCBeam
import com.civileg.app.domain.entities.SupportCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * All three beam engines check deflection with the code's span/depth table - ECP 203-2025 Table 4-10,
 * ACI 318 Table 9.3.1.1, SBC 304 Table 9.3.1.1 - and that method compares a ratio, not a deflection in millimetres.
 * These pin the pair it compared, because the surface that prints the table's verdict has to print that pair: the two
 * millimetre fields are 0.0 on this path, and a row built from them read "0.00 mm" against "0.00 mm".
 *
 * Hand numbers, a 500 mm deep beam on a 6.0 m span: Ln/t = 6000 / 500 = 12.0.
 *   ECP Table 4-10 simply supported row is 12; the Eq 4-81 factor is 0.40 + 420/700 = 1.00 at fy 420, so the limit is
 *   12.0 and the ratio is exactly 1.00.
 *   ACI Table 9.3.1.1 simply supported row is l/16, and SBC Table 9.3.1.1 prints the same 16 for that row, so on the
 *   same section the limit is 16.0 and the ratio is 0.75.
 *   ECP Table 4-10 note b caps the table at a 6 m span (2 m for a cantilever) and fy 500: a 7.0 m span is outside it,
 *   Ln/t = 14.0 there, and the table gives no verdict at all.
 */
class BeamDeflectionRatioTest {

    private val depth = 500.0

    private fun ecp(spanM: Double, fy: Double = 420.0) = ECPBeam().checkDeflection(
        span = spanM,
        totalDepth = depth,
        reinforcementRatio = 0.01,
        supportCondition = SupportCondition.SIMPLY_SUPPORTED,
        fy = fy
    )

    private fun aci(spanM: Double) = ACIBeam().checkDeflection(
        span = spanM,
        totalDepth = depth,
        reinforcementRatio = 0.01,
        supportCondition = SupportCondition.SIMPLY_SUPPORTED,
        fy = 420.0
    )

    private fun sbc(spanM: Double) = SBCBeam().checkDeflection(
        span = spanM,
        totalDepth = depth,
        reinforcementRatio = 0.01,
        supportCondition = SupportCondition.SIMPLY_SUPPORTED,
        fy = 420.0
    )

    @Test
    fun `ECP reports the Ln over t it compared against the Table 4-10 row`() {
        val d = ecp(6.0)
        assertEquals("Ln/t of 6.0 m on a 500 mm deep beam", 12.0, d.ratioActual, 1e-9)
        assertEquals("Table 4-10 simply supported row, factor 1.00 at fy 420", 12.0, d.ratioLimit, 1e-9)
        assertTrue("the table applies to a 6 m span", d.tableApplies)
        assertTrue("12.0 against 12.0 is within the row", d.isSafe)
        assertEquals(
            "the table method computes no millimetre deflection, which is why a row built from it printed 0.00 mm",
            0.0, d.calculatedDeflection, 0.0
        )
    }

    @Test
    fun `the ECP limit divides by the Eq 4-81 factor away from fy 420`() {
        val d = ecp(6.0, fy = 350.0)
        assertEquals("0.40 + 350/700 = 0.90, and the tabulated 12 is divided by it", 12.0 / 0.9, d.ratioLimit, 1e-9)
        assertEquals("Ln/t is unchanged by the grade", 12.0, d.ratioActual, 1e-9)
    }

    @Test
    fun `an ECP span beyond the table is not a verdict from the table`() {
        val d = ecp(7.0)
        assertFalse("Table 4-10 covers spans up to 6 m", d.tableApplies)
        assertFalse("a member outside the table is not reported safe by it", d.isSafe)
        assertEquals("the ratio the table would have compared is still carried", 14.0, d.ratioActual, 1e-9)
        assertTrue("the reason names the span cap: ${d.message}", d.message.contains("6 m"))
    }

    @Test
    fun `above fy 500 the ECP recommendation does not offer a depth from the withdrawn ratio`() {
        // Note b withdraws Table 4-10 above fy 500. The message said so, but the recommendation printed beside it
        // still named "Total depth of at least N mm meets Table 4-10", a depth derived from the ratio the note had
        // just withdrawn: one result, two statements, and the actionable one wrong.
        val d = ecp(6.0, fy = 560.0)
        assertFalse("Table 4-10 stops at fy 500", d.tableApplies)
        assertFalse("a member outside the table is not reported safe by it", d.isSafe)
        assertFalse(
            "the recommendation must not name a minimum depth from a withdrawn ratio: ${d.recommendation}",
            d.recommendation.contains("Total depth of at least")
        )
        assertFalse(
            "nor print a millimetre figure at all: ${d.recommendation}",
            d.recommendation.contains("mm meets Table 4-10")
        )
        assertTrue(
            "it says what is required instead, in one line: ${d.recommendation}",
            // The recommendation names the code and the topic: the ECP clause number came out of every
            // deflection note because the held print is a scan with no text layer and the clause
            // could not be read. The requirement - the recommendation says which code asks for the
            // calculation - is the same one.
            d.recommendation == "Deflection: calculate per ECP 203"
        )
    }

    @Test
    fun `ACI and SBC carry their own tabulated limit for the same section`() {
        val aciCheck = aci(6.0)
        assertEquals("ACI Table 9.3.1.1 simply supported row l/16", 16.0, aciCheck.ratioLimit, 1e-9)
        assertEquals("the same Ln/t the ECP engine compared", 12.0, aciCheck.ratioActual, 1e-9)
        assertTrue("12.0 against 16.0 is within the row", aciCheck.isSafe)

        val sbcCheck = sbc(6.0)
        assertEquals("SBC Table 9.3.1.1 simply supported row", 16.0, sbcCheck.ratioLimit, 1e-9)
        assertEquals("the same Ln/t", 12.0, sbcCheck.ratioActual, 1e-9)
    }

    @Test
    fun `ACI keeps its L 240 millimetre limit while the row prints the ratio`() {
        val d = aci(6.0)
        assertEquals(
            "Table 24.2.2's L/240 is a real limit a computed deflection would be judged against, and it stays on the " +
                "result; it is simply not the number this path compared",
            6000.0 / 240.0, d.allowableDeflection, 1e-9
        )
        assertEquals("the compared pair is the ratio, not that limit", 16.0, d.ratioLimit, 1e-9)
    }
}
