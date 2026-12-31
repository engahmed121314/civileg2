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
    fun `a footing cast on the plain concrete layer has no soffit to form`() {
        val items = useCase.calculateFootingBoq(
            length = 2000.0, width = 2000.0, thickness = 500.0,
            concreteGrade = 25.0, astBottomX = 1200.0, astBottomY = 1200.0,
            rebarDia = 16.0, rebarSpacingX = 200.0, rebarSpacingY = 200.0,
            prices = MaterialPrices()
        )

        // The same function bills the P.C. layer the footing is cast on, so the underside is not formed.
        assertTrue("the P.C. layer is billed above it", items.any { it.itemId == "FTG_PC_001" })
        val formwork = items.single { it.itemId == "FTG_FORM_001" }
        // 2 * (2.0 + 2.0) * 0.5 = 4.0 m2 of edge, not the 8.0 m2 that added the whole 4.0 m2 footprint as a soffit.
        assertEquals(4.0, formwork.quantity, 1e-9)
        assertTrue("the row names the four edges", formwork.description.contains("four edges"))
        assertTrue("and does not claim five sides", !formwork.description.contains("5 sides"))
    }

    @Test
    fun `a combined footing has no soffit to form either`() {
        val items = useCase.calculateCombinedFootingBoq(
            length = 3000.0, width = 2000.0, thickness = 600.0,
            concreteGrade = 25.0, astBottomX = 1200.0, astBottomY = 1200.0,
            rebarDia = 16.0, rebarSpacingX = 200.0, rebarSpacingY = 200.0,
            prices = MaterialPrices()
        )

        val formwork = items.single { it.itemId == "CFTG_FORM_001" }
        // 2 * (3.0 + 2.0) * 0.6 = 6.0 m2 of edge, not 6.0 + 6.0.
        assertEquals(6.0, formwork.quantity, 1e-9)
        assertTrue(formwork.description.contains("four edges"))
    }

    @Test
    fun `a pile cap has no soffit to form either`() {
        val items = useCase.calculatePileCapBoq(
            length = 2400.0, width = 2400.0, thickness = 800.0,
            concreteGrade = 25.0, astBottomX = 1200.0, astBottomY = 1200.0,
            rebarDia = 16.0, rebarSpacingX = 200.0, rebarSpacingY = 200.0,
            prices = MaterialPrices()
        )

        val formwork = items.single { it.itemId == "PCAP_FORM_001" }
        // 2 * (2.4 + 2.4) * 0.8 = 7.68 m2 of edge, not 7.68 + 5.76.
        assertEquals(7.68, formwork.quantity, 1e-9)
        assertTrue(formwork.description.contains("four edges"))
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

        // (4 x 3 - 3.5 x 2.5) x 2.5 = 8.125 m3 of wall, not the 8.75 the perimeter form billed. The row bills it with
        // the app's 3% concrete waste, so the quantity is the ring times 1.03 = 8.36875.
        val wall = items.single { it.itemId == "TNK_WALL_001" }
        assertEquals((4.0 * 3.0 - 3.5 * 2.5) * 2.5 * 1.03, wall.quantity, 1e-9)
        // The row carries the formula it bills, so a change back to the perimeter model fails on the stated shape and
        // not on a number the next reader has to re-derive to notice.
        assertTrue(
            "the wall row states the ring it bills: ${wall.codeReference}",
            wall.codeReference?.contains("L - 2t") == true
        )

        // Outer 2*(4+3)*2.5 = 35, inner 2*(3.5+2.5)*2.5 = 30, base edge 2*(4+3)*0.3 = 4.2, so 69.2 m2 of form.
        val formwork = items.single { it.itemId == "TNK_FORM_001" }
        assertEquals(69.2, formwork.quantity, 1e-9)
        assertTrue("the row names both faces", formwork.description.contains("both faces"))

        // The base is cast on blinding, and the blinding is now billed: (4 + 0.2) x (3 + 0.2) x 0.1 = 1.344 m3.
        val blinding = items.single { it.itemId == "TNK_PC_001" }
        // The takeoff is 1.344 m3; blinding carries the same 3% spillage as every other concrete row, so the row bills 1.38432.
        assertEquals(1.38432, blinding.quantity, 1e-9)
        assertEquals("m³", blinding.unit)
    }
}
