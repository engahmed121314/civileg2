// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 Table 4-10 (printed 4-60) and 6-2-1-2-1 (printed 6-4) for one-way solid slabs.
 * Worked case: clear span 4000 mm, t 150 mm, fy 420 -> clear span/t = 26.67.
 * Eq [4-81] factor at fy 420 = 0.40 + 420/700 = 1.000, so the table limits stand at 25/28/31.
 */
class SolidSlabDeemedToSatisfyTest {

    private val ordinary = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS

    @Test
    fun `table 4-10 solid slab row is 25 28 31 10`() {
        assertEquals(25.0, SolidSlabDeemedToSatisfy.table410Base(SlabSupportCondition.SIMPLY_SUPPORTED)!!, 1e-9)
        assertEquals(28.0, SolidSlabDeemedToSatisfy.table410Base(SlabSupportCondition.ONE_END_CONTINUOUS)!!, 1e-9)
        assertEquals(31.0, SolidSlabDeemedToSatisfy.table410Base(SlabSupportCondition.BOTH_ENDS_CONTINUOUS)!!, 1e-9)
        assertEquals(10.0, SolidSlabDeemedToSatisfy.table410Base(SlabSupportCondition.CANTILEVER)!!, 1e-9)
        assertNull(SolidSlabDeemedToSatisfy.table410Base(SlabSupportCondition.UNSPECIFIED))
    }

    @Test
    fun `a continuous panel is waived where the simply supported one is not`() {
        // 4000/150 = 26.67
        val simple = SolidSlabDeemedToSatisfy.ecp(4000.0, 150.0, 420.0, SlabSupportCondition.SIMPLY_SUPPORTED, ordinary)
        assertTrue(simple.assessed)
        assertFalse(simple.safe)                       // 26.67 > 25
        val oneEnd = SolidSlabDeemedToSatisfy.ecp(4000.0, 150.0, 420.0, SlabSupportCondition.ONE_END_CONTINUOUS, ordinary)
        assertTrue(oneEnd.safe)                        // 26.67 <= 28
        val bothEnds = SolidSlabDeemedToSatisfy.ecp(4000.0, 150.0, 420.0, SlabSupportCondition.BOTH_ENDS_CONTINUOUS, ordinary)
        assertTrue(bothEnds.safe)                      // 26.67 <= 31
    }

    @Test
    fun `eq 4-81 divides the table by the steel factor`() {
        // fy 360: factor 0.40 + 360/700 = 0.914286 -> limits 27.34 / 30.63 / 33.91
        // t 140 -> 4000/140 = 28.57: fails simply supported (27.34), passes one end (30.63) and both ends.
        assertFalse(SolidSlabDeemedToSatisfy.ecp(4000.0, 140.0, 360.0, SlabSupportCondition.SIMPLY_SUPPORTED, ordinary).safe)
        assertTrue(SolidSlabDeemedToSatisfy.ecp(4000.0, 140.0, 360.0, SlabSupportCondition.ONE_END_CONTINUOUS, ordinary).safe)
        assertTrue(SolidSlabDeemedToSatisfy.ecp(4000.0, 140.0, 360.0, SlabSupportCondition.BOTH_ENDS_CONTINUOUS, ordinary).safe)
        // at fy 420 the same panel fails one end (28.57 > 28) and passes only both ends (31)
        assertFalse(SolidSlabDeemedToSatisfy.ecp(4000.0, 140.0, 420.0, SlabSupportCondition.ONE_END_CONTINUOUS, ordinary).safe)
        assertTrue(SolidSlabDeemedToSatisfy.ecp(4000.0, 140.0, 420.0, SlabSupportCondition.BOTH_ENDS_CONTINUOUS, ordinary).safe)
    }

    @Test
    fun `nothing is presumed and nothing is waived outside the table scope`() {
        assertFalse(SolidSlabDeemedToSatisfy.ecp(4000.0, 150.0, 420.0, SlabSupportCondition.UNSPECIFIED, ordinary).assessed)
        assertFalse(SolidSlabDeemedToSatisfy.ecp(4000.0, 150.0, 420.0, SlabSupportCondition.SIMPLY_SUPPORTED, DeflectionLoadingApplicability.UNDECLARED).assessed)
        assertFalse(SolidSlabDeemedToSatisfy.ecp(4000.0, 150.0, 420.0, SlabSupportCondition.SIMPLY_SUPPORTED, DeflectionLoadingApplicability.SENSITIVE_OR_IRREGULAR).assessed)
        // note د: spans above 6 m leave the table
        assertFalse(SolidSlabDeemedToSatisfy.ecp(6500.0, 250.0, 420.0, SlabSupportCondition.SIMPLY_SUPPORTED, ordinary).assessed)
        // note ب: above fy 500 the table does not apply
        assertFalse(SolidSlabDeemedToSatisfy.ecp(4000.0, 200.0, 520.0, SlabSupportCondition.SIMPLY_SUPPORTED, ordinary).assessed)
    }

    @Test
    fun `6-2-1-2-1 ratios are 30 35 40 with no cantilever rule`() {
        assertEquals(30.0, SolidSlabDeemedToSatisfy.minThicknessRatio(SlabSupportCondition.SIMPLY_SUPPORTED)!!, 1e-9)
        assertEquals(35.0, SolidSlabDeemedToSatisfy.minThicknessRatio(SlabSupportCondition.ONE_END_CONTINUOUS)!!, 1e-9)
        assertEquals(40.0, SolidSlabDeemedToSatisfy.minThicknessRatio(SlabSupportCondition.BOTH_ENDS_CONTINUOUS)!!, 1e-9)
        assertNull(SolidSlabDeemedToSatisfy.minThicknessRatio(SlabSupportCondition.CANTILEVER))
        assertNull(SolidSlabDeemedToSatisfy.minThicknessRatio(SlabSupportCondition.UNSPECIFIED))
        assertEquals(80.0, SolidSlabDeemedToSatisfy.MIN_THICKNESS_FLOOR_MM, 1e-9)
    }
}
