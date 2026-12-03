package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.BoqCategory
import com.civileg.app.domain.entities.MaterialPrices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The plan-to-BOQ bridge: quantities come from the table unchanged, steel is net BBS weight
 * in tons, and nothing is priced unless the user entered prices.
 */
class PlanBoqTest {

    private val state = PlanState(
        elements = listOf(
            PlacedElement(1, PlanElementKind.COLUMN, "c1", 0, 0),
            PlacedElement(2, PlanElementKind.FOOTING, "f1", 0, 0)
        )
    )

    private val table = PlanQuantities.PlanQuantityTable(
        elements = listOf(
            PlanQuantities.ElementRow("C1", PlanElementKind.COLUMN, "COL 300x500", 0.45, 4.8, 52.3, true),
            PlanQuantities.ElementRow("F1", PlanElementKind.FOOTING, "FTG 2200x2200", 2.42, 4.4, 78.1, false)
        ),
        bbs = emptyList(), byDiameter = emptyList(),
        totalConcreteM3 = 2.87, totalFormworkM2 = 9.2, totalBbsSteelKg = 130.4,
        failures = emptyList()
    )

    @Test
    fun everyElementRowBecomesConcreteSteelAndFormworkItems() {
        val est = PlanBoq.estimate(state, table, MaterialPrices(concretePerM3 = 2000.0, steelPerTon = 30000.0, formworkPerM2 = 300.0))
        assertEquals(6, est.items.size)
        val conc = est.items.single { it.itemId == "PLAN_COL_CONC_C1" }
        assertEquals(BoqCategory.CONCRETE, conc.category)
        assertEquals(0.45, conc.quantity, 1e-9)
        assertEquals(900.0, conc.total, 1e-9)
        val steel = est.items.single { it.itemId == "PLAN_FTG_STEEL_F1" }
        assertEquals("ton", steel.unit)
        assertEquals(0.0781, steel.quantity, 1e-9)   // net BBS kg / 1000, no waste factor on top
        assertTrue(est.priced)
        assertEquals(listOf("F1"), est.unconfirmedMarks)
    }

    @Test
    fun noUserPricesMeansNoCost() {
        val est = PlanBoq.estimate(state, table, null)
        assertTrue(!est.priced)
        assertTrue(est.items.all { it.unitPrice == null && it.total == 0.0 })
        assertEquals(6, est.items.size)
    }

    @Test
    fun billCarriesTheSameItems() {
        val bill = PlanBoq.bill(state, table, MaterialPrices())
        assertEquals(6, bill.items.size)
        assertEquals("EGP", bill.currency)
    }
}
