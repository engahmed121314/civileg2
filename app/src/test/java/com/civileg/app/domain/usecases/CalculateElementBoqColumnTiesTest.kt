package com.civileg.app.domain.usecases

import com.civileg.app.domain.entities.MaterialPrices
import com.civileg.app.domain.entities.ReinforcementResult
import com.civileg.app.domain.entities.StirrupZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * The column BOQ's ties line used to carry zero tons: it prices calculateTiesWeight over the zones, that function
 * returned 0.0 on an empty list, and no caller in the tree passed a zone list. The item reads "Ties Detailed
 * Distribution (Incl. confinement & 7% waste)" and a zero there is a missing number, not a conservative default.
 *
 * Hand figure, 300 x 300 column, 3000 mm high, Dia 10 ties at 200 mm, 2 legs, cover 40:
 *  - outer perimeter = 2 x ((300 - 80) + (300 - 80)) + 100 = 980 mm, so one tie is 0.98 m
 *  - ties = 3000 / 200 + 1 = 16
 *  - bar area = pi x 10^2 / 4 = 78.54 mm2, so the weight is 16 x 78.54e-6 x 0.98 x 7850 = 9.667 kg = 0.009667 t
 *  - the line carries the page's 7 % waste, so 0.009667 x 1.07 = 0.010344 t
 * The zone case splits the same height, so the two cases must differ by what the zone spacing actually saves.
 */
class CalculateElementBoqColumnTiesTest {

    private val useCase = CalculateElementBoq()

    private fun ties(quantity: List<com.civileg.app.domain.entities.BoqItem>) =
        quantity.firstOrNull { it.itemId == "COL_TIES_001" }

    private fun column(zones: List<StirrupZone>) = useCase.calculateColumnBoq(
        width = 300.0, depth = 300.0, height = 3000.0,
        reinforcementResult = ReinforcementResult(
            astRequired = 900.0, astProvided = 1200.0, barDiameter = 16.0, numberOfBars = 6,
            tiesDiameter = 10.0, tiesSpacing = 200.0, numLegs = 2, zones = zones,
            isSafe = true, utilizationRatio = 0.5
        ),
        prices = MaterialPrices()
    )

    @Test
    fun `a column with no zone list prices its ties over the full height`() {
        val item = ties(column(emptyList()))
        assertNotNull("the ties line must be on the quantities", item)
        assertEquals("0.009667 t of ties x 1.07 waste", 0.010344, item!!.quantity, 1e-5)
    }

    @Test
    fun `a column with zones prices the zones, not one spacing`() {
        // 500 mm confined at each end at 100 mm, the middle 2000 mm at 200 mm: 6 + 11 + 6 = 23 ties.
        val zones = listOf(
            StirrupZone("confined, bottom", 0.0, 500.0, 100.0, diameter = 10),
            StirrupZone("between", 500.0, 2500.0, 200.0, diameter = 10),
            StirrupZone("confined, top", 2500.0, 3000.0, 100.0, diameter = 10)
        )
        val item = ties(column(zones))
        assertNotNull(item)
        val single = ties(column(emptyList()))!!.quantity
        assertEquals("a zoned column is not priced as one spacing", true, item!!.quantity != single)
        // 23 ties x 78.54e-6 x 0.98 x 7850 = 13.896 kg = 0.013896 t, x 1.07 = 0.014869 t
        assertEquals("the zone count is what the line prices", 0.014869, item.quantity, 1e-5)
    }
}
