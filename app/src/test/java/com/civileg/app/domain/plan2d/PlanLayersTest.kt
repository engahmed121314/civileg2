package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode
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
    @Test
    fun `the drawing shows the visible elements and keeps the plan's order`() {
        val placed = PlanState(
            grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0)),
            columnTypes = listOf(ColumnTypeDef("CT1", "C1", 400.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)),
            footingTypes = listOf(FootingTypeDef("FT1", "F1", 800.0, 600.0, 150.0, 300.0, 600.0, 25.0, 400.0, DesignCode.ECP)),
            elements = listOf(
                PlacedElement(1, PlanElementKind.COLUMN, "CT1", 0, 0),
                PlacedElement(2, PlanElementKind.FOOTING, "FT1", 0, 0),
                PlacedElement(3, PlanElementKind.COLUMN, "CT1", 1, 1)
            )
        )
        val hidden = PlanLayers.withVisibility(placed.layers, PlanElementKind.FOOTING, false)

        val shown = PlanLayers.visibleElements(placed.elements, hidden)
        assertEquals(listOf(1, 3), shown.map { it.id })
        // Marks are numbered over the whole plan, so hiding a layer does not renumber what is still shown.
        assertEquals(listOf("C1", "C2"), shown.map { placed.markOf(it) })
        // Nothing is hidden by default: the same call returns the plan untouched.
        assertEquals(placed.elements, PlanLayers.visibleElements(placed.elements, placed.layers))
    }

    @Test
    fun `the page and the sheet draw the same elements`() {
        val placed = PlanState(
            grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0)),
            columnTypes = listOf(ColumnTypeDef("CT1", "C1", 400.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)),
            footingTypes = listOf(FootingTypeDef("FT1", "F1", 800.0, 600.0, 150.0, 300.0, 600.0, 25.0, 400.0, DesignCode.ECP)),
            elements = listOf(
                PlacedElement(1, PlanElementKind.COLUMN, "CT1", 0, 0),
                PlacedElement(2, PlanElementKind.FOOTING, "FT1", 0, 0),
                PlacedElement(3, PlanElementKind.COLUMN, "CT1", 1, 1)
            )
        )
        for (kind in PlanElementKind.values()) {
            val state = placed.copy(layers = PlanLayers.withVisibility(placed.layers, kind, false))
            val page = PlanDrawing.of(
                state,
                mapOf("CT1" to (400.0 to 600.0)),
                mapOf("FT1" to (2200.0 to 2200.0))
            ).elements.map { it.elementId }
            val sheet = PlanLayers.visibleElements(state.elements, state.layers).map { it.id }
            assertEquals("hidden $kind", sheet, page)
        }
    }

    @Test
    fun `the hidden kinds are named in the enum's order`() {
        assertEquals(emptyList<PlanElementKind>(), PlanLayers.hiddenKinds(PlanLayers.defaults()))
        val two = PlanLayers.withVisibility(
            PlanLayers.withVisibility(PlanLayers.defaults(), PlanElementKind.FOOTING, false),
            PlanElementKind.COLUMN,
            false
        )
        assertEquals(listOf(PlanElementKind.COLUMN, PlanElementKind.FOOTING), PlanLayers.hiddenKinds(two))
    }

}
