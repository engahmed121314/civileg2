package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.utils.StripFootingUtilization.Check
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StripFootingUtilizationTest {

    @Test
    fun `the largest demand over capacity governs and is named`() {
        val g = StripFootingUtilization.governing(
            listOf(
                Check("bearing", 180.0, 200.0),      // 0.90
                Check("longitudinal shear", 90.0, 150.0), // 0.60
                Check("punching column 1", 1.1, 1.0)  // 1.10
            )
        )
        assertEquals(1.1, g.ratio!!, 1e-9)
        assertEquals("punching column 1", g.governing)
        assertEquals(emptyList<String>(), g.skipped)
    }

    @Test
    fun `a check the engine could not compute is skipped and named, not counted as zero`() {
        val g = StripFootingUtilization.governing(
            listOf(
                Check("bearing", 180.0, 200.0),
                Check("punching column 2", Double.POSITIVE_INFINITY, 0.0)
            )
        )
        assertEquals(0.9, g.ratio!!, 1e-9)
        assertEquals("bearing", g.governing)
        assertEquals(1, g.skipped.size)
        assertEquals(true, g.skipped[0].startsWith("punching column 2"))
    }

    @Test
    fun `the five engine checks pair each demand with its own capacity`() {
        val checks = StripFootingUtilization.checksOf(
            bearingDemandKpa = 180.0,
            bearingCapacityKpa = 200.0,
            longitudinalShearDemandKn = 90.0,
            longitudinalShearCapacityKn = 150.0,
            transverseShearDemandKnPerM = 40.0,
            transverseShearCapacityKnPerM = 100.0,
            punching = listOf(Check("punching column 1", 1.1, 1.0)),
            requiredThicknessMm = 300.0,
            thicknessMm = 400.0
        )
        assertEquals(
            listOf("bearing", "longitudinal one-way shear", "transverse one-way shear", "punching column 1", "thickness"),
            checks.map { it.name }
        )
        assertEquals(200.0, checks[0].capacity, 1e-9)
        assertEquals(150.0, checks[1].capacity, 1e-9)
        assertEquals(100.0, checks[2].capacity, 1e-9)
        assertEquals(400.0, checks[4].capacity, 1e-9)
        assertEquals(1.1, StripFootingUtilization.governing(checks).ratio!!, 1e-9)
    }

    @Test
    fun `no computable check gives no ratio rather than a zero`() {
        val g = StripFootingUtilization.governing(listOf(Check("bearing", 180.0, 0.0)))
        assertNull(g.ratio)
        assertNull(g.governing)
        assertEquals(1, g.skipped.size)
    }
}
