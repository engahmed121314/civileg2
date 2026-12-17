package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.beam.ConcreteOnlyShearCase
import com.civileg.app.domain.calculations.ecp.ECPBeam
import com.civileg.app.domain.calculations.utils.BeamSteelTakeoff
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 4-2-2-1-6(د): the elements it names SHALL be designed on the basis that shear is resisted by the
 * concrete alone, per Eq (4-29). For a beam that case is a buried beam or a hollow slab whose height does not exceed
 * max(250 mm, 2.5 x the flange thickness, half the web width), and nothing in the geometry says which member a beam is,
 * so the page asks and the answer travels to the engine.
 *
 * Hand calc, fcu 30, gamma_c 1.5, b 300: q_cu(uncracked) = 0.16 sqrt(30/1.5) = 0.7155 MPa.
 * Shallow case, h 200, d 150, Vu 20 kN: capacity 0.7155 x 300 x 150 / 1000 = 32.2 kN, so the concrete carries it, and
 * the limit is max(250, 0, 300/2) = 250 mm, which 200 mm is inside: the case is taken and no link is required.
 * Deep case, h 900, d 842, Vu 160.4 kN: capacity 180.7 kN, and 900 mm is over the 250 mm limit, so the case cannot be
 * taken and the minimum links stand at max(0.4/420, 0.0010) x 300 x 1000 = 300 mm2/m.
 */
class BeamConcreteOnlyShearCaseTest {

    private fun ecp(h: Double, d: Double, vuKn: Double, case: ConcreteOnlyShearCase) =
        ECPBeam().calculateShearReinforcement(
            fcu = 30.0, fy = 420.0, width = 300.0, effectiveDepth = d,
            designShear = vuKn, axialLoad = 0.0, loadCombination = LoadCombination.DEAD_LIVE,
            totalDepthMm = h, concreteOnlyCase = case
        )

    @Test
    fun aBuriedBeamInsideTheLimitCarriesTheShearOnConcreteAlone() {
        val r = ecp(h = 200.0, d = 150.0, vuKn = 20.0, case = ConcreteOnlyShearCase.BURIED_BEAM)
        assertTrue("the case should be taken", r.stirrupsNotRequired)
        assertEquals(0.0, r.requiredShearReinforcement, 0.0)
        assertEquals(0.0, r.providedShearReinforcement, 0.0)
        assertEquals(0.0, r.stirrupDiameter, 0.0)
        assertEquals(0.0, r.stirrupSpacing, 0.0)
        assertEquals(0, r.numLegs)
        assertFalse("nothing is nominal: there is no spacing at all", r.spacingIsNominal)
        assertTrue("the section is still safe", r.isSafe)
        val note = r.warnings.first { it.startsWith("Shear is carried by the concrete alone") }
        assertTrue(note, note.contains("4-2-2-1-6(d)(2)"))
        assertTrue(note, note.contains("Eq 4-29"))
        assertTrue("the note names which member the page was told", note.contains("buried beam"))
        assertTrue(note, note.contains("= 250 mm limit"))
    }

    @Test
    fun theNoteNamesWhicheverMemberWasEntered() {
        val note = ecp(h = 200.0, d = 150.0, vuKn = 20.0, case = ConcreteOnlyShearCase.HOLLOW_SLAB)
            .warnings.first { it.startsWith("Shear is carried by the concrete alone") }
        assertTrue(note, note.contains("hollow slab"))
    }

    @Test
    fun aBuriedBeamOverTheLimitKeepsTheMinimumLinksAndSaysWhy() {
        val r = ecp(h = 900.0, d = 842.0, vuKn = 160.4, case = ConcreteOnlyShearCase.BURIED_BEAM)
        assertFalse(r.stirrupsNotRequired)
        assertEquals(300.0, r.requiredShearReinforcement, 0.5)
        val note = r.warnings.first { it.startsWith("Shear reinforcement is the 4-2-2-1-6(a) minimum: the page was told") }
        assertTrue(note, note.contains("buried beam"))
        assertTrue(note, note.contains("= 250 mm"))
        assertTrue(note, note.contains("900 mm deep"))
    }

    @Test
    fun anUnansweredCaseKeepsTheNotAskedSentence() {
        val r = ecp(h = 900.0, d = 842.0, vuKn = 160.4, case = ConcreteOnlyShearCase.NOT_ENTERED)
        assertFalse(r.stirrupsNotRequired)
        assertEquals(300.0, r.requiredShearReinforcement, 0.5)
        assertTrue(
            r.warnings.any { it.startsWith("Shear reinforcement is the 4-2-2-1-6(a) minimum, not a concrete-only design") }
        )
    }

    @Test
    fun theTakeoffCarriesNoStirrupMarkWhenTheClauseRequiresNone() {
        // Same beam, once with stirrups and once on the concrete-only case. The takeoff refuses a zero stirrup diameter
        // by design, so the second call has to say there is no stirrup rather than pass a zero.
        val withStirrups = BeamSteelTakeoff.of(
            spanMm = 6000.0, widthMm = 300.0, depthMm = 600.0, coverMm = 40.0,
            bottomDiaMm = 16.0, bottomCount = 4, stirrupDiaMm = 10.0, stirrupLegs = 2, supportSpacingMm = 200.0
        )
        assertTrue("the control has a stirrup mark", withStirrups.kg("3") > 0.0)
        val noStirrups = BeamSteelTakeoff.of(
            spanMm = 6000.0, widthMm = 300.0, depthMm = 600.0, coverMm = 40.0,
            bottomDiaMm = 16.0, bottomCount = 4, stirrupDiaMm = 0.0, stirrupLegs = 0, supportSpacingMm = 0.0,
            noStirrups = true
        )
        assertNull(noStirrups.line("3"))
        assertNull(noStirrups.line("4"))
        assertEquals(0.0, noStirrups.kg("3"), 0.0)
        assertTrue("the bars are still weighed", noStirrups.kg("1") > 0.0)
    }
}
