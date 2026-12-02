package com.civileg.app.viewmodel

import org.junit.Assert.*
import org.junit.Test

/** Export and drawing use the calculated snapshot; an edit after calculation must be detected (inputsChanged). */
class ShearWallStaleInputTest {
    private val base = ShearWallUiState()

    @Test fun noResultMeansNoStaleFlag() {
        assertFalse(base.inputsChanged())
    }

    @Test fun unchangedInputsAreNotStale() {
        val shown = base.copy(calcSnapshot = base)
        assertFalse(shown.inputsChanged())
    }

    @Test fun editedFieldOrCodeIsStale() {
        val shown = base.copy(calcSnapshot = base)
        assertTrue(shown.copy(shearForce = "900").inputsChanged())
        assertTrue(shown.copy(designCode = "SBC").inputsChanged())
        assertTrue(shown.copy(shearDepth = "3200").inputsChanged())
    }
}
