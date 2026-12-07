package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 18.6.4.4: inside a confinement zone the first hoop sits within 50 mm of the support face
 * and the spacing shall not exceed the least of (a) d/4, (b) six times the diameter of the smallest primary
 * flexural bar, and (c) 150 mm, of which the app uses 100 mm.
 *
 * The bar diameter is optional in the engine's signature, because the BeamDesign interface has nowhere to
 * carry it. So the case where it is missing is pinned here: the cap has to widen to the terms that are
 * known, and it has to say that the 6db term was not applied.
 */
class SBCBeamHoopLimitTest {

    private fun shear(barDiaMm: Double) = SBCBeam().calculateShearReinforcement(
        fcu = 30.0, fy = 420.0, width = 300.0, effectiveDepth = 450.0,
        designShear = 40.0, axialLoad = 0.0,
        loadCombination = LoadCombination.DEAD_LIVE_EARTHQUAKE,
        grossAreaMm2 = 300.0 * 550.0, smallestFlexuralBarDiaMm = barDiaMm
    )

    @Test
    fun `a supplied bar diameter brings the 6db term into the hoop cap`() {
        // d/4 = 112.5, 6db = 96 for a 16 mm bar, app cap 100 mm: 6db governs at 96 mm.
        assertEquals(96.0, shear(16.0).stirrupSpacing, 0.5)
    }

    @Test
    fun `without a bar diameter the cap is the least of d over 4 and the app cap, and says so`() {
        // least of d/4 = 112.5 and the app's 100 mm is 100 mm; the 6db term is absent rather than guessed.
        val r = shear(0.0)
        assertEquals(100.0, r.stirrupSpacing, 0.5)
        assertTrue("the missing 6db term must be stated: ${r.warnings}", r.warnings.any { it.contains("6db") })
    }

    @Test
    fun `a supplied bar diameter does not raise the missing term warning`() {
        assertFalse(shear(16.0).warnings.any { it.contains("6db") })
    }
}
