package com.civileg.app.domain.plan2d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanLayersTest {

    @Test
    fun `every kind has a layer and every layer starts visible`() {
        val layers = PlanLayers.defaults()
        assertEquals(PlanElementKind.values().size, layers.size)
        assertEquals(PlanElementKind.values().toSet(), layers.map { it.kind }.toSet())
        assertTrue(layers.all { it.visible })
    }

    @Test
    fun `hiding one layer leaves the others as they were`() {
        val hidden = PlanLayers.withVisibility(PlanLayers.defaults(), PlanElementKind.FOOTING, false)
        assertFalse(PlanLayers.isVisible(hidden, PlanElementKind.FOOTING))
        assertTrue(PlanLayers.isVisible(hidden, PlanElementKind.COLUMN))
        assertEquals(PlanElementKind.values().size, hidden.size)
    }

    @Test
    fun `a kind missing from a stored list comes back at its default`() {
        // A plan written before a kind existed must not lose that kind from the drawing.
        val stored = listOf(PlanLayer(PlanElementKind.COLUMN, visible = false))
        val map = PlanLayers.byKind(stored)
        assertFalse(map.getValue(PlanElementKind.COLUMN).visible)
        assertTrue(map.getValue(PlanElementKind.FOOTING).visible)
        assertEquals(PlanElementKind.values().size, map.size)
    }
}
