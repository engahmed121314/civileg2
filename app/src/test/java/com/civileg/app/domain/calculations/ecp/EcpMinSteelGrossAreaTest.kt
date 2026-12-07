package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.base.StaircaseInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The minimum flexural steel of a staircase, on the actual concrete area.
 *
 * ECP 203-2025 6-2-1-3-2 item 1 states the minimum as a ratio of the actual concrete area Ac, and for a 1 m strip
 * of staircase that is b x h, the gross section through the waist, not b x d. The engine took it on b x d, so the
 * floor sat under the clause by h/d.
 *
 * Hand check, waist 200 mm, cover 25 mm (Table 2-21 interior) and a 12 mm main bar, so d = 169 mm on the first pass;
 * fcu 30, fy 420 gives max(0.6/420 = 0.0014286, 0.15 % floor for high-grade steel at fcu <= 30) = 0.0015:
 *   on b x h (the clause): 0.0015 x 1000 x 200 = 300.0 mm2/m
 *   on b x d (the former): 0.0015 x 1000 x 169 = 253.5 mm2/m
 * The expected 300.0 is the clause's ratio on the clause's area, worked by hand.
 */
class EcpMinSteelGrossAreaTest {

    private fun stair() = ECPStaircase().designStaircase(
        StaircaseInput(StairType.STRAIGHT, 1.5, 1.8, 1.2, 200.0, 30.0, 420.0, 1.0, 1.0, 0, 0.0)
    )

    @Test
    fun `staircase minimum main steel is taken on the gross waist section`() {
        val row = stair().safetyChecks.first { it.name.startsWith("Minimum main steel") }
        assertEquals(300.0, row.limit, 1e-9)
        assertTrue("the provided steel is sized against that minimum", row.value >= row.limit)
    }

    @Test
    fun `the minimum row does not tell the reader the floor is on b x d`() {
        val row = stair().safetyChecks.first { it.name.startsWith("Minimum main steel") }
        assertFalse(row.description.contains("b×d"))
        assertTrue(row.description.contains("b×h"))
    }
}
