// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * وزن حديد البلاطة المفرغة: الأعصاب لكل متر عرض، وشبكة الـ topping في الاتجاهين.
 *
 * A 6 x 6 m panel at 500 mm rib spacing with 400 mm2 in each rib carries 400 x 1000/500 = 800 mm2
 * per metre of width in the rib direction: 800 x 36 x 7850 / 1e6 = 226.08 kg. Reading the per-rib
 * area as if it were per metre gave 113.04 kg, half of it.
 *
 * A topping mesh of 90 mm2 per metre in each direction (0.0018 x 1000 x 50 mm topping) is two
 * crossing layers: 2 x 90 x 36 x 7850 / 1e6 = 50.868 kg, so the panel weighs 276.948 kg.
 */
class HollowBlockSteelWeightTest {

    @Test
    fun `per rib area is converted to per metre width`() {
        assertEquals(226.08, HollowBlockSteel.ribWeightKg(400.0, 500.0, 6.0, 6.0), 1e-9)
    }

    @Test
    fun `the same rib area at a wider spacing weighs less`() {
        assertEquals(113.04, HollowBlockSteel.ribWeightKg(400.0, 1000.0, 6.0, 6.0), 1e-9)
    }

    @Test
    fun `the topping mesh is counted in both directions`() {
        assertEquals(50.868, HollowBlockSteel.toppingWeightKg(90.0, 6.0, 6.0), 1e-9)
    }

    @Test
    fun `ribs and topping together make the panel weight`() {
        assertEquals(276.948, HollowBlockSteel.weightKg(400.0, 500.0, 90.0, 6.0, 6.0), 1e-9)
    }

    @Test
    fun `a design with no topping mesh weighs its ribs only`() {
        assertEquals(226.08, HollowBlockSteel.weightKg(400.0, 500.0, null, 6.0, 6.0), 1e-9)
    }

    @Test
    fun `a zero rib spacing returns nothing rather than dividing by zero`() {
        assertEquals(0.0, HollowBlockSteel.ribWeightKg(400.0, 0.0, 6.0, 6.0), 0.0)
    }
}
