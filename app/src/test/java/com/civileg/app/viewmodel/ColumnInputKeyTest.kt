// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The column page's input key: the one value a shown result is valid for.
 *
 * [ColumnUiState.inputKey] is stored on the snapshot the result was solved with, and [ColumnUiState.resultIsStale]
 * compares it with the live state, so an input that changed without a recompute cannot leave a result standing, or a
 * report citing that input, as if the two still matched.
 *
 * The key has to cover every input the design reads and nothing else. A field left out is a staleness the flag cannot
 * see; a rebar field folded in would fire on the draft edit the Update action exists to adopt.
 */
class ColumnInputKeyTest {

    private val base = ColumnUiState()

    /** One copy per input the design reads, each differing in exactly one field. */
    private fun editedInputs(): Map<String, ColumnUiState> = mapOf(
        "width" to base.copy(width = "301"),
        "depth" to base.copy(depth = "301"),
        "height" to base.copy(height = "3.1"),
        "fcu" to base.copy(fcu = "30"),
        "fy" to base.copy(fy = "420"),
        "deadLoad" to base.copy(deadLoad = "601"),
        "liveLoad" to base.copy(liveLoad = "251"),
        "mxD" to base.copy(mxD = "1"),
        "mxL" to base.copy(mxL = "1"),
        "myD" to base.copy(myD = "1"),
        "myL" to base.copy(myL = "1"),
        "isSeismic" to base.copy(isSeismic = !base.isSeismic),
        "bracing" to base.copy(bracing = "BRACED"),
        "endCondition" to base.copy(endCondition = "FIXED"),
        "ecpExposureClass" to base.copy(ecpExposureClass = "2"),
        "ecpDurabilityRow" to base.copy(ecpDurabilityRow = "ROW"),
        "inclinationDeg" to base.copy(inclinationDeg = "5"),
        "leanAgainstH" to base.copy(leanAgainstH = !base.leanAgainstH),
        "horizontalKn" to base.copy(horizontalKn = "10"),
        "isCircular" to base.copy(isCircular = !base.isCircular),
        "connectedSlab" to base.copy(connectedSlab = "FLAT"),
        "hasCap" to base.copy(hasCap = !base.hasCap),
        "designCode" to base.copy(designCode = DesignCode.values().first { it != base.designCode }),
        "loadCombination" to base.copy(loadCombination = LoadCombination.values().first { it != base.loadCombination })
    )

    @Test
    fun `every design input is in the key`() {
        editedInputs().forEach { (field, edited) ->
            assertNotEquals("$field is not in inputKey", base.inputKey, edited.inputKey)
        }
    }

    @Test
    fun `the rebar draft is not in the key`() {
        assertEquals(base.inputKey, base.copy(autoOptimize = !base.autoOptimize).inputKey)
        assertEquals(base.inputKey, base.copy(manualNumBars = "6").inputKey)
        assertEquals(base.inputKey, base.copy(preferredDiameter = "20").inputKey)
    }

    @Test
    fun `an unchanged state keeps the same key`() {
        assertEquals(base.inputKey, base.copy().inputKey)
        assertEquals(base.inputKey, ColumnUiState().inputKey)
    }
}
