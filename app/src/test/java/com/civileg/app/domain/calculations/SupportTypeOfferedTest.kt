// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The page offers one name per model. A hinged end and a roller end carry no moment and only a vertical reaction, so
 * HINGED_HINGED and ROLLER_HINGED are one model and offering both asks the user to choose between two labels for one
 * answer. The enum keeps the value because a saved beam may name it; the picker does not offer it, and a stored value
 * passes through canonical() before it is shown.
 */
class SupportTypeOfferedTest {
    private val types = CalculatorEngine.SupportType.entries

    @Test
    fun thePickerOffersOneNameForTheSimplySupportedModel() {
        val offered = CalculatorEngine.SupportType.offered
        assertEquals(4, offered.size)
        assertTrue(offered.contains(CalculatorEngine.SupportType.HINGED_HINGED))
        assertFalse(offered.contains(CalculatorEngine.SupportType.ROLLER_HINGED))
        // Every other model is still offered: this removes a duplicate, not a case.
        assertEquals(types.filter { it != CalculatorEngine.SupportType.ROLLER_HINGED }, offered)
    }

    @Test
    fun aStoredRollerBeamReadsAsTheModelItIs() {
        assertEquals(CalculatorEngine.SupportType.HINGED_HINGED, CalculatorEngine.SupportType.canonical(CalculatorEngine.SupportType.ROLLER_HINGED))
        // Every other value is returned as itself, so a saved cantilever or fixed beam is not renamed on the way in.
        types.filter { it != CalculatorEngine.SupportType.ROLLER_HINGED }.forEach {
            assertEquals(it, CalculatorEngine.SupportType.canonical(it))
        }
    }

    @Test
    fun theTwoValuesAreTheSameModel() {
        // The claim behind the whole row, asserted where it can be checked without the page: the domain mapping and the
        // statics agree. The end moments and reactions of both come from the same simply supported case.
        assertEquals(
            CalculatorEngine.SupportType.HINGED_HINGED.toDomain(),
            CalculatorEngine.SupportType.ROLLER_HINGED.toDomain()
        )
    }
}
