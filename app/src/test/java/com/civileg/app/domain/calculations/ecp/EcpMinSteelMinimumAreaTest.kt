// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ECP 203-2025 4-2-1-2-ح item 1, by hand, then against the engine.
 *
 * Section: b = 300 mm, d = 550 mm, fcu = 25 N/mm2, fy = 420 N/mm2, calculated steel 300 mm2.
 *
 *   Eq 4-9: mu_min = 0.225 sqrt(25)/420 = 0.225 x 5 / 420 = 0.002678571
 *           on b x d: 0.002678571 x 300 x 550 = 441.96 mm2
 *   floors:  0.15 % of b x d (high-grade steel, fcu 25 <= 30) = 0.0015 x 300 x 550 = 247.50 mm2
 *   relief:  calculated 300 < 441.96, so the minimum is 1.3 x 300 = 390.00 mm2,
 *            and 390 < 441.96 so the clause's cap does not bite.
 *   answer:  max(390.00, 247.50) = 390.00 mm2.
 *
 * The engine gave 441.96 before this change, because it took the Eq 4-9 value as the minimum. That is 51.96 mm2 of
 * steel, 11.8 per cent more than the clause asks, on a section whose calculated steel was light. No check could have
 * caught it: the extra steel only makes the bar count larger, and every check downstream passes on a larger bar.
 */
class EcpMinSteelMinimumAreaTest {

    private val b = 300.0
    private val d = 550.0

    @Test
    fun `the relief governs at 1_3 times the calculated steel - 390 not 441_96`() {
        assertEquals(390.0, EcpMinSteel.minimumArea(300.0, b, d, d, 25.0, 420.0), 1e-9)
    }

    /** The clause's cap: 1.3 x 400 = 520 would pass Eq 4-9, so the answer is the Eq 4-9 value, 441.96. */
    @Test
    fun `the relief is capped by the Eq 4-9 value - 441_96 not 520`() {
        // The expected value is the clause expression, not a decimal transcribed from it.
        assertEquals(0.225 * Math.sqrt(25.0) / 420.0 * b * d, EcpMinSteel.minimumArea(400.0, b, d, d, 25.0, 420.0), 1e-9)
    }

    /** Above the threshold the threshold does not bite, and only the floor on the area is left: 247.50. */
    @Test
    fun `above the threshold only the percentage floor applies - 247_5`() {
        assertEquals(247.5, EcpMinSteel.minimumArea(600.0, b, d, d, 25.0, 420.0), 1e-9)
    }

    /** Mild steel at fcu 40: the floor is 0.25 % of the area, 0.0025 x 300 x 550 = 412.50, and it governs a light section. */
    @Test
    fun `the floor governs when it is the largest term - 412_5`() {
        assertEquals(412.5, EcpMinSteel.minimumArea(50.0, b, d, d, 40.0, 240.0), 1e-9)
    }
}
