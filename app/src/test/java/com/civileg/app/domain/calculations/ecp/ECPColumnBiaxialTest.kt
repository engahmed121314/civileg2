package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-4-6, Eq 6-47: a section carrying a moment about both axes is checked on both,
 * (Mux/Mux0)^a + (Muy/Muy0)^a <= 1, with a = alpha_n(Pu/Po).
 *
 * The standalone column page designed the pair as one resultant moment, Mu = sqrt(Mx^2 + My^2), about a single bending
 * depth chosen by whichever component was larger, and returned a verdict from that. It could not see a biaxial failure,
 * and the bending depth it used flipped when |Mx| crossed |My|. These tests pin that the check now runs on that path, at
 * the steel the page selected, and that it only runs when both moments are actually entered.
 */
class ECPColumnBiaxialTest {

    private val engine = ECPColumn(coverMm = 40.0)

    private fun design(momentX: Double, momentY: Double, axialLoad: Double = 600.0) =
        engine.calculateReinforcement(
            fcu = 25.0,
            fy = 400.0,
            width = 300.0,
            depth = 300.0,
            axialLoad = axialLoad,
            momentX = momentX,
            momentY = momentY,
            loadCombination = LoadCombination.DEAD_LIVE,
            circular = false
        )

    @Test
    fun `both moments run the 6-4-6 check and one moment does not`() {
        val both = design(120.0, 90.0)
        assertTrue(both.codeNotes.any { it.contains("Eq 6-47") })
        val oneAxis = design(120.0, 0.0)
        assertFalse(oneAxis.codeNotes.any { it.contains("Eq 6-47") })
    }

    @Test
    fun `the check is reported with its alpha and both uniaxial capacities`() {
        // Two notes carry Eq 6-47 now: the sizing note, which says the steel was chosen on the Load Contour, and the
        // verdict note, which prints alpha, the two uniaxial capacities and the steel it ran at. This test is about the
        // verdict, so it selects the one that carries alpha rather than whichever comes first in the list.
        val note = design(120.0, 90.0).codeNotes.first { it.contains("Eq 6-47") && it.contains("alpha=") }
        assertTrue(note, note.contains("alpha="))
        assertTrue(note, note.contains("Mux0"))
        assertTrue(note, note.contains("Muy0"))
        assertTrue("the steel the check ran at must be printed: $note", note.contains("steel provided"))
    }

    @Test
    fun `a two-way moment the section cannot carry does not read safe`() {
        // 300 x 300 at fcu 25, Pu 600 kN: the axial check passes and the biaxial check is what decides.
        val r = design(200.0, 200.0)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.contains("6-47") })
    }
}
