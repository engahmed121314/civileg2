package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.BeamDesign
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 18.6.4.4(b) asks for six times the diameter of the smallest primary flexural bar. The BeamDesign
 * interface does not carry that diameter, so a caller through the interface reaches the shear design
 * with the default 0. That path used to drop the term without saying so; it now says so on the note.
 */
class SBCBeamHoop6dbZeroTest {

    private val width = 300.0
    private val effectiveDepth = 540.0
    private val designShear = 200.0
    private val note = "6db term was not applied"

    /** The call a caller through the interface makes: no flexural bar diameter reaches the design. */
    @Test
    fun `a caller through the interface is told the 6db term was not applied`() {
        val engine: BeamDesign = SBCBeam()
        val res = engine.calculateShearReinforcement(
            30.0, 420.0, width, effectiveDepth, designShear, 0.0, LoadCombination.DEAD_LIVE_EARTHQUAKE
        )
        assertTrue(res.codeNotes.any { it.contains(note) })
        // Without the 6db term the limit is the least of d/4 = 135 and the app's 100 mm cap.
        assertTrue(res.stirrupSpacing <= 100.0 + 1e-9)
    }

    /** The SBC overload with the diameter supplied keeps the term, so no such note appears. */
    @Test
    fun `a caller that supplies the bar diameter gets the 6db term and no such note`() {
        val res = SBCBeam().calculateShearReinforcement(
            30.0, 420.0, width, effectiveDepth, designShear, 0.0, LoadCombination.DEAD_LIVE_EARTHQUAKE,
            grossAreaMm2 = width * 600.0, smallestFlexuralBarDiaMm = 16.0
        )
        assertFalse(res.codeNotes.any { it.contains(note) })
        // 6 x 16 = 96 mm, below both d/4 = 135 and the 100 mm cap, so the term can only tighten.
        assertTrue(res.stirrupSpacing <= 96.0 + 1e-9)
    }
}
