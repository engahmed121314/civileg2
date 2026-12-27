// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.HordiSlabSteelBasis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A hordi steel figure is a member total only when the rib count it is multiplied by exists.
 *
 * The BOQ row is a kg row in a table whose total adds kg across members. One rib's main bars in that column reads as
 * a member quantity and would be summed as one, so the row is either the product of that figure and the rib count
 * the page holds, printed as the arithmetic, or it says no total can be issued.
 */
class HordiSteelTotalTest {

    @Test
    fun oneRibTimesTheRibCountIsTheTotalAndTheArithmeticIsPrinted() {
        // 8.5 kg of main bars per rib over 12 ribs is 102 kg, and the label shows both numbers so it can be checked.
        assertEquals(102.0, HordiSlabSteelBasis.totalKg(8.5, 12), 1e-9)
        val label = HordiSlabSteelBasis.totalLabel(8.5, 12)
        assertTrue(label, label.contains("12 ribs"))
        assertTrue(label, label.contains("8.5 kg per rib"))
    }

    @Test
    fun theTotalNoteSaysWhatTheTotalStillLeavesOut() {
        assertTrue(HordiSlabSteelBasis.TOTAL_NOTE.contains("distribution"))
        assertTrue(HordiSlabSteelBasis.TOTAL_NOTE.contains("not included"))
        // It must not claim to be a whole member take-off.
        assertTrue(HordiSlabSteelBasis.TOTAL_NOTE.contains("main straight bar bodies"))
    }

    @Test
    fun theOneRibNoteStillSaysItIsNotATotalForTheCaseWithNoRibCount() {
        assertTrue(HordiSlabSteelBasis.ONE_RIB_NOTE.contains("ONE RIB ONLY"))
        assertTrue(HordiSlabSteelBasis.ONE_RIB_NOTE.contains("not a panel or member quantity"))
    }
}
