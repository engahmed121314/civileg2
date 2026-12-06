package com.civileg.app.ui.compose.components.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The safety-check list on the footing, tank, stair and slab pages shows every check the engine produced. It used
 * to drop every check with notAssessed set, which is the row that says a check was never made. The rule is a plain
 * function, so it is provable without a device.
 */
class SafetyCheckRowsTest {
    private fun check(
        name: String,
        isSafe: Boolean,
        notAssessed: Boolean = false,
        value: Double = 0.0,
        limit: Double = 0.0,
        unit: String = "",
        reason: String = ""
    ) = SafetyCheckFacts(name, isSafe, notAssessed, value, limit, unit, reason)

    @Test fun `a not-assessed check is a row, marked not run, printing the engine's reason`() {
        val rows = safetyCheckRows(listOf(check("Code Scope", isSafe = false, notAssessed = true,
            reason = "NOT ASSESSED as a tank: SBC 304-CR-18 1.4.8 excludes tanks and reservoirs.")))
        assertEquals(1, rows.size)
        assertEquals(SafetyCheckMark.NOT_RUN, rows[0].mark)
        assertEquals("NOT ASSESSED as a tank: SBC 304-CR-18 1.4.8 excludes tanks and reservoirs.", rows[0].detail)
        assertEquals("?", rows[0].mark.markText())
    }

    @Test fun `a not-assessed check prints no value or limit even when the engine computed one`() {
        // The tank uplift row computes a factor but its acceptance limit has no printed source: the number must not
        // stand where a verdict would be read.
        val rows = safetyCheckRows(listOf(check("Uplift Safety Factor", isSafe = false, notAssessed = true,
            value = 2.35, limit = 1.25, unit = "-", reason = "NOT ASSESSED: the 1.25 acceptance limit is an app value")))
        assertEquals(SafetyCheckMark.NOT_RUN, rows[0].mark)
        assertEquals("NOT ASSESSED: the 1.25 acceptance limit is an app value", rows[0].detail)
        assertTrue(!rows[0].detail.contains("2.35"))
    }

    @Test fun `a not-assessed check with no reason prints no numbers at all`() {
        val rows = safetyCheckRows(listOf(check("Deflection (required, NOT ASSESSED)", isSafe = false, notAssessed = true)))
        assertEquals(SafetyCheckMark.NOT_RUN, rows[0].mark)
        assertEquals("", rows[0].detail)
    }

    @Test fun `a passed check prints its value over its limit`() {
        val rows = safetyCheckRows(listOf(check("Punching shear", isSafe = true, value = 0.82, limit = 1.0, unit = "MPa")))
        assertEquals(SafetyCheckMark.PASS, rows[0].mark)
        assertEquals("\u20660.82 / 1.00 MPa\u2069", rows[0].detail)
    }

    @Test fun `a failed check prints its value over its limit`() {
        val rows = safetyCheckRows(listOf(check("One-way shear", isSafe = false, value = 1.34, limit = 0.75, unit = "MPa")))
        assertEquals(SafetyCheckMark.FAIL, rows[0].mark)
        assertEquals("\u20661.34 / 0.75 MPa\u2069", rows[0].detail)
    }

    @Test fun `nothing is dropped and the engine's order is kept`() {
        val rows = safetyCheckRows(listOf(
            check("a", isSafe = true, value = 1.0, limit = 2.0, unit = "kN"),
            check("b", isSafe = false, notAssessed = true, reason = "outside scope"),
            check("c", isSafe = false, value = 3.0, limit = 2.0, unit = "kN")
        ))
        assertEquals(listOf("a", "b", "c"), rows.map { it.name })
        assertEquals(listOf(SafetyCheckMark.PASS, SafetyCheckMark.NOT_RUN, SafetyCheckMark.FAIL), rows.map { it.mark })
    }

    @Test fun `an empty list stays empty`() {
        assertTrue(safetyCheckRows(emptyList()).isEmpty())
    }
}
