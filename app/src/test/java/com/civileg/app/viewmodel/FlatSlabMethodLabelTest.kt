package com.civileg.app.viewmodel

import com.civileg.app.domain.DesignMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The flat slab report must print the method the numbers were computed with, not the method that was picked.
 *
 * EFM is not implemented: FlatSlab318Core.kt:452 warns that the equivalent frame method (8.11) is not
 * implemented and the results use the direct design method (8.10). So a report that printed the selection
 * claimed a method that never ran. The label now names both facts in one string, and it names EFM by name -
 * a hedge like "method not available" would leave the reader guessing which method produced the numbers.
 */
class FlatSlabMethodLabelTest {

    @Test
    fun ddmIsNamedAsTheMethodThatRan() {
        assertEquals("Direct Design Method", flatSlabMethodLabel(DesignMethod.DDM))
    }

    @Test
    fun efmIsNamedAndTheSubstitutionIsStated() {
        val label = flatSlabMethodLabel(DesignMethod.EFM)
        assertTrue("names EFM: $label", label.contains("EFM"))
        assertTrue("names the method that ran: $label", label.contains("Direct Design Method"))
        assertTrue("says it was not implemented: $label", label.contains("not implemented"))
    }
}
