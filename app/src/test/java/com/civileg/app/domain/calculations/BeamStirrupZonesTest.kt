package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The stirrup zones the takeoff, the card and the schedule all read.
 *
 * The boundary is produced by asking the engine's own designShear where the requirement relaxes, so these tests check
 * two things that are about the wiring rather than the arithmetic: that the same beam gives the same numbers twice,
 * because the boundary reaches a weight, and that the middle spacing is the governing one rather than the cap on a
 * beam where the minimum steel is tighter.
 *
 * Hand check of which rule governs the midspan spacing, at fy 420 and the minimum ratio 0.0010 for high-grade links
 * (the minimum-stirrup-steel clause): the minimum asks Av / (0.0010 x b) mm of spacing. The leg-count rule gives
 * legs = max(4, ceil(b/250) + 1) above b 400 and two legs below it, so Av grows with the width at about one leg per
 * 250 mm and the minimum asks more than 314 mm at every width in the wide range, while two O10 legs below b 400 reach
 * 200 mm only at b 785, which is outside that range. The maximum-spacing clause therefore governs the midspan
 * spacing on every beam this engine designs, and the minimum never binds.
 *
 * The three-zone case is a cantilever loaded until the face needs closer links than the cap, because a cantilever's
 * bent-up bars do not apply (BeamBentUpBars refuses a cantilever's ends), so nothing relaxes the spacing into a single
 * one before the zones are computed. Where the bent-up bars do relax the adopted spacing, the engine keeps that one
 * spacing over the span and the result is a single zone.
 */
class BeamStirrupZonesTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun beam(
        width: Double,
        height: Double = 600.0,
        span: Double = 6.0,
        deadLoad: Double = 20.0,
        liveLoad: Double = 15.0,
        supportType: CalculatorEngine.SupportType = CalculatorEngine.SupportType.HINGED_HINGED
    ) = engine.designBeam(
        width = width, height = height, span = span, fcu = 30.0, fy = 420.0,
        deadLoad = deadLoad, liveLoad = liveLoad, preferredDiameter = 16, code = DesignCode.ECP,
        supportType = supportType
    )

    /**
     * The case that gets three zones: a cantilever whose face shear needs closer links than the 200 mm cap. At 250x600
     * over 3 m with 40/25 the shear at the fixed end is 288 kN, the spacing the face needs there is 144 mm, and the cap
     * takes over about 632 mm out. On an ordinary simply supported beam the cap governs at every section (at 250x600
     * over 6 m with 20/15 the face asks 207 mm, wider than the cap), so the cap governs everywhere and one zone is the
     * right answer, not three.
     */
    private fun cantileverWithATightFace() = beam(
        250.0, span = 3.0, deadLoad = 40.0, liveLoad = 25.0,
        supportType = CalculatorEngine.SupportType.CANTILEVER
    )

    @Test
    fun `the same beam twice gives the same zones and the same weight`() {
        val a = cantileverWithATightFace()
        val b = cantileverWithATightFace()
        assertEquals(a.stirrups.zones, b.stirrups.zones)
        assertEquals(a.steelWeight, b.steelWeight, 0.0)
        assertEquals(a.stirrups.condensationZoneLength, b.stirrups.condensationZoneLength, 0.0)
    }

    @Test
    fun `the zone length is a whole number of millimetres`() {
        val r = cantileverWithATightFace()
        assertEquals(r.stirrups.condensationZoneLength, Math.rint(r.stirrups.condensationZoneLength), 0.0)
    }

    @Test
    fun `a beam whose shear needs a tighter spacing at the face gets three zones`() {
        val r = cantileverWithATightFace()
        assertTrue("the face spacing must be tighter than the middle on this case",
            r.stirrups.spacingAtSupport < r.stirrups.spacingAtMidspan)
        assertEquals(3, r.stirrups.zones.size)
        assertEquals(0.0, r.stirrups.zones.first().startLocation, 0.0)
        assertEquals(r.stirrups.spacingAtSupport, r.stirrups.zones.first().spacing, 0.0)
        assertEquals(r.stirrups.spacingAtMidspan, r.stirrups.zones[1].spacing, 0.0)
        // The zone the takeoff prices is the zone the card shows.
        assertEquals(r.stirrups.condensationZoneLength, r.stirrups.zones.first().endLocation, 0.0)
    }

    @Test
    fun `the midspan spacing is the maximum spacing of the clause, at a width where the leg count has stepped`() {
        // The minimum stirrup steel cannot bind under this engine's leg rule, and the assumption is stated where it
        // lives: ECPBeam.kt:286 gives legs = max(4, ceil(b/250) + 1) above b 400, so Av grows with the width at about
        // one leg per 250 mm and the minimum-steel spacing stays above 314 mm at every width, while below b 400 two
        // O10 legs reach 200 mm only at b 785, outside that range. Whoever changes the leg rule moves the crossover
        // back in, and this test is where it shows.
        val r = beam(1000.0)
        assertEquals(5, r.stirrups.numLegs)
        assertEquals(200.0, r.stirrups.spacingAtMidspan, 1e-9)
        // Computed from the legs and diameter the result actually carries, so the assertion moves when the leg rule
        // moves: a fixed 4-leg area here would pass whatever the engine returned.
        val avMm2 = r.stirrups.numLegs * Math.PI / 4.0 * r.stirrups.diameter.toDouble() * r.stirrups.diameter.toDouble()
        val minimumSpacingMm = avMm2 / (0.0010 * 1000.0)
        assertTrue("the minimum stirrup steel allows $minimumSpacingMm mm here, far above the " +
            "${r.stirrups.spacingAtMidspan} mm the engine returned",
            minimumSpacingMm > r.stirrups.spacingAtMidspan)
    }
}
