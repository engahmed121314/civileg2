// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * beta1 by hand, from the two printed rules rather than from what the function returns.
 *
 * ECP 203-2025 4-1-2-1 item 9 fixes the block at 0.8 of the neutral-axis depth for every grade. ACI 318 and
 * SBC 304 give 0.85 up to f'c 28 MPa, 0.05 less for each 7 MPa above that, and 0.65 from 55 MPa; this app
 * enters the cube strength, so f'c = 0.8 fcu.
 */
class ConcreteBlockFactorTest {

    @Test
    fun `ECP takes 0_8 at every grade it accepts`() {
        for (fcu in listOf(15.0, 25.0, 30.0, 40.0, 60.0, 80.0)) {
            assertEquals("ECP beta1 at fcu $fcu", 0.8, ConcreteBlockFactor.beta1(fcu, DesignCode.ECP), 1e-12)
        }
    }

    @Test
    fun `ACI and SBC follow the f'c 0_85 to 0_65 rule`() {
        for (code in listOf(DesignCode.ACI, DesignCode.SBC)) {
            // fcu 30 -> f'c 24.0, below 28: 0.85
            assertEquals("$code at f'c 24", 0.85, ConcreteBlockFactor.beta1(30.0, code), 1e-12)
            // fcu 35 -> f'c 28.0, the flat top ends here: still 0.85
            assertEquals("$code at f'c 28", 0.85, ConcreteBlockFactor.beta1(35.0, code), 1e-12)
            // fcu 40 -> f'c 32.0: 0.85 - 0.05 x (32 - 28) / 7 = 0.85 - 0.0285714 = 0.8214286
            assertEquals("$code at f'c 32", 0.8214286, ConcreteBlockFactor.beta1(40.0, code), 1e-6)
            // fcu 50 -> f'c 40.0: 0.85 - 0.05 x (40 - 28) / 7 = 0.85 - 0.0857143 = 0.7642857
            assertEquals("$code at f'c 40", 0.7642857, ConcreteBlockFactor.beta1(50.0, code), 1e-6)
            // fcu 68.75 -> f'c 55.0, the bottom of the ramp: 0.65
            assertEquals("$code at f'c 55", 0.65, ConcreteBlockFactor.beta1(68.75, code), 1e-6)
            // fcu 80 -> f'c 64.0, past the ramp: 0.65
            assertEquals("$code at f'c 64", 0.65, ConcreteBlockFactor.beta1(80.0, code), 1e-12)
        }
    }
}
