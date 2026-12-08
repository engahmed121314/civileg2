package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two dimensional limits of 18.7.2.1, on the numbers alone: the floor, the ratio, and the wording each engine gets
 * back. The column engines are the callers, so the cases here are the ones a column page actually meets.
 */
class SeismicColumnDimensionsTest {

    @Test
    fun `a 200 mm column is below the floor and a 300 mm column is not`() {
        assertFalse(SeismicColumnDimensions.evaluate(200.0, 600.0).minDimensionPasses)
        assertTrue(SeismicColumnDimensions.evaluate(300.0, 600.0).minDimensionPasses)
        assertTrue(SeismicColumnDimensions.evaluate(450.0, 450.0).minDimensionPasses)
    }

    @Test
    fun `the ratio is checked against 0_4 and a 300 by 800 section fails it`() {
        val v = SeismicColumnDimensions.evaluate(300.0, 800.0)
        assertEquals(0.375, v.ratio!!, 1e-9)
        assertEquals(false, v.ratioPasses)
        // 300 by 750 is exactly 0.4 and passes: the clause says at least 0.4.
        assertEquals(true, SeismicColumnDimensions.evaluate(300.0, 750.0).ratioPasses)
    }

    @Test
    fun `a section with no single perpendicular dimension skips the ratio but still checks the floor`() {
        val v = SeismicColumnDimensions.evaluate(250.0, null)
        assertNull(v.ratio)
        assertNull(v.ratioPasses)
        assertFalse(v.minDimensionPasses)
        assertNull(SeismicColumnDimensions.ratioNote("ACI 318M-14", v))
    }

    @Test
    fun `the note names the clause, the dimension and the floor, and reads differently when it passes`() {
        val failing = SeismicColumnDimensions.minDimensionNote("ACI 318M-14", SeismicColumnDimensions.evaluate(200.0, 600.0))
        assertEquals(
            "ACI 318M-14 18.7.2.1(a): the shortest cross-sectional dimension (200 mm) is below the 300 mm minimum for " +
                "a column of a special moment frame",
            failing
        )
        val passing = SeismicColumnDimensions.minDimensionNote("SBC 304-CR-18", SeismicColumnDimensions.evaluate(400.0, 600.0))
        assertTrue(passing, passing.startsWith("SBC 304-CR-18 18.7.2.1(a): the shortest cross-sectional dimension = 400 mm"))
        assertTrue(passing, passing.contains("at or above the 300 mm minimum"))
    }

    @Test
    fun `the ratio note carries two decimals and the same clause in either code`() {
        val aci = SeismicColumnDimensions.ratioNote("ACI 318M-14", SeismicColumnDimensions.evaluate(300.0, 800.0))!!
        assertEquals(
            "ACI 318M-14 18.7.2.1(b): the ratio of the shortest dimension to the perpendicular one (0.38) is below 0.40",
            aci
        )
        val sbc = SeismicColumnDimensions.ratioNote("SBC 304-CR-18", SeismicColumnDimensions.evaluate(300.0, 600.0))!!
        assertTrue(sbc, sbc.startsWith("SBC 304-CR-18 18.7.2.1(b): the ratio of the shortest dimension to the perpendicular one = 0.50"))
    }
}
