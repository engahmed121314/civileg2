// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The live beam page must print the comparison the engine made, not two zero millimetre fields.
 *
 * The card printed "Deflection 0.00 mm" and "Allowable deflection 0.00 mm" above a safety row that read PASS. Nothing
 * was wrong with the arithmetic: the page checks deflection with the code's span/depth table, which computes no
 * millimetre deflection, so both millimetre fields came back 0.0 and the page printed a ratio comparison as a
 * millimetre one. On ACI it was worse than 0 against 0: 0.00 mm sat beside the real L/240 limit, which reads as a
 * comparison that was made against a limit nothing was ever compared to.
 *
 * These pin the data the card reads, through the same call the page makes: `deflectionCheck` carries the ratio pair,
 * and the deflection safety row carries that pair in Ln/t rather than a millimetre value and a millimetre limit.
 * Numbers are hand values, not this engine's output: a 300 x 600 beam on a 5.0 m span is Ln/t = 5000 / 600.
 */
class BeamDeflectionRowTest {

    // designBeam is an instance method on the engine class, so the test holds an engine the way the rest of the
    // suite does rather than calling it off the type.
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(span: Double, dead: Double = 15.0, live: Double = 10.0) = engine.designBeam(
        width = 300.0, height = 600.0, span = span, fcu = 25.0, fy = 420.0,
        deadLoad = dead, liveLoad = live, preferredDiameter = 16, code = DesignCode.ECP
    )

    @Test
    fun `the result carries the ratio pair the card prints`() {
        val r = design(5.0)
        val d = r.deflectionCheck
        assertNotNull("the live path must carry the deflection verdict", d)
        assertEquals("Ln/t of 5.0 m on a 600 mm deep beam", 5000.0 / 600.0, d!!.ratioActual, 1e-9)
        assertEquals("ECP Table 4-10 simply supported row, factor 1.00 at fy 420", 12.0, d.ratioLimit, 1e-9)
        assertTrue("Table 4-10 applies to a 5 m span", d.tableApplies)
    }

    @Test
    fun `the deflection safety row carries the ratio in Ln over t, not a millimetre pair`() {
        val r = design(5.0)
        val row = r.safetyChecks.first { it.name == "Deflection Check" }
        assertEquals("the unit is the ratio's, not millimetres", "Ln/t", row.unit)
        assertEquals("the value is the ratio the engine compared", 5000.0 / 600.0, row.value, 1e-9)
        assertEquals("the limit is the tabulated one", 12.0, row.limit, 1e-9)
        assertFalse("a check that ran is assessed", row.notAssessed)
        assertEquals(
            "the row is the verdict the result carries",
            r.deflectionCheck!!.isSafe,
            row.isSafe
        )
    }

    @Test
    fun `a span beyond the table is not assessed, and the row says why`() {
        // 6.5 m is past Table 4-10's 6 m cap; the loads stay light so the beam itself designs.
        val r = design(6.5, dead = 2.0, live = 1.0)
        val row = r.safetyChecks.first { it.name == "Deflection Check" }
        assertFalse("Table 4-10 covers spans up to 6 m", r.deflectionCheck!!.tableApplies)
        assertTrue("no verdict from a table that does not apply", row.notAssessed)
        assertTrue("the row carries the engine's reason: ${row.reason}", row.reason!!.contains("6 m"))
        assertFalse("not assessed is never a pass", row.isSafe)
    }

    @Test
    fun `the deflection step states the ratio it compared`() {
        val r = design(5.0)
        val step = r.calculationSteps.first { it.stepNumber == 6 }
        assertTrue("the step prints the ratio pair: ${step.formulaWithValues}",
            step.formulaWithValues.contains("Ln/t = 8.3 vs limit 12.0"))
        assertEquals("the step's unit is the ratio's", "Ln/t", step.unit)
    }
}
