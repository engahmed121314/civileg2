package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One vocabulary for every verdict the frames sheet prints. A pass is never SAFE, and it always says what it rests on -
 * the result's own basis, or the fact that the result carries none.
 */
class DesignVerdictTest {

    @Test
    fun `a pass prints the basis the result carries`() {
        assertEquals(
            "CHECKS PASS (PRELIMINARY) - ECP 203 (edition not verified); flexure and shear only, deflection and crack width not checked",
            DesignVerdict.text(true, "ECP 203 (edition not verified); flexure and shear only, deflection and crack width not checked")
        )
    }

    @Test
    fun `a pass with no basis says so rather than inventing one`() {
        assertEquals("CHECKS PASS (PRELIMINARY) - the design states no basis", DesignVerdict.text(true, null))
        assertEquals("CHECKS PASS (PRELIMINARY) - the design states no basis", DesignVerdict.text(true, ""))
        assertEquals("CHECKS PASS (PRELIMINARY) - the design states no basis", DesignVerdict.text(true, "   "))
    }

    @Test
    fun `a failure is UNSAFE with or without a basis`() {
        assertEquals("UNSAFE", DesignVerdict.text(false, "anything"))
        assertEquals("UNSAFE", DesignVerdict.text(false, null))
    }

    /** The defect this row was opened for: no verdict the sheet prints may read SAFE. */
    @Test
    fun `no verdict ever reads SAFE`() {
        listOf(
            DesignVerdict.text(true, "x"), DesignVerdict.text(true, null), DesignVerdict.text(false, "x"), DesignVerdict.text(false, null)
        ).forEach { verdict ->
            assertFalse("a verdict read SAFE: $verdict", verdict.contains("SAFE") && !verdict.contains("UNSAFE"))
            assertTrue(verdict.startsWith("CHECKS PASS") || verdict == "UNSAFE")
        }
    }
}
