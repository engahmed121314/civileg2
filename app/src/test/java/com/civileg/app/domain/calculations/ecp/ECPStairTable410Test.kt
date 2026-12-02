package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.base.StaircaseInput
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

<<<<<<< HEAD
/** The ECP stair Table 4-10 deflection row was deleted (applicability to a stair flight has no source). */
=======
/** ECP 203-2025 Table 4-10 (printed p.4-65): solid slab, simply supported, Ln/t <= 25 / (0.40 + fy/700) for fy other than 420 (ECP 203-2025 Table 4-10 note b, Eq 4-81, printed p.4-65). */
>>>>>>> origin/master
class ECPStairTable410Test {

    private fun run(span: Double, t: Double, fy: Double = 420.0) =
        ECPStaircase().designStaircase(
            StaircaseInput(span = span, totalRise = 1.8, stairWidth = 1.2, waistThickness = t, fcu = 25.0, fy = fy)
<<<<<<< HEAD
        )

    @Test
    fun `no deflection row for any span or thickness and the not-computed note is present`() {
        for ((span, t) in listOf(3.0 to 200.0, 6.0 to 100.0, 6.5 to 400.0)) {
            val r = run(span, t)
            assertTrue("span=$span t=$t", r.safetyChecks.none { it.name.startsWith("Deflection") })
            assertFalse(r.deflectionComputed)
            assertTrue(r.codeNotes.any { it.contains("Deflection check is not computed") })
        }
=======
        ).safetyChecks.first { it.name.startsWith("Deflection") }

    @Test
    fun `limit is 25 for fy 420 and divided by Eq 4-81 otherwise`() {
        assertEquals(25.0, run(3.0, 200.0, 420.0).limit, 1e-9)
        assertEquals(25.0 / (0.40 + 360.0 / 700.0), run(3.0, 200.0, 360.0).limit, 1e-9)
        // hand value: 0.40 + 360/700 = 0.91429; 25 / 0.91429 = 27.34
        assertEquals(27.34, run(3.0, 200.0, 360.0).limit, 0.01)
    }

    @Test
    fun `thin waist fails and is not passed by an ungrounded modification factor`() {
        assertFalse(run(6.0, 100.0).isSafe)
        run(3.0, 200.0).let { assertTrue(it.value <= it.limit && !it.notAssessed && it.isSafe) }
    }

    @Test
    fun `span above 6 m is outside the table`() {
        assertFalse(run(6.5, 400.0).isSafe)
    }

    @Test
    fun `not computed deflection is flagged and labelled not assessed`() {
        val r = ECPStaircase().designStaircase(
            StaircaseInput(span = 6.5, totalRise = 1.8, stairWidth = 1.2, waistThickness = 400.0, fcu = 25.0, fy = 420.0)
        )
        assertFalse(r.deflectionComputed)
        assertFalse(r.safetyChecks.first { it.name.startsWith("Deflection") }.let { it.isSafe || it.notAssessed || it.name.contains("NOT ASSESSED") })
>>>>>>> origin/master
    }

    @Test
    fun `thin waist is analysed as given and never silently clamped`() {
        val r = run(3.0, 100.0)
        val w = r.safetyChecks.first { it.name == "Waist Thickness" }
        org.junit.Assert.assertEquals(100.0, w.value, 1e-9)
        assertFalse(w.isSafe)
<<<<<<< HEAD
=======
        val d = r.safetyChecks.first { it.name.startsWith("Deflection") }
        assertEquals(30.0, d.value, 1e-9)
        assertFalse(d.notAssessed); assertFalse(d.isSafe)  // 30.0 > 25 / (0.40 + 420/700) = 25.0
>>>>>>> origin/master
    }

    @Test(expected = IllegalArgumentException::class)
    fun `non-positive thickness is rejected with a field message`() {
        run(3.0, 0.0)
    }
}
