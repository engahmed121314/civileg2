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

    private fun slab(code: DesignCode, type: CalculatorEngine.SlabType) = testCalculatorEngine().designSlab(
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
    fun `a design saved before the refusal field existed carries null, and reads as not recorded`() {
        // The shape Gson produces for a payload written before the field existed: the refusal is null and the ratio
        // is the constructor's 0.0, not a stored measurement. The page reads that as "not recorded", prints no
        // percentage and invents no refusal, because none was saved.
        val legacy = CalculatorEngine.SlabResult(type = CalculatorEngine.SlabType.WAFFLE)
        assertEquals(null, legacy.refusalReason)
        assertEquals(0.0, legacy.utilizationRatio, 0.0)
    }
}
