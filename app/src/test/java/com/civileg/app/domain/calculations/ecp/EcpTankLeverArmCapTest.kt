// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tank's lever arm carries the print's 0.95 d cap.
 *
 * ECP 203-2025 clause 4-2-1-2-4-أ gives the block depth a in Eq [4-2], and the sentence under it states that a/d is not
 * less than 0.1 and that the lever arm z is not more than 0.95 d in any case. The tank computed the expression alone,
 * which runs to d as the moment falls: on a lightly loaded section it took an arm the clause does not allow and returned
 * less steel than the clause requires. These are the two cases that measure it.
 */
class EcpTankLeverArmCapTest {

    @Test
    fun `the cap is what the lightly loaded section was missing`() {
        // b 1000, d 159 (t 200, cover 35, 12 mm bar), fcu 35, fy 400, Mu 30 kN.m/m: K = 0.03390.
        // The expression alone gives z = 152.71 and As = 564.78, which the five bars of 12 mm floor lifts to 565.49 and
        // schedules at 12 mm at 200 mm. Capped at 0.95 d = 151.05 the section needs 571.00, six bars, 12 mm at 160 mm.
        val des = ECPTank().designWaterFlexure(30e6, 35.0, 400.0, 200.0, 35.0)
        assertEquals("the arm is the cap, not the expression", 151.05, des.lever, 1e-9)
        assertEquals(12.0, des.dia, 1e-9)
        assertEquals("six bars, not five", 160.0, des.spacing, 1e-9)
        assertEquals(571.0029791459782, des.asRequired, 1e-9)
        assertEquals(706.8583470577034, des.asProvided, 1e-9)
    }

    @Test
    fun `the cap is four per cent of the 12 m wall's vertical steel`() {
        // The 12 m circular wall's vertical section: b 1000, d 307, fcu 35, fy 400, Mu = 9.81 x 3.5^3 / 15 x 1.40 =
        // 39.258 kN.m/m, K = 0.011901. The expression gives 302.85 (0.9865 d) and 372.68 mm2/m; the cap gives 291.65 and
        // 386.99. The wall's minimum steel governs this section either way, which is why the defect was invisible.
        val tank = ECPTank()
        val k = 39.258e6 / (35.0 * 1000.0 * 307.0 * 307.0)
        assertEquals(291.65, tank.tankLeverArm(k, 307.0), 1e-9)
        val fs = 400.0 / 1.15
        assertEquals(386.9938282187554, 39.258e6 / (fs * tank.tankLeverArm(k, 307.0)), 1e-9)
    }

    @Test
    fun `the cap leaves a section inside the curve alone`() {
        // K = 0.15 at d = 400 is past the point where the expression reaches 0.95 d, so the cap changes nothing there.
        val z = ECPTank().tankLeverArm(0.15, 400.0)
        assertEquals(314.56133777144055, z, 1e-9)
        assertTrue("below 0.95 d the expression is the arm", z < 0.95 * 400.0)
    }
}
