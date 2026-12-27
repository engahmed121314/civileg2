// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hordi export prints what is not complete instead of refusing the document. These cases pin which item each
 * state names, so the sheet cannot go out silent about a check it did not run.
 */
class HordiExportNotesTest {

    @Test
    fun theAssumedToppingIsNamedAsTheServiceabilityItem() {
        val en = HordiExportNotes.itemsEn(serviceabilityAssessed = false, bondClassAssessed = true, barBondClassKnown = true, isSafe = true)
        val ar = HordiExportNotes.itemsAr(serviceabilityAssessed = false, bondClassAssessed = true, barBondClassKnown = true, isSafe = true)
        assertEquals("one item, the deflection check: $en", 1, en.size)
        assertTrue("the item names serviceability: $en", en[0].contains("Serviceability"))
        assertEquals("the Arabic list carries the same one item: $ar", 1, ar.size)
        assertTrue("the Arabic item names الترخيم: $ar", ar[0].contains("الترخيم"))
    }

    @Test
    fun anUndeclaredBarSurfaceIsNamedAsTheDetailingItem() {
        val en = HordiExportNotes.itemsEn(serviceabilityAssessed = true, bondClassAssessed = false, barBondClassKnown = false, isSafe = true)
        assertEquals("one item, the bond qualification: $en", 1, en.size)
        assertTrue("the item names detailing: $en", en[0].contains("Detailing"))
    }

    @Test
    fun aResultThatPassedNothingStillSaysWhichItemIsOpen() {
        val en = HordiExportNotes.itemsEn(serviceabilityAssessed = false, bondClassAssessed = false, barBondClassKnown = false, isSafe = false)
        assertEquals("three items, each named: $en", 3, en.size)
        assertTrue("material is named: $en", en.any { it.startsWith("Material") })
    }

    @Test
    fun aCompleteResultCarriesNoItem() {
        val en = HordiExportNotes.itemsEn(serviceabilityAssessed = true, bondClassAssessed = true, barBondClassKnown = true, isSafe = true)
        val ar = HordiExportNotes.itemsAr(serviceabilityAssessed = true, bondClassAssessed = true, barBondClassKnown = true, isSafe = true)
        assertEquals("nothing to declare: $en", 0, en.size)
        assertEquals("nothing to declare in Arabic: $ar", 0, ar.size)
    }
}
