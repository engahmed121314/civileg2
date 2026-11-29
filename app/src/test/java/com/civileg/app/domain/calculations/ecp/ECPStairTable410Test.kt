package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.base.StaircaseInput
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The ECP stair Table 4-10 deflection row was deleted (applicability to a stair flight has no source). */
class ECPStairTable410Test {

    private fun run(span: Double, t: Double, fy: Double = 420.0) =
        ECPStaircase().designStaircase(
            StaircaseInput(span = span, totalRise = 1.8, stairWidth = 1.2, waistThickness = t, fcu = 25.0, fy = fy)
        )

    @Test
    fun `no deflection row for any span or thickness and the not-computed note is present`() {
        for ((span, t) in listOf(3.0 to 200.0, 6.0 to 100.0, 6.5 to 400.0)) {
            val r = run(span, t)
            assertTrue("span=$span t=$t", r.safetyChecks.none { it.name.startsWith("Deflection") })
            assertFalse(r.deflectionComputed)
            assertTrue(r.codeNotes.any { it.contains("Deflection check is not computed") })
        }
    }

    @Test
    fun `thin waist is analysed as given and never silently clamped`() {
        val r = run(3.0, 100.0)
        val w = r.safetyChecks.first { it.name == "Waist Thickness" }
        org.junit.Assert.assertEquals(100.0, w.value, 1e-9)
        assertFalse(w.isSafe)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `non-positive thickness is rejected with a field message`() {
        run(3.0, 0.0)
    }
}
