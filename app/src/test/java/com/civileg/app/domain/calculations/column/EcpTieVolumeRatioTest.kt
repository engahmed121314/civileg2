package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-4-7 (ح): the minimum volume of ties is 0.25 per cent of the concrete volume, beside the diameter
 * rule of the same item (a quarter of the largest longitudinal bar, not less than 8 mm).
 *
 * Hand cases at 40 mm cover and a 10 mm tie, so the tie centreline sits 45 mm in from each face:
 *  - 300 x 600: loop 2 x (210 + 510) = 1440 mm, tie area 78.5398 mm2, spacing 200 mm, concrete area 180000 mm2,
 *    ratio = 78.5398 x 1440 / (180000 x 200) = 0.003142, above the minimum.
 *  - 400 x 1000: loop 2 x (310 + 910) = 2440 mm, concrete area 400000 mm2, ratio = 0.002395, below the minimum.
 *    That is the case the check exists for: a large section with the smallest tie the spacing rule allows.
 *  - D400 circular: loop pi x 310 = 973.89 mm over a true concrete area of pi x 400^2 / 4 = 125663.7 mm2,
 *    ratio = 0.003043.
 */
class EcpTieVolumeRatioTest {

    @Test
    fun `a 300 by 600 column passes and a 400 by 1000 column fails`() {
        val small = ColumnTieRules.ecpTieVolumeRatio(300.0, 600.0, 40.0, 10.0, 200.0, circular = false)
        assertEquals(0.003142, small, 1e-6)
        assertTrue(small >= ColumnTieRules.ECP_MIN_TIE_VOLUME_RATIO)

        val large = ColumnTieRules.ecpTieVolumeRatio(400.0, 1000.0, 40.0, 10.0, 200.0, circular = false)
        assertEquals(0.002395, large, 1e-6)
        assertFalse(large >= ColumnTieRules.ECP_MIN_TIE_VOLUME_RATIO)
    }

    @Test
    fun `a circular section is measured on the true concrete area`() {
        val r = ColumnTieRules.ecpTieVolumeRatio(400.0, 400.0, 40.0, 10.0, 200.0, circular = true)
        assertEquals(0.003043, r, 1e-6)
    }
}
