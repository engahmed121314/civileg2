// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.ShearNotComputedReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 9.9.2.1: "Deep beam dimensions shall be selected such that:
 * Vu <= φ0.83√f'c bw d".
 *
 * Hand: fc' = 0.8 x 30 = 24 MPa, √24 = 4.898979, 0.83 x that = 4.066153, x 300 mm x 828 mm = 1010.03 kN, and
 * φ = 0.75 gives 757.52 kN. d = 900 - 50 cover - 10 stirrup - 12 half bar = 828 mm.
 *
 * The shear design itself produces no strength: chapter 9 gives no deep-beam Vc, 9.9.1.2 requires nonlinear strain
 * distribution and 9.9.1.3 deems a strut-and-tie model per Chapter 23 to satisfy it, which this page does not
 * implement. So the result says not run rather than printing a capacity.
 */
class SBCDeepBeamShearTest {

    private val engine = SBCAdvancedBeam()

    @Test
    fun theCeilingIsPhi083RootFcBwD() {
        assertEquals(757.5, engine.deepBeamShearCeilingKn(24.0, 300.0, 828.0), 0.1)
    }

    @Test
    fun aBeamBelowTheCeilingIsDesignedAndItsShearIsNotRun() {
        // Vu = (10 + 5) x 1.55 x 1.5 / 2 = 17.4 kN against the 757.5 kN ceiling.
        val r = engine.designDeepBeam(1.5, 300.0, 900.0, 30.0, 420.0, 10.0, 5.0, LoadCombination.DEAD_LIVE)
        assertEquals(0.0, r.shearResult.concreteShearCapacity, 0.0)
        assertEquals(ShearNotComputedReason.DEEP_BEAM_STRUT_AND_TIE, r.shearResult.notComputed)
        val notes = r.shearResult.codeNotes.joinToString("\n")
        assertTrue(notes, notes.contains("9.9.1.2"))
        assertTrue(notes, notes.contains("9.9.1.3"))
        assertTrue(notes, notes.contains("Chapter 23"))
    }

    @Test
    fun aBeamOverTheCeilingIsRefused() {
        // Vu = (2600 + 840) x 1.55 x 0.3 / 2 = 799.8 kN against the 757.5 kN ceiling, on a 300 mm span so the
        // moment stays small and the refusal is the one this test is about.
        val message = try {
            engine.designDeepBeam(0.3, 300.0, 900.0, 30.0, 420.0, 2600.0, 840.0, LoadCombination.DEAD_LIVE)
            null
        } catch (e: IllegalArgumentException) {
            e.message
        }
        assertNotNull("the section must be refused, not designed", message)
        assertTrue(message!!, message.contains("9.9.2.1"))
        assertTrue(message, message.contains("inadequate"))
    }
}
