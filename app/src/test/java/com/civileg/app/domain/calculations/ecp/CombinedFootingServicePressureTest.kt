// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The combined footing carries its service pressure as a computed value, not as the ultimate pressure divided back
 * out by a factor.
 *
 * A saved footing record and the bearing check are stated at service level, and the design recovers the service loads
 * before any of the statics run. These assert that the pressure reported at service level is the same statics run on
 * those loads.
 *
 * The cover here is pinned at 75 mm to hold the statics still: it is the value the engine used to carry and the
 * value these expectations were written against. It is not the code's cover - the app resolves one from ECP 203
 * Table 4-13 by exposure class and fcu, and the open cover row moves it to 20 to 25 mm. When that row lands these
 * expectations move with it, and a red here is that change, not the statics breaking.
 */
class CombinedFootingServicePressureTest {

    // The engine no longer defaults a cover: it refuses rather than stand a constant in for
    // Table 4-13. These tests are about the service statics and the saved shape, so they hand it
    // the 75 mm the engine used to carry, which keeps every number they assert.
    private fun symmetric() = ECPCombinedFooting().apply { coverMm = 75.0 }.design(
        p1 = 1000.0,
        p2 = 1000.0,
        col1Width = 400.0,
        col1Depth = 400.0,
        col2Width = 400.0,
        col2Depth = 400.0,
        distanceBetweenColumns = 5000.0,
        soilBearingCapacity = 200.0,
        footingThickness = 500.0,
        fcu = 25.0,
        fy = 360.0
    ,
            p1Service = (1000.0) / 1.5, p2Service = (1000.0) / 1.5)

    @Test
    fun `service pressure is the statics on the service loads`() {
        val r = symmetric()
        val area = r.footingLength * r.footingWidth
        val expected = (1000.0 + 1000.0) / 1.5 / area
        assertEquals(expected, r.qMaxService, 1e-6)
        assertEquals(expected, r.qMinService, 1e-6)
    }

    @Test
    fun `service pressure is below the ultimate one and carries no factor of its own`() {
        val r = symmetric()
        assertTrue("service ${r.qMaxService} should be below ultimate ${r.qMax}", r.qMaxService < r.qMax)
        // Symmetric loads, so the two differ by exactly the load factor the caller used.
        assertEquals(r.qMax, r.qMaxService * 1.5, 1e-6)
    }
}
