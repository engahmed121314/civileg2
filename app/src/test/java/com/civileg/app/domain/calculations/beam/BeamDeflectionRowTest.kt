package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam card's deflection row prints the comparison the engine made, not a millimetre number it never produced.
 *
 * The check on this page is the code's span/depth table: ECP 203-2025 Table 4-10, ACI 318 Table 9.3.1.1, SBC 304
 * Table 9.3.1.1. It computes no deflection in millimetres, so the row carries the ratio it compared - Ln/t against
 * the tabulated limit - and the card prints that pair. The numbers here are hand values for a 300 x 500 beam of 6 m
 * span at fy 420, where the 0.40 + fy/700 factor is exactly 1.00: ECP allows Ln/t 12 and ACI/SBC allow 16, and the
 * section is at 6000/500 = 12.0.
 */
class BeamDeflectionRowTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(code: DesignCode, span: Double = 6.0) = engine.designBeam(
        width = 300.0, height = 500.0, span = span, fcu = 30.0, fy = 420.0,
        deadLoad = 20.0, liveLoad = 10.0, preferredDiameter = 16, code = code,
        supportType = CalculatorEngine.SupportType.HINGED_HINGED
    )

    private fun deflectionRow(code: DesignCode, span: Double = 6.0) =
        design(code, span).safetyChecks.first { it.name == "Deflection Check" }

    @Test
    fun `the row carries the span to depth ratio, not a deflection in millimetres`() {
        for (code in DesignCode.values()) {
            val row = deflectionRow(code)
            assertEquals("$code row unit", "Ln/t", row.unit)
            assertEquals("$code Ln/t compared", 12.0, row.value, 1e-9)
            val limit = if (code == DesignCode.ECP) 12.0 else 16.0
            assertEquals("$code tabulated limit", limit, row.limit, 1e-9)
            assertTrue("$code passes at 12.0 against its limit", row.isSafe)
            assertFalse("$code row ran", row.notAssessed)
        }
    }

    @Test
    fun `no millimetre deflection is reported for any code`() {
        for (code in DesignCode.values()) {
            val r = design(code)
            assertEquals("$code computed deflection", 0.0, r.deflection, 0.0)
            val check = r.deflectionCheck!!
            assertEquals("$code reported deflection", 0.0, check.calculatedDeflection, 0.0)
            // ACI still reports L/240 (Table 24.2.2) - a real limit that a computed deflection would be judged
            // against, and one the drawing summary reads - but nothing on this path compares against it, so the card
            // must not print it beside a 0 mm value. ECP and SBC compute no millimetre limit at all.
            val millimetreLimit = if (code == DesignCode.ACI) 25.0 else 0.0
            assertEquals("$code reported millimetre limit", millimetreLimit, check.allowableDeflection, 1e-9)
            // The row prints the ratio limit, not that millimetre limit: 16.0 on ACI against 25.0 mm.
            assertEquals("$code row limit is the ratio limit", check.ratioLimit, r.safetyChecks.first { it.name == "Deflection Check" }.limit, 1e-9)
            assertTrue("$code table applies", check.tableApplies)
        }
    }

    @Test
    fun `a beam outside the table's scope is not run rather than failed`() {
        // ECP 203-2025 Table 4-10 covers spans up to 6 m; at 7 m the exemption cannot be applied at all.
        val row = deflectionRow(DesignCode.ECP, span = 7.0)
        assertTrue("the row must read as not run", row.notAssessed)
        assertFalse("a check that did not run cannot pass", row.isSafe)
        assertEquals("the ratio it did compute is still carried", 14.0, row.value, 1e-9)
        assertFalse("and the result says the table does not apply", design(DesignCode.ECP, span = 7.0).deflectionCheck!!.tableApplies)
    }
}
