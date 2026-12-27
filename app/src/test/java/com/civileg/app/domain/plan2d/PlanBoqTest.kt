// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.BoqCategory
import com.civileg.app.domain.entities.MaterialPrices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test
    fun `each element carries its own cost, and the total is their sum`() {
        val est = PlanBoq.estimate(
            state, table,
            MaterialPrices(concretePerM3 = 2000.0, steelPerTon = 30000.0, formworkPerM2 = 300.0)
        )
        val c1 = est.marks.single { it.mark == "C1" }
        // 0.45 m3 x 2000 + 0.0523 t x 30000 + 4.8 m2 x 300
        assertEquals(3909.0, c1.cost!!, 1e-6)
        val f1 = est.marks.single { it.mark == "F1" }
        // 2.42 m3 x 2000 + 0.0781 t x 30000 + 4.4 m2 x 300
        assertEquals(8503.0, f1.cost!!, 1e-6)
        assertEquals(12412.0, est.total!!, 1e-6)
    }

    @Test
    fun `an element missing one rate has no cost, and the plan prints no total`() {
        // The formwork rate is the one he has not typed. The element that needs it has no cost rather than a cost
        // short by its formwork, and the plan has no total rather than a sum of the elements that happened to price.
        val est = PlanBoq.estimate(state, table, MaterialPrices(concretePerM3 = 2000.0, steelPerTon = 30000.0))
        assertTrue(est.marks.all { it.cost == null })
        assertTrue(est.marks.all { it.missing == listOf(PlanBoq.PriceKind.FORMWORK) })
        assertNull(est.total)
    }

    @Test
    fun `a rate that is zero or negative is not a rate`() {
        val est = PlanBoq.estimate(state, table, MaterialPrices(concretePerM3 = 0.0, steelPerTon = 30000.0, formworkPerM2 = 300.0))
        assertNull(est.total)
        assertTrue(est.marks.all { PlanBoq.PriceKind.CONCRETE in it.missing })
    }
}
