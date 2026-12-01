package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.SlabDesignResult
import org.junit.Assert.*
import org.junit.Test

class HordiUtilizationDisplayTest {
    private fun r(util: Double, req: Double, prov: Double, vc: Double, failed: Boolean?, marker: Boolean = false) = SlabDesignResult(
        requiredReinforcement = req, providedReinforcement = prov, barDiameter = 12.0, barSpacing = 500.0,
        minThickness = 250.0, shearCapacity = vc, isSafe = false, utilizationRatio = util, assessedFailure = failed, utilizationIsFailureMarker = marker)

    @Test fun `layout failure marker is not printed as a ratio`() {
        // device run bH2 sec4: As 244.8 / 339.3, V 10 / Vc 20.67, engine value 2.0 from the layout failure
        val res = r(2.0, 244.8, 339.3, 20.67, true, marker = true)
        assertEquals(0.7215, HordiUtilizationDisplay.measuredRatio(res, 10.0), 1e-3)
        assertTrue(HordiUtilizationDisplay.isFailureMarker(res, 10.0))
    }
    @Test fun `real overload above 1 is shown as measured`() {
        assertFalse(HordiUtilizationDisplay.isFailureMarker(r(1.45, 300.0, 200.0, 20.0, true), 10.0))
        assertFalse(HordiUtilizationDisplay.isFailureMarker(r(1.5, 200.0, 400.0, 20.0, true), 30.0))
    }
    @Test fun `a measured ratio of two stays a ratio`() {
        assertFalse(HordiUtilizationDisplay.isFailureMarker(r(2.0, 400.0, 200.0, 20.0, true), 10.0))
    }
    @Test fun `passing case is never a marker`() {
        assertFalse(HordiUtilizationDisplay.isFailureMarker(r(0.72, 244.8, 339.3, 20.67, false), 10.0))
    }
    @Test fun `marker with measured overload shows the real ratio`() {
        val res = r(2.0, 244.8, 339.3, 20.67, true, marker = true).copy(utilizationMeasuredRatio = 1.45)
        assertEquals(1.45, HordiUtilizationDisplay.displayRatio(res)!!, 1e-9)
    }
    @Test fun `marker with measured below one or unknown shows n a`() {
        assertNull(HordiUtilizationDisplay.displayRatio(r(2.0, 244.8, 339.3, 20.67, true, marker = true).copy(utilizationMeasuredRatio = 0.72)))
        assertNull(HordiUtilizationDisplay.displayRatio(r(2.0, 244.8, 339.3, 20.67, true, marker = true)))
    }
    @Test fun `no marker shows the engine ratio`() {
        assertEquals(0.72, HordiUtilizationDisplay.displayRatio(r(0.72, 244.8, 339.3, 20.67, false))!!, 1e-9)
    }
    @Test fun `marker check name is carried and blank is dropped`() {
        val named = r(2.0, 244.8, 339.3, 20.67, true, marker = true).copy(utilizationMarkerCheck = "ductility c/d 0.420 > 0.42, ECP 203-2025 Table 4-1 p. 4-6")
        assertEquals("ductility c/d 0.420 > 0.42, ECP 203-2025 Table 4-1 p. 4-6", HordiUtilizationDisplay.markerCheckName(named))
        assertNull(HordiUtilizationDisplay.markerCheckName(named.copy(utilizationMarkerCheck = " ")))
        assertNull(HordiUtilizationDisplay.markerCheckName(named.copy(utilizationMarkerCheck = null)))
    }
}
