package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.SlabDesignResult
import org.junit.Assert.*
import org.junit.Test

class HordiReviewTakeoffTest {
    private fun result(area: Double = 4 * Math.PI * 12 * 12 / 4) = SlabDesignResult(
        requiredReinforcement = 400.0, providedReinforcement = area,
        barDiameter = 12.0, barSpacing = 600.0, minThickness = 300.0,
        shearCapacity = 20.0, isSafe = true, utilizationRatio = 0.5
    )
    @Test fun `physical main bar count is conserved per one actual rib`() {
        val s = HordiReviewTakeoff.schedule(result(), "ECP", 6000.0, 600.0, 25.0)!!
        assertEquals(4, s.groups.single().totalCount)
        assertEquals(6000.0, s.groups.single().cutLengthMm, 0.0)
        assertEquals(1, s.groups.size)
        assertFalse(s.executionReady)
    }
    @Test fun `area demand is not rounded into adopted bars`() {
        assertNull(HordiReviewTakeoff.schedule(result(475.6), "ACI", 6000.0, 600.0, 25.0))
    }
    @Test fun `net concrete excludes hollow blocks`() {
        assertEquals(0.675, HordiReviewTakeoff.concreteM3(6000.0, 300.0, 50.0, 150.0, 600.0), 1e-10)
    }
    @Test fun `edits affect a new takeoff without mutating old schedule`() {
        val a = HordiReviewTakeoff.schedule(result(), "ECP", 6000.0, 600.0, 25.0)!!
        val b = HordiReviewTakeoff.schedule(result(), "SBC", 9000.0, 600.0, 25.0)!!
        assertEquals("ECP", a.code)
        assertEquals("SBC", b.code)
        assertEquals(6000.0, a.groups.single().bodyLengthMm, 0.0)
        assertEquals(9000.0, b.groups.single().bodyLengthMm, 0.0)
    }
    @Test(expected = IllegalArgumentException::class)
    fun `impossible topping rejected instead of clipped quantity`() {
        HordiReviewTakeoff.concreteM3(6000.0, 300.0, 350.0, 150.0, 600.0)
    }
    @Test fun `legacy unsafe flag cannot produce an adopted body schedule`() {
        assertNull(HordiReviewTakeoff.schedule(result().copy(isSafe = false), "ACI", 6000.0, 600.0, 25.0))
    }
    @Test fun `legacy safe flag does not override insufficient adopted steel`() {
        assertNull(HordiReviewTakeoff.schedule(result().copy(requiredReinforcement = 1721.25), "SBC", 6000.0, 600.0, 25.0))
    }
    @Test fun `noncatalog diameter returns withheld instead of schedule constructor error`() {
        val r = result(4 * Math.PI * 13 * 13 / 4).copy(barDiameter = 13.0)
        assertNull(HordiReviewTakeoff.schedule(r, "ACI", 6000.0, 600.0, 25.0))
    }
    @Test fun `unknown required steel cannot produce body quantities`() {
        assertNull(HordiReviewTakeoff.schedule(result().copy(requiredReinforcement = Double.NaN), "SBC", 6000.0, 600.0, 25.0))
    }

    @Test fun `both ends continuous cranks half the bars with the 45 degree extra`() {
        // 4 bars dia 12, rib height 300 - 50 = 250, cover 25: rise = 250 - 2 x 25 - 12 = 188 mm.
        // Extra per cranked bar = 2 x (sqrt 2 - 1) x 188 = 155.74 mm. Cranked bars = ceil(4 x 0.5) = 2.
        val s = HordiReviewTakeoff.schedule(result(), "ECP", 6000.0, 600.0, 25.0, 30.0, 400.0,
            com.civileg.app.domain.calculations.base.SlabSupportCondition.BOTH_ENDS_CONTINUOUS, 300.0, 50.0)!!
        assertEquals(2, s.groups.size)
        assertEquals(2, s.groups[0].totalCount); assertEquals(6000.0, s.groups[0].cutLengthMm, 1e-6)
        assertEquals(2, s.groups[1].totalCount); assertEquals(6155.74, s.groups[1].cutLengthMm, 0.01)
    }

    @Test fun `unspecified support condition keeps straight bars`() {
        val s = HordiReviewTakeoff.schedule(result(), "ECP", 6000.0, 600.0, 25.0, 30.0, 400.0,
            com.civileg.app.domain.calculations.base.SlabSupportCondition.UNSPECIFIED, 300.0, 50.0)!!
        assertEquals(1, s.groups.size)
        assertEquals(6000.0, s.groups.single().cutLengthMm, 0.0)
    }

    @Test fun `cantilever keeps straight bars`() {
        val s = HordiReviewTakeoff.schedule(result(), "ECP", 6000.0, 600.0, 25.0, 30.0, 400.0,
            com.civileg.app.domain.calculations.base.SlabSupportCondition.CANTILEVER, 300.0, 50.0)!!
        assertEquals(1, s.groups.size)
    }
}
