// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.DesignNumberFormat
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The marker the engines raise is dropped at the slabs-page boundary: `CalculatorEngine.SlabResult` carried the ratio
 * and nothing else, so the card and the exported report printed a stand-in as a measurement. These cases go in through
 * `designSlab`, the function the page calls, and then ask the same two functions the card and the report ask, so a
 * marker that stops at the boundary fails here instead of reaching a reader.
 */
class SlabUtilizationMarkerTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun slab(type: CalculatorEngine.SlabType, code: DesignCode) =
        engine.designSlab(
            lxM = 6.0, lyM = 6.0, deadLoad = 4.0, liveLoad = 3.0,
            fcu = 30.0, fy = 360.0, ts = 250.0, preferredDiameter = 12,
            code = code, type = type,
            dropPanelThickness = 280.0, columnSize = 500.0, prestressForce = 1500.0
        )

    @Test
    fun `a waffle the engine never assessed reaches the page and the report as n-a, not as a percentage`() {
        val r = slab(CalculatorEngine.SlabType.WAFFLE, DesignCode.SBC)
        assertTrue("the engine's marker is dropped at the boundary", r.utilizationIsFailureMarker)
        assertTrue("the card would still print a percentage", UtilizationDisplay.isNotMeasured(r))
        assertEquals("the ring is filled to a stand-in", 0f, UtilizationDisplay.ringProgress(r), 0f)
        val row = UtilizationDisplay.reportText(r)
        assertTrue("the report row prints the stand-in as a number: $row", row.startsWith("n/a"))
        r.utilizationMarkerCheck?.let {
            assertTrue("the report row does not name the check: $row", row.contains(it))
        }
    }

    @Test
    fun `a design with a measured ratio still prints its percentage on the card and in the report`() {
        val r = slab(CalculatorEngine.SlabType.SOLID, DesignCode.ECP)
        assertFalse("a solid slab's ratio is a measurement", r.utilizationIsFailureMarker)
        assertFalse(UtilizationDisplay.isNotMeasured(r))
        assertEquals(DesignNumberFormat.percent(r.utilizationRatio, 1), UtilizationDisplay.reportText(r))
        assertEquals(DesignNumberFormat.progress(r.utilizationRatio), UtilizationDisplay.ringProgress(r), 0f)
    }
}
