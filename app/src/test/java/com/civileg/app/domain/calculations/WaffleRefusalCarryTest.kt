package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The slab page's waffle branch passes a support case of ON_COLUMNS, which the ECP engine refuses. What it hands
 * back must say so: the refusal sentence travels on the result and the ratio stays a marker, so no surface can
 * print "0.0%" beside NOT SAFE and read as a computed zero.
 */
class WaffleRefusalCarryTest {

    private fun slab(code: DesignCode, type: CalculatorEngine.SlabType) = CalculatorEngine().designSlab(
        lx = 6.0, ly = 6.0, deadLoad = 4.0, liveLoad = 3.0, fcu = 25.0, fy = 360.0, ts = 450.0,
        preferredDiameter = 12, code = code, type = type, ribWidth = 120.0, ribSpacing = 600.0
    )

    @Test
    fun `an ECP waffle refusal carries the engine's own sentence, not a ratio`() {
        val r = slab(DesignCode.ECP, CalculatorEngine.SlabType.WAFFLE)
        val reason = r.refusalReason
        assertNotNull("the refusal reason must travel on the result", reason)
        assertTrue(reason!!.trim().isNotEmpty())
        // The engine's own words, carried, not a sentence written for the page.
        assertTrue(reason.contains("slab carried directly on columns"))
        assertTrue(reason.contains("drop panel and a flat-slab analysis"))
        assertEquals(0.0, r.utilizationRatio, 0.0)
        assertFalse(r.isSafe)
    }

    @Test
    fun `the topping neither ribbed type asks for is carried as a field`() {
        // Both ribbed branches pass 50 mm to their engine without collecting it from the user.
        assertEquals(50.0, slab(DesignCode.SBC, CalculatorEngine.SlabType.WAFFLE).assumedToppingMm!!, 0.0)
        assertEquals(50.0, slab(DesignCode.ECP, CalculatorEngine.SlabType.HOLLOW_BLOCK).assumedToppingMm!!, 0.0)
        // A solid slab asks for every input it uses, so it carries no assumed topping.
        assertEquals(null, slab(DesignCode.ECP, CalculatorEngine.SlabType.SOLID).assumedToppingMm)
    }

    @Test
    fun `a design saved before the refusal field existed carries null in both fields`() {
        // This is the shape Gson produces for a payload written before these fields existed: both null, and the page
        // must read that as "not recorded" - it prints no ratio and invents no refusal.
        val legacy = CalculatorEngine.SlabResult(type = CalculatorEngine.SlabType.WAFFLE)
        assertEquals(null, legacy.refusalReason)
        assertEquals(null, legacy.assumedToppingMm)
        assertEquals(0.0, legacy.utilizationRatio, 0.0)
    }
}
