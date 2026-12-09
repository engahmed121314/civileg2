package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The column page refuses to design until the bracing condition and the end condition are entered, on every code, and it
 * refuses an unbraced ACI or SBC column whose k this engine does not hold.
 *
 * The reason it is a refusal and not a warning: braced shortens the effective length. He/Ho is 0.80, 0.90 and 1.35 across
 * the three end conditions when braced, and 1.30, 2.30 and 4.00 when unbraced, so a defaulted braced condition lowered the
 * slenderness ratio and raised the capacity the sheet reported for a column nobody had said was restrained.
 */
class ColumnSlendernessRefusalTest {

    private fun refusal(bracing: ColumnBracing?, a1: Double?, a2: Double?, code: DesignCode) =
        ColumnSlendernessInputs.refusal(bracing, a1, a2, code)

    @Test
    fun `a missing bracing condition is a refusal that names it, on every code`() {
        for (code in DesignCode.entries) {
            val r = refusal(null, 1.0, 1.0, code)
            assertNotNull("$code designed without a bracing condition", r)
            assertTrue(r!!, r.contains("bracing condition"))
            assertTrue(r, r.contains("not designed"))
        }
    }

    @Test
    fun `a missing end condition is a refusal that names it, on every code`() {
        for (code in DesignCode.entries) {
            for (a in listOf(null to 10.0, 10.0 to null)) {
                val r = refusal(ColumnBracing.Braced, a.first, a.second, code)
                assertNotNull("$code designed without an end condition", r)
                assertTrue(r!!, r.contains("end condition"))
            }
        }
    }

    @Test
    fun `both missing are both named`() {
        val r = refusal(null, null, null, DesignCode.ECP)!!
        assertTrue(r, r.contains("bracing condition"))
        assertTrue(r, r.contains("end condition"))
    }

    @Test
    fun `an entered pair is not refused, and ECP may be unbraced`() {
        for (code in DesignCode.entries) {
            assertNull("$code refused with both inputs entered", refusal(ColumnBracing.Braced, 1.0, 1.0, code))
        }
        assertNull("ECP has its own unbraced length, Eq 6-34", refusal(ColumnBracing.Unbraced, 1.0, 1.0, DesignCode.ECP))
    }

    @Test
    fun `an unbraced ACI or SBC column is refused, and the reason is k`() {
        for (code in listOf(DesignCode.ACI, DesignCode.SBC)) {
            val r = refusal(ColumnBracing.Unbraced, 1.0, 1.0, code)
            assertNotNull("$code unbraced designed on k = 1.0", r)
            assertTrue(r!!, r.contains(code.name))
            assertTrue(r, r.contains("k = 1.0"))
            assertTrue(r, r.contains("sway"))
        }
    }
}
