package com.civileg.app.domain.calculations

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304 25.7.2.1 (b): the tie centre-to-centre spacing shall not exceed the least of 16 db of the longitudinal bar,
 * 48 db of the tie bar, and the smallest dimension of the member.
 *
 * The engine read 16 db as a floor under a 200 mm minimum and capped the result at 400 mm. Both directions were
 * wrong: 16 db is a ceiling, the 48 db term was missing, and the 400 mm cap could exceed the smallest dimension of
 * the pile it details (a 300 mm pile with 32 mm bars was detailed at 400 mm).
 *
 * These tests pin the clause's own least-of, and pin that the app's 400 mm cap only ever shortens it.
 */
class SBCPileTieSpacingTest {

    private val engine = SBCPileFoundation()

    private fun reinforcement(diameter: Double, axialLoad: Double) = engine.designPileReinforcement(
        PileInput(pileDiameter = diameter, axialLoad = axialLoad, fcu = 30.0, fy = 400.0, capConcreteCover = 75.0),
        axialLoad = axialLoad,
        moment = 50.0
    )

    private fun clauseLeastOf(diameter: Double, longitudinal: Int, tie: Int) =
        minOf(16.0 * longitudinal, 48.0 * tie, diameter).toInt()

    @Test
    fun `a small pile takes the member dimension, where the old line printed 320`() {
        // 300 mm pile, steel demand that selects 20 mm bars: 16 db = 320 mm, the tie's 48 db = 480 mm, and the pile's
        // own dimension 300 mm. The clause gives 300; the old line read 16 db as a floor and printed 320, wider than
        // the member it details.
        val r = reinforcement(diameter = 300.0, axialLoad = 1500.0)
        assertEquals("the design should reach 20 mm bars on this demand", 20, r.longitudinalDiameter)
        assertEquals(300, r.tiesSpacing)
    }

    @Test
    fun `the 200 mm floor no longer lifts the spacing above 16 db`() {
        // 300 mm pile, light demand, 12 mm bars: 16 db = 192 mm. The old floor printed 200 mm.
        val r = reinforcement(diameter = 300.0, axialLoad = 200.0)
        assertEquals("the design should reach 12 mm bars on this demand", 12, r.longitudinalDiameter)
        assertEquals(192, r.tiesSpacing)
    }

    @Test
    fun `every pile is detailed at the clause's least-of`() {
        listOf(300.0 to 200.0, 400.0 to 800.0, 600.0 to 1500.0, 800.0 to 3000.0, 900.0 to 4000.0).forEach { (d, load) ->
            val r = reinforcement(diameter = d, axialLoad = load)
            val least = minOf(16.0 * r.longitudinalDiameter, 48.0 * r.tiesDiameter, d, 400.0).toInt()
            assertEquals("${d.toInt()} mm pile, ${r.longitudinalDiameter} mm bars", least, r.tiesSpacing)
            assertTrue(
                "${d.toInt()} mm pile detailed at ${r.tiesSpacing} mm, wider than the pile itself",
                r.tiesSpacing <= d
            )
            assertTrue("the app's 400 mm cap must still hold: ${r.tiesSpacing}", r.tiesSpacing <= 400)
        }
    }
}
