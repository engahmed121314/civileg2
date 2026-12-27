// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.calculations.base.BeamSteelBasis
import com.civileg.app.domain.calculations.base.TankSteelBasis
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What each element's factory puts on the summary, so the sheet and the BOQ describe one figure one way.
 *
 * The basis sentences are asserted against the basis objects themselves, never against a copy of their text.
 */
class SheetSteelBasisFactoryTest {

    @Test
    fun `the tank's ratio figure is carried but not issued as a quantity`() {
        val result = CalculatorEngine.TankResult(
            type = CalculatorEngine.TankType.RECTANGULAR_GROUND,
            length = 4.0, width = 3.0, height = 2.5,
            wallThickness = 0.25, baseThickness = 0.30,
            wallReinforcement = CalculatorEngine.ReinforcementBar(),
            isSafe = true, concreteVolume = 10.0, steelWeight = 1200.0, cost = 0.0,
            code = DesignCode.ECP
        )
        val summary = tankDrawingSummary(result)
        assertEquals(TankSteelBasis.NOTE, summary.steelBasis)
        assertFalse(summary.steelIsQuantity)
        assertNull(summary.steelLine)
        assertEquals(1200.0, summary.steelWeight, 0.0)
    }

    @Test
    fun `a beam's designed bars are issued with the beam basis sentence`() {
        val result = CalculatorEngine.BeamResult(
            isSafe = true, concreteVolume = 1.2, steelWeight = 180.0, code = DesignCode.ECP
        )
        val summary = beamDrawingSummary(result)
        assertEquals(BeamSteelBasis.NOTE, summary.steelBasis)
        assertTrue(summary.steelIsQuantity)
        assertEquals("STEEL: 180.0 kg", summary.steelLine)
    }
}
