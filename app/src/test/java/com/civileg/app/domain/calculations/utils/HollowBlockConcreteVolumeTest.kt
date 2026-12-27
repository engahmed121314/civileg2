// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * حجم خرسانة البلاطة المفرغة: الـ topping على كل اللوح والأعصاب تحته، والفراغات مستبعدة.
 *
 * A 6 x 6 m panel, 300 mm total, 50 mm topping, 100 mm ribs at 500 mm spacing: the equivalent solid
 * thickness is 50 + 100/500 x (300 - 50) = 100 mm, so the panel is 36 x 0.100 = 3.6 m3. Counting the
 * full depth as concrete gave 36 x 0.300 = 10.8 m3, three times the concrete.
 */
class HollowBlockConcreteVolumeTest {

    @Test
    fun `voids between the ribs are excluded from the volume`() {
        assertEquals(3.6, HollowBlockSteel.concreteVolumeM3(6.0, 6.0, 300.0, 50.0, 100.0, 500.0)!!, 1e-9)
    }

    @Test
    fun `the same section at a wider rib spacing holds less concrete`() {
        // 50 + 100/1000 x 250 = 75 mm over 36 m2 = 2.7 m3
        assertEquals(2.7, HollowBlockSteel.concreteVolumeM3(6.0, 6.0, 300.0, 50.0, 100.0, 1000.0)!!, 1e-9)
    }

    @Test
    fun `geometry that cannot be netted is absent, not zero`() {
        assertNull(HollowBlockSteel.concreteVolumeM3(6.0, 6.0, 300.0, 300.0, 100.0, 500.0))
        assertNull(HollowBlockSteel.concreteVolumeM3(6.0, 6.0, 300.0, 50.0, 600.0, 500.0))
    }
}
