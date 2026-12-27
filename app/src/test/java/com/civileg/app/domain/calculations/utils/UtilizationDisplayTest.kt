// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.ReinforcementResult
import com.civileg.app.domain.entities.ShearCheckResult
import com.civileg.app.domain.entities.SlabDesignResult
import org.junit.Assert.*
import org.junit.Test

class UtilizationDisplayTest {
    private fun r(util: Double, req: Double, prov: Double, vc: Double, failed: Boolean?, marker: Boolean = false) = SlabDesignResult(
        requiredReinforcement = req, providedReinforcement = prov, barDiameter = 12.0, barSpacing = 500.0,
        minThickness = 250.0, shearCapacity = vc, isSafe = false, utilizationRatio = util, assessedFailure = failed, utilizationIsFailureMarker = marker)

    @Test fun `layout failure marker is not printed as a ratio`() {
        // device run bH2 sec4: As 244.8 / 339.3, V 10 / Vc 20.67, engine value 2.0 from the layout failure
        val res = r(2.0, 244.8, 339.3, 20.67, true, marker = true)
        assertEquals(0.7215, UtilizationDisplay.measuredRatio(res, 10.0), 1e-3)
        assertTrue(UtilizationDisplay.isFailureMarker(res, 10.0))
    }
    @Test fun `real overload above 1 is shown as measured`() {
        assertFalse(UtilizationDisplay.isFailureMarker(r(1.45, 300.0, 200.0, 20.0, true), 10.0))
        assertFalse(UtilizationDisplay.isFailureMarker(r(1.5, 200.0, 400.0, 20.0, true), 30.0))
    }
    @Test fun `a measured ratio of two stays a ratio`() {
        assertFalse(UtilizationDisplay.isFailureMarker(r(2.0, 400.0, 200.0, 20.0, true), 10.0))
    }
    @Test fun `passing case is never a marker`() {
        assertFalse(UtilizationDisplay.isFailureMarker(r(0.72, 244.8, 339.3, 20.67, false), 10.0))
    }
    @Test fun `marker with measured overload shows the real ratio`() {
        val res = r(2.0, 244.8, 339.3, 20.67, true, marker = true).copy(utilizationMeasuredRatio = 1.45)
        assertEquals(1.45, UtilizationDisplay.displayRatio(res)!!, 1e-9)
    }
    @Test fun `marker with measured below one or unknown shows n a`() {
        assertNull(UtilizationDisplay.displayRatio(r(2.0, 244.8, 339.3, 20.67, true, marker = true).copy(utilizationMeasuredRatio = 0.72)))
        assertNull(UtilizationDisplay.displayRatio(r(2.0, 244.8, 339.3, 20.67, true, marker = true)))
    }
    @Test fun `no marker shows the engine ratio`() {
        assertEquals(0.72, UtilizationDisplay.displayRatio(r(0.72, 244.8, 339.3, 20.67, false))!!, 1e-9)
    }
    @Test fun `marker check name is carried and blank is dropped`() {
        val named = r(2.0, 244.8, 339.3, 20.67, true, marker = true).copy(utilizationMarkerCheck = "ductility c/d 0.420 > 0.42, ECP 203-2025 Table 4-1")
        assertEquals("ductility c/d 0.420 > 0.42, ECP 203-2025 Table 4-1", UtilizationDisplay.markerCheckName(named))
        assertNull(UtilizationDisplay.markerCheckName(named.copy(utilizationMarkerCheck = " ")))
        assertNull(UtilizationDisplay.markerCheckName(named.copy(utilizationMarkerCheck = null)))
    }

    // The shared interface: any result that reports a ratio reads through the same display rule.
    // The marker members are constructor properties on these two types now, so an engine can set the
    // state it reports without waiting for a display change.
    @Test fun `a reinforcement result reads through the shared interface`() {
        val reinf = ReinforcementResult(
            astRequired = 800.0, astProvided = 1000.0, barDiameter = 16.0, numberOfBars = 5,
            tiesDiameter = 8.0, tiesSpacing = 200.0, isSafe = true, utilizationRatio = 0.8
        )
        assertEquals(0.8, UtilizationDisplay.displayRatio(reinf)!!, 1e-9)
        assertFalse(UtilizationDisplay.isFailureMarker(reinf))
        assertNull(UtilizationDisplay.markerCheckName(reinf))
    }

    @Test fun `a shear check reads through the shared interface`() {
        val shear = ShearCheckResult(appliedShear = 120.0, shearCapacity = 100.0, isSafe = false, utilizationRatio = 1.2)
        assertEquals(1.2, UtilizationDisplay.displayRatio(shear)!!, 1e-9)
        assertFalse(UtilizationDisplay.isFailureMarker(shear))
    }

    @Test fun `a reinforcement result carries a layout-failure marker`() {
        // The state a rib layout that does not fit produces: the engine raises the ratio to its
        // placeholder and names the check, so the page must print n/a and the clause, not 200%.
        val reinf = ReinforcementResult(
            astRequired = 800.0, astProvided = 1000.0, barDiameter = 16.0, numberOfBars = 5,
            tiesDiameter = 8.0, tiesSpacing = 200.0, isSafe = false, utilizationRatio = 2.0,
            utilizationIsFailureMarker = true,
            utilizationMarkerCheck = "5 bars do not fit the rib, SBC 304 §9.8.1"
        )
        assertTrue(UtilizationDisplay.isFailureMarker(reinf))
        assertNull(UtilizationDisplay.displayRatio(reinf))
        assertEquals("5 bars do not fit the rib, SBC 304 §9.8.1", UtilizationDisplay.markerCheckName(reinf))
    }

    @Test fun `a shear check carries a not-formed marker`() {
        // No capacity could be formed for this geometry, so there is no ratio to print at all.
        val shear = ShearCheckResult(
            appliedShear = 0.0, shearCapacity = 0.0, isSafe = true, utilizationRatio = 2.0,
            utilizationIsFailureMarker = true,
            utilizationMarkerCheck = "punching shear capacity not formed, ECP 203-2025 6-4-2-1"
        )
        assertTrue(UtilizationDisplay.isFailureMarker(shear))
        assertNull(UtilizationDisplay.displayRatio(shear))
        assertEquals("punching shear capacity not formed, ECP 203-2025 6-4-2-1", UtilizationDisplay.markerCheckName(shear))
    }

    @Test fun `demand over a positive finite capacity keeps the measured ratio`() {
        assertEquals(30.0 / 35.5, UtilizationDisplay.demandOverCapacity(30.0, 35.5)!!, 1e-9)
        assertEquals(48.0 / 36.3, UtilizationDisplay.demandOverCapacity(48.0, 36.3)!!, 1e-9)
    }

    @Test fun `zero or negative capacity has no utilization ratio`() {
        assertNull(UtilizationDisplay.demandOverCapacity(30.0, 0.0))
        assertNull(UtilizationDisplay.demandOverCapacity(30.0, -1.0))
    }

    @Test fun `a marked result keeps a genuine overload as its measured ratio`() {
        val shear = ShearCheckResult(
            appliedShear = 150.0, shearCapacity = 100.0, isSafe = false, utilizationRatio = 2.0,
            utilizationIsFailureMarker = true, utilizationMeasuredRatio = 1.5,
            utilizationMarkerCheck = "shear demand over capacity, ECP 203-2025 6-4-2-1"
        )
        assertEquals(1.5, UtilizationDisplay.displayRatio(shear)!!, 1e-9)
    }
}
