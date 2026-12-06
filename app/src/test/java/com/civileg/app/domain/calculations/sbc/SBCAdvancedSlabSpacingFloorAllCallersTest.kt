package com.civileg.app.domain.calculations.sbc

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The 100 mm spacing floor was only guarded on the cantilever path. The other callers of designFlexureSection - the flat
 * plate and the flat slab with drop panels - still reached selectSaudiBar with maxSpacing = 3t below the floor and threw
 * "Cannot coerce value to an empty range". The guard now sits in designFlexureSection itself, so every caller refuses
 * the thickness by name. It does not clamp the spacing, and where the cover is not in scope the message says so rather
 * than naming a minimum it cannot compute.
 */
class SBCAdvancedSlabSpacingFloorAllCallersTest {

    private val engine = SBCAdvancedSlab()

    private fun refusalOf(block: () -> Unit): String? = try {
        block(); null
    } catch (e: IllegalArgumentException) { e.message }

    @Test
    fun aThinFlatPlateIsRefusedByName() {
        val m = refusalOf {
            engine.designFlatPlate(30.0, 420.0, 25.0, 6000.0, 6000.0, 400.0, 12.0)
        }
        assertTrue("the flat plate must refuse the thickness", m != null)
        assertTrue(m!!, m.contains("25 mm"))
        assertTrue(m, m.contains("3t = 75 mm"))
        assertTrue(m, m.contains("is 34 mm"))
        assertTrue("it says the cover is not in scope", m.contains("cover is not in scope"))
        assertFalse("it must not be the coercion error", m.contains("Cannot coerce"))
    }

    // This path passes the slab plus the drop to the flexure section, so it only falls under the floor when the two
    // together are under 34 mm: 25 mm slab plus a 5 mm drop is 30 mm, and 3t = 90 mm.
    @Test
    fun aThinFlatSlabWithDropPanelsIsRefusedByName() {
        val m = refusalOf {
            engine.designFlatSlabWithDropPanels(30.0, 420.0, 25.0, 5.0, 2000.0, 6000.0, 6000.0, 400.0, 12.0)
        }
        assertTrue("the flat slab must refuse the thickness", m != null)
        assertTrue(m!!, m.contains("30 mm"))
        assertTrue(m, m.contains("3t = 90 mm"))
        assertTrue(m, m.contains("is 34 mm"))
        assertFalse(m.contains("Cannot coerce"))
    }

    @Test
    fun aNormalFlatPlateIsNotRefused() {
        val r = engine.designFlatPlate(30.0, 420.0, 200.0, 6000.0, 6000.0, 400.0, 12.0)
        assertTrue(r.flexureResult.requiredReinforcement > 0.0)
    }
}
