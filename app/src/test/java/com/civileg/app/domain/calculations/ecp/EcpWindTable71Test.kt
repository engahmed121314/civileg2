// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The table data itself: twenty-one named locations, the five values the print gives, and no second route to a number.
 *
 * These assertions are about the data, not the page: a row that loses its Arabic name, a duplicated location or a
 * speed that drifts from the printed column would still compile and still produce a result, which is why each one is
 * checked here rather than left to the page test.
 */
class EcpWindTable71Test {

    @Test
    fun `theTableNamesTwentyOneLocations`() {
        assertEquals(21, EcpWindTable71.entries.size)
        assertEquals("no location is listed twice", 21, EcpWindTable71.entries.map { it.nameEn }.distinct().size)
    }

    @Test
    fun `everyRowCarriesBothNamesAndAPrintedSpeed`() {
        EcpWindTable71.entries.forEach { row ->
            assertTrue("${row.nameEn} has no English name", row.nameEn.isNotBlank())
            assertTrue("${row.nameEn} has no Arabic name", row.nameAr.isNotBlank())
            assertTrue("${row.nameEn} has no speed", row.speedMs > 0.0)
        }
    }

    @Test
    fun `theSpeedsAreTheFiveTheTablePrints`() {
        assertEquals(listOf(42.0, 39.0, 36.0, 33.0, 30.0), EcpWindTable71.printedSpeeds())
    }

    @Test
    fun `eachPrintedGroupHoldsTheRowsTheTablePutsInIt`() {
        fun count(speed: Double) = EcpWindTable71.entries.count { it.speedMs == speed }
        assertEquals(3, count(42.0))
        assertEquals(3, count(39.0))
        assertEquals(5, count(36.0))
        assertEquals(4, count(33.0))
        assertEquals(6, count(30.0))
    }

    @Test
    fun `cairoIsThirtyThreeAndAnUnnamedPlaceIsNotARow`() {
        val cairo = EcpWindTable71.byName("Cairo")
        assertNotNull(cairo)
        assertEquals(33.0, cairo!!.speedMs, 0.0)
        assertNull("the table does not name a place it does not print", EcpWindTable71.byName("Giza"))
    }
}
