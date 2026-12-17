package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.ECPBeam
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 4-2-2-1-6(د)(٢): the concrete alone may be relied on for shear only for a buried beam or
 * a hollow slab, and only where the depth does not exceed max(250 mm, 2.5 x the flange thickness, half the web width).
 * A rectangular beam page supplies neither the case nor a flange, so the case is never taken there and the links are
 * the clause's minimum. This test pins the sentence and the steel together, so that the sentence cannot be made true by
 * moving the bars, and the bars cannot be moved to match the sentence.
 *
 * Hand calc, fcu 30, fy 420, gamma_c 1.5, b 300, d 842, h 900:
 * q_cu(uncracked) = 0.16 sqrt(30/1.5) = 0.7155 MPa, capacity = 0.7155 x 300 x 842 / 1000 = 180.7 kN.
 * Vu 160.4 kN is below it, so the minimum governs: mu_min = max(0.4/420, 0.0010) = 0.0010, 0.0010 x 300 x 1000 =
 * 300 mm2/m, above the 5Ø8/m floor of 251.3. Two legs of Ø10 = 157.08 mm2, so 157.08 x 1000 / 300 = 523.6 mm, capped
 * at the 200 mm maximum.
 */
class BeamMinimumStirrupsClaimTest {

    private fun ecp(width: Double, d: Double, vuKn: Double, h: Double) =
        ECPBeam().calculateShearReinforcement(
            fcu = 30.0, fy = 420.0, width = width, effectiveDepth = d,
            designShear = vuKn, axialLoad = 0.0, loadCombination = LoadCombination.DEAD_LIVE,
            totalDepthMm = h
        )

    @Test
    fun belowConcreteCapacity_theLinksAreTheClauseMinimumAndSaidSo() {
        val r = ecp(width = 300.0, d = 842.0, vuKn = 160.4, h = 900.0)
        assertTrue("the demand was expected under the uncracked capacity", r.spacingIsNominal)
        assertEquals(300.0, r.requiredShearReinforcement, 0.5)
        assertEquals(2, r.numLegs)
        assertEquals(10.0, r.stirrupDiameter, 1e-9)
        assertEquals(200.0, r.stirrupSpacing, 1e-9)
    }

    @Test
    fun theNoteNamesTheCaseTheLimitAndTheClauseOfTheMinimum() {
        val note = ecp(width = 300.0, d = 842.0, vuKn = 160.4, h = 900.0)
            .warnings.firstOrNull { it.startsWith("Shear reinforcement is the 4-2-2-1-6(a) minimum") }
        assertTrue("no note saying what the minimum links are", note != null)
        val text = note!!
        assertTrue(text, text.contains("4-2-2-1-6(d)(2)"))
        assertTrue(text, text.contains("max(250 mm, 2.5 x flange thickness, half the web width)"))
        assertTrue("the rectangular limit is max(250, b/2) = 250 mm", text.contains("= 250 mm here"))
        assertTrue("the page does not ask the case", text.contains("does not ask whether the beam is buried"))
    }

    @Test
    fun theClaimIsNotTheOneThatSaidTheConcreteCarriesTheShear() {
        val r = ecp(width = 300.0, d = 842.0, vuKn = 160.4, h = 900.0)
        assertFalse(
            "the old sentence read as if the concrete carried the shear",
            r.warnings.any { it.contains("Shear reinforcement at minimum per code") }
        )
    }

    @Test
    fun aShallowBeamGetsTheSameNoteBecauseTheCaseIsTheReason() {
        // h 200 is inside the 250 mm limit, so the geometry half of the clause is met; the case half is still not
        // supplied, so the note and the minimum links stand unchanged. That is the point of the gate.
        val r = ecp(width = 300.0, d = 150.0, vuKn = 20.0, h = 200.0)
        assertTrue(r.spacingIsNominal)
        assertEquals(300.0, r.requiredShearReinforcement, 0.5)
        val note = r.warnings.firstOrNull { it.startsWith("Shear reinforcement is the 4-2-2-1-6(a) minimum") }
        assertTrue("a beam inside the depth limit still gets the note", note != null)
        assertTrue(note!!, note.contains("inside"))
    }
}
