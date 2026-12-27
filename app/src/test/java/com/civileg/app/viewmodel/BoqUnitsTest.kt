// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoqUnitsTest {
    @Test
    fun steelStoredInKgIsPricedPerTon() {
        assertEquals(0.070458, steelKgToTons(70.458), 1e-9)
    }

    @Test
    fun beamFormworkUsesMmSectionAndMetreSpan() {
        // 250 x 600 mm, 5 m span: (2 x 0.6 + 0.25) x 5 = 7.25 m2
        assertEquals(7.25, beamFormworkM2(250.0, 600.0, 5.0), 1e-9)
        assertEquals(0.0, beamFormworkM2(0.0, 600.0, 5.0), 0.0)
    }

    private fun items() = listOf(
        com.civileg.app.domain.entities.BoqItem("C", "Concrete", com.civileg.app.domain.entities.BoqCategory.CONCRETE, "m3", 0.75, 1200.0),
        com.civileg.app.domain.entities.BoqItem("S", "Steel", com.civileg.app.domain.entities.BoqCategory.REINFORCEMENT, "ton", 0.07, 18000.0),
        com.civileg.app.domain.entities.BoqItem("F", "Formwork", com.civileg.app.domain.entities.BoqCategory.FORMWORK, "m2", 7.25, 150.0)
    )

    @Test
    fun designWithoutUserPricesHasNoPrice() {
        val out = boqWithUserPrices(items(), null)
        assertEquals(0.0, out.sumOf { it.total }, 0.0)
        assertEquals(null, out[0].unitPrice)
        assertTrue(out.none { it.priced })
        assertEquals(0.75, out[0].quantity, 0.0)
    }

    @Test
    fun designWithUserPricesIsPricedFromThemOnly() {
        val out = boqWithUserPrices(items(), com.civileg.app.db.UserUnitPrices(concretePerM3 = 2000.0, steelPerKg = 30.0))
        assertEquals(0.75 * 2000.0 + 0.07 * 30000.0, out.sumOf { it.total }, 1e-9)
        assertEquals(null, out[2].unitPrice)  // formwork has no user-entered rate: NOT PRICED
        assertEquals(0.0, out[2].total, 0.0)
    }

    @Test
    fun userUnitPricesAreReadFromSavedInput() {
        assertEquals(null, com.civileg.app.db.userUnitPricesFrom("{\"fcu\":25}"))
        assertEquals(null, com.civileg.app.db.userUnitPricesFrom("not json"))
        val p = com.civileg.app.db.userUnitPricesFrom("{\"unitPriceConcrete\":2000,\"unitPriceSteel\":30}")!!
        assertEquals(2000.0, p.concretePerM3, 0.0)
        assertEquals(30.0, p.steelPerKg, 0.0)
    }
}
