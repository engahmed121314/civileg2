package com.civileg.app.domain.usecases

import com.civileg.app.domain.entities.BoqCategory
import com.civileg.app.domain.entities.MaterialPrices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculateElementBoqTest {

    private val useCase = CalculateElementBoq()

    @Test
    fun `tank project boq includes base plus wall waterproofing`() {
        val items = useCase.calculateTankBoq(
            tankLength = 4.0, tankWidth = 3.0, tankHeight = 2.5,
            wallThickness = 250.0, baseThickness = 300.0,
            wallRebarDia = 12.0, wallRebarSpacingH = 200.0, wallRebarSpacingV = 200.0,
            baseRebarDia = 12.0, baseRebarSpacing = 200.0,
            prices = MaterialPrices()
        )

        val waterproofing = items.single { it.itemId == "TNK_WP_001" }
        assertEquals(BoqCategory.MISCELLANEOUS, waterproofing.category)
        assertEquals("m2", waterproofing.unit)
        assertEquals(4.0 * 3.0 + 2.0 * (4.0 + 3.0) * 2.5, waterproofing.quantity, 1e-9)
        // No rate was entered: the line is NOT PRICED, never a catalog default.
        assertEquals(null, waterproofing.unitPrice)
        assertEquals(0.0, waterproofing.total, 1e-9)
    }

    @Test
    fun `retaining wall boq with the engine figure prints one designed steel row in tons`() {
        // Saved-design path: the whole-wall schedule figure (e.g. 1640.82 kg for the 4 m ECP case at 8 m
        // length) replaces the synthesized bar layout. steelItem labels its quantity ton: pass kg / 1000.
        val items = useCase.calculateRetainingWallBoq(
            wallLength = 8.0, totalHeight = 4.0, baseWidth = 2.0,
            baseThickness = 400.0, stemTopThickness = 250.0, stemBottomThickness = 400.0,
            mainRebarDia = 0.0, verticalRebarSpacing = 0.0,
            prices = MaterialPrices(),
            designedSteelKg = 1640.82, steelIsDesigned = true
        )

        val steelRows = items.filter { it.category == BoqCategory.REINFORCEMENT }
        assertEquals("one steel row, not a synthesized bar layout", 1, steelRows.size)
        assertEquals("RW_REINF_001", steelRows[0].itemId)
        assertEquals("ton", steelRows[0].unit)
        assertEquals("kg / 1000 because the label says ton", 1.64082, steelRows[0].quantity, 1e-9)
        assertTrue(steelRows[0].description.contains("designed bars from the bar schedule"))
        assertTrue("concrete still priced", items.any { it.category == BoqCategory.CONCRETE })
    }

    @Test
    fun `retaining wall boq without the engine figure keeps the manual bar layout`() {
        // Manual-entry path: dia and spacing are user inputs, not assumptions - unchanged behaviour.
        val items = useCase.calculateRetainingWallBoq(
            wallLength = 10.0, totalHeight = 4.0, baseWidth = 2.5,
            baseThickness = 400.0, stemTopThickness = 200.0, stemBottomThickness = 300.0,
            mainRebarDia = 16.0, verticalRebarSpacing = 150.0,
            prices = MaterialPrices()
        )
        assertTrue(items.any { it.itemId == "RW_REINF_V_001" })
        assertTrue(items.any { it.itemId == "RW_REINF_H_001" })
        assertTrue(items.none { it.itemId == "RW_REINF_001" })
    }

    @Test
    fun `retaining wall project boq includes earth face waterproofing`() {
        val items = useCase.calculateRetainingWallBoq(
            wallLength = 10.0, totalHeight = 4.0, baseWidth = 2.5,
            baseThickness = 400.0, stemTopThickness = 200.0, stemBottomThickness = 300.0,
            mainRebarDia = 16.0,
            verticalRebarSpacing = 150.0,
            prices = MaterialPrices()
        )

        val waterproofing = items.single { it.itemId == "RW_WP_001" }
        assertEquals(40.0, waterproofing.quantity, 1e-9)
        // No rate was entered: the line is NOT PRICED, never a catalog default.
        assertEquals(null, waterproofing.unitPrice)
    }

    @Test
    fun `the project page's tank takeoff agrees with the ring, both faces and the base edge`() {
        val items = useCase.calculateTankBoq(
            tankLength = 4.0, tankWidth = 3.0, tankHeight = 2.5,
            wallThickness = 250.0, baseThickness = 300.0,
            wallRebarDia = 12.0, wallRebarSpacingH = 200.0, wallRebarSpacingV = 200.0,
            baseRebarDia = 12.0, baseRebarSpacing = 200.0,
            prices = MaterialPrices()
        )

        // (4 x 3 - 3.5 x 2.5) x 2.5 = 8.125 m3 of wall, not the 8.75 the perimeter form billed.
        val wall = items.single { it.itemId == "TNK_WALL_001" }
        assertEquals(8.125, wall.quantity, 1e-9)

        // Outer 2*(4+3)*2.5 = 35, inner 2*(3.5+2.5)*2.5 = 30, base edge 2*(4+3)*0.3 = 4.2, so 69.2 m2 of form.
        val formwork = items.single { it.itemId == "TNK_FORM_001" }
        assertEquals(69.2, formwork.quantity, 1e-9)
        assertTrue("the row names both faces", formwork.description.contains("both faces"))

        // The base is cast on blinding, and the blinding is now billed: (4 + 0.2) x (3 + 0.2) x 0.1 = 1.344 m3.
        val blinding = items.single { it.itemId == "TNK_PC_001" }
        assertEquals(1.344, blinding.quantity, 1e-9)
        assertEquals("m³", blinding.unit)
    }
}
