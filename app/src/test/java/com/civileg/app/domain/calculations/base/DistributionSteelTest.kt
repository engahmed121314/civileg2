// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DIST-STEEL-1 hand checks (maxSp = min(450, 3d, 750) = 450 for d=600).
 * Heavy: distAs = 1600 mm2/m. 12mm: n=ceil(1600/113.1)=15 -> 66mm < 100 no; 14mm (153.94): n=11 -> 90 no;
 *   16mm (201.06): n=8 -> floor(125) ok -> 8T16@125, provided 8*201.06 = 1608.5 >= 1600.
 *   Old code: 12mm n=15 clamped to 100mm -> 10 bars/m x 113.1 = 1131 < 1600 (silent shortfall).
 * Light: distAs = 100: 12mm n=1 -> 1000 > 450 for every diameter -> 12mm @ 450: 2.22 bars x 113.1 = 251 >= 100.
 * Very heavy: distAs = 6000: 25mm (490.87): n=13 -> floor(76.9)=76mm, provided 13.16*490.87 = 6459 >= 6000.
 */
class DistributionSteelTest {
    @Test fun heavyCaseUsesLargerBarNotClampedSpacing() {
        val s = DistributionSteel.select(1600.0, 600.0)
        assertEquals(16.0, s.diameter, 0.0)
        assertTrue(s.barsPerMeter == 8)
        assertEquals(125.0, s.spacing, 0.0)
        assertEquals(1608.5, s.providedAs, 0.5)
        assertTrue(s.providedAs >= 1600.0)
    }
    @Test fun lightCaseUsesMaxSpacing() {
        val s = DistributionSteel.select(100.0, 600.0)
        assertEquals(12.0, s.diameter, 0.0)
        assertEquals(450.0, s.spacing, 0.0)
        assertTrue(s.providedAs >= 100.0)
    }
    @Test fun veryHeavyCaseNeverUnderProvides() {
        val s = DistributionSteel.select(6000.0, 600.0)
        assertEquals(25.0, s.diameter, 0.0)
        assertEquals(76.0, s.spacing, 0.0)
        assertTrue(s.providedAs >= 6000.0)
    }
    @Test fun alwaysProvidesRequired() {
        var a = 50.0
        while (a < 9000.0) { assertTrue(DistributionSteel.select(a, 500.0).providedAs >= a); a += 37.0 }
    }
}
