package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.ecp.ECPSlab
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-2-1-2-1 item 3: the slab thickness is floored at 80 mm cast in place under static loads
 * and at 120 mm under dynamic or moving loads. The 120 mm floor is selected by the engineer's declaration and by
 * nothing else: not by a load magnitude, not by a default, and it is never silently replaced by the 80 mm one.
 *
 * The worked case is the one that exposed the gap: a 2000 mm simply supported span gives 2000/30 = 66.7 mm, so the floor
 * governs, and the floor is 80 mm for a static slab and 120 mm for one under dynamic or moving loads.
 */
class SlabThicknessFloorTest {

    private val engine: CalculatorEngine = testCalculatorEngine()

    private fun page(dynamicOrMovingLoad: Boolean, ts: Double, liveLoad: Double = 3.0): CalculatorEngine.SlabResult =
        engine.designSlab(
            lxM = 2.0, lyM = 6.0, deadLoad = 2.0, liveLoad = liveLoad,
            fcu = 30.0, fy = 400.0, ts = ts, preferredDiameter = 12,
            code = DesignCode.ECP,
            supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
            dynamicOrMovingLoad = dynamicOrMovingLoad
        )

    private fun minThicknessRow(r: CalculatorEngine.SlabResult) =
        r.safetyChecks.first { it.name.startsWith("Min Thickness") }

    @Test
    fun `the worked case floors at 80 mm for a static slab`() {
        // 2000 / 30 = 66.7 mm, below both floors, so the floor decides.
        val t = ECPSlab.minSlabThickness(2000.0, SlabSupportCondition.SIMPLY_SUPPORTED, dynamicOrMovingLoad = false)
        assertEquals("a 2000 mm simply supported slab under static loads must floor at 80 mm, got $t", 80.0, t, 1e-9)
    }

    @Test
    fun `the same case floors at 120 mm when the engineer declares dynamic or moving loads`() {
        val t = ECPSlab.minSlabThickness(2000.0, SlabSupportCondition.SIMPLY_SUPPORTED, dynamicOrMovingLoad = true)
        assertEquals("the same slab declared under dynamic or moving loads must floor at 120 mm, got $t", 120.0, t, 1e-9)
    }

    @Test
    fun `the ratio still governs above the floor, on both declarations`() {
        val static = ECPSlab.minSlabThickness(6000.0, SlabSupportCondition.SIMPLY_SUPPORTED, dynamicOrMovingLoad = false)
        val dynamic = ECPSlab.minSlabThickness(6000.0, SlabSupportCondition.SIMPLY_SUPPORTED, dynamicOrMovingLoad = true)
        assertEquals("6000/30 must govern at 200 mm under static loads, got $static", 200.0, static, 1e-9)
        assertEquals("the 120 mm floor must not raise a ratio already above it, got $dynamic", 200.0, dynamic, 1e-9)
    }

    @Test
    fun `the page requires 80 mm, passes it, and says which floor it applied`() {
        val r = page(dynamicOrMovingLoad = false, ts = 80.0)
        // The three terms separately: the span-derived minimum, the floor, and which of the two governed.
        // 2.0 m / 30 = 66.67 mm, and the floor is above it, so the floor is what the page reports.
        val spanTerm = 2000.0 / 30.0
        assertEquals("the span-derived minimum for a 2.0 m simply supported slab, got $spanTerm", 66.6667, spanTerm, 1e-3)
        assertEquals("the floor must govern, not the span term: limit ${minThicknessRow(r).limit} against span term $spanTerm",
            80.0, minThicknessRow(r).limit, 1e-9)
        assertEquals("the static page must require 80 mm, got ${r.minThickness}", 80.0, r.minThickness, 1e-9)
        assertTrue("80 mm must satisfy the static floor, got ${minThicknessRow(r).value} against ${minThicknessRow(r).limit}",
            minThicknessRow(r).isSafe)
        assertTrue("the page must name the 80 mm floor and its clause, notes: ${r.suggestions}",
            r.suggestions.any { it.contains("80 mm") && it.contains("6-2-1-2-1") })
    }

    @Test
    fun `the page requires 120 mm when the load is declared dynamic, and 80 mm does not pass`() {
        val r = page(dynamicOrMovingLoad = true, ts = 80.0)
        assertEquals("the dynamic floor must govern, not the span term: limit ${minThicknessRow(r).limit}", 120.0, minThicknessRow(r).limit, 1e-9)
        assertEquals("the dynamic page must require 120 mm, got ${r.minThickness}", 120.0, r.minThickness, 1e-9)
        assertFalse("80 mm must not pass the 120 mm floor, got ${minThicknessRow(r).value} against ${minThicknessRow(r).limit}",
            minThicknessRow(r).isSafe)
        assertTrue("the page must name the 120 mm floor and its clause, notes: ${r.suggestions}",
            r.suggestions.any { it.contains("120 mm") && it.contains("6-2-1-2-1") })
        assertTrue("120 mm must satisfy the dynamic floor, got ${minThicknessRow(page(true, 120.0)).value}",
            minThicknessRow(page(true, 120.0)).isSafe)
    }

    @Test
    fun `a heavy live load does not select the dynamic floor by itself`() {
        // Nothing infers the declaration from a load value: 20 kN/m2 of live load with the declaration off keeps the 80 mm floor.
        val r = page(dynamicOrMovingLoad = false, ts = 80.0, liveLoad = 20.0)
        assertEquals("a heavy static load must still floor at 80 mm, got ${r.minThickness} against limit ${minThicknessRow(r).limit}", 80.0, r.minThickness, 1e-9)
        assertTrue("the static floor must still be met at 80 mm, got ${minThicknessRow(r).value}", minThicknessRow(r).isSafe)
    }
}
