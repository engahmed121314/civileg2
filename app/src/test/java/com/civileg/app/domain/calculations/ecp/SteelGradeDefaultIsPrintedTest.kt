package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A default steel grade must be one Table 4-1 prints.
 *
 * ECP 203 4-2-1-2 Table 4-1 is printed for 240, 350, 400, 420, 500, 600 and 700 N/mm2. 360 is not one of them, and
 * `rowFor` steps a grade up to the next printed row, so a caller that took a 360 default designed at a grade the print
 * does not carry and had its coefficients silently read off the 400 row.
 *
 * The default is now 400. That is the row 360 was already being stepped to, so this test asserts two things at once: the
 * default no longer differs from an explicit 400, and the Table 4-1 coefficients of 360 and 400 were the same before the
 * change and still are - which is why correcting the default cannot move a coefficient, only the steel stress a section is
 * designed at.
 */
class SteelGradeDefaultIsPrintedTest {

    private fun footing(fy: Double?): CombinedFootingResult {
        val engine = ECPCombinedFooting().apply { coverMm = 75.0 }
        return if (fy == null) {
            engine.design(
                p1 = 1500.0, p2 = 1800.0,
                col1Width = 400.0, col1Depth = 500.0, col2Width = 400.0, col2Depth = 500.0,
                distanceBetweenColumns = 4000.0, soilBearingCapacity = 200.0,
                fcu = 25.0, p1Service = 1000.0, p2Service = 1200.0
            )
        } else {
            engine.design(
                p1 = 1500.0, p2 = 1800.0,
                col1Width = 400.0, col1Depth = 500.0, col2Width = 400.0, col2Depth = 500.0,
                distanceBetweenColumns = 4000.0, soilBearingCapacity = 200.0,
                fcu = 25.0, fy = fy, p1Service = 1000.0, p2Service = 1200.0
            )
        }
    }

    @Test
    fun `the combined footing default is 400 and not 360`() {
        val omitted = footing(null)
        val at400 = footing(400.0)
        val at360 = footing(360.0)

        assertEquals("the default is the 400 run", at400.longBottomAs, omitted.longBottomAs, 1e-9)
        assertEquals("the default is the 400 run, top", at400.longTopAs, omitted.longTopAs, 1e-9)
        assertTrue(
            "360 and 400 must not design the same steel, or this test proves nothing: 360 gives ${at360.longBottomAs}, " +
                "400 gives ${at400.longBottomAs}",
            kotlin.math.abs(at360.longBottomAs - at400.longBottomAs) > 1.0
        )
    }

    @Test
    fun `both grades read the same printed Table 4-1 row, which is why no coefficient moved`() {
        assertEquals("Rmax at 360", ECP2025FlexureLimits.rMax(400.0), ECP2025FlexureLimits.rMax(360.0), 0.0)
        assertEquals("c_max/d at 360", ECP2025FlexureLimits.cMaxOverD(400.0), ECP2025FlexureLimits.cMaxOverD(360.0), 0.0)
        assertEquals("the row 360 was stepped to", 400.0, ECP2025FlexureLimits.rowGrade(360.0), 0.0)
        assertTrue("400 is printed", 400.0 in ECP2025FlexureLimits.PRINTED_GRADES)
        assertTrue("360 is not printed", 360.0 !in ECP2025FlexureLimits.PRINTED_GRADES)
    }
}
