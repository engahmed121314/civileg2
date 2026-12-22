package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.entities.DesignCode
import kotlin.math.ceil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The anchorage of a bent-up bar into the beam end.
 *
 * The module places the bar with its end on the cover line at the beam end, and the code makes the bar run at least
 * (ld + 0.30 d) beyond the section where it carries its greatest stress. On an ordinary beam the two cannot both hold:
 * the length of bar past the mid-depth crossing is a few hundred millimetres against a development length over a metre,
 * and with no support width in the model there is nowhere to put the rest of it. So the bar is refused by name instead
 * of being drawn short.
 */
class BeamBentUpAnchorageTest {

    /** The case: a simply supported 250 x 600 beam, 6.00 m, wu 80 kN/m, 6T25 bottom, T8 stirrups, 45 degree bends. */
    private fun input(ldMm: Double) = BeamBentUpBars.Input(
        code = DesignCode.ECP, fcu = 30.0, fy = 400.0, b = 250.0, h = 600.0, d = 534.0,
        cover = 50.0, stirrupDia = 8.0, barDia = 25.0, bottomBars = 6,
        wu = 80.0, spanM = 6.0,
        diagram = BeamBentUpBars.MomentDiagram(0.0, 240.0, BeamBentUpBars.BentEnds.BOTH),
        developmentLengthMm = ldMm, vuKn = 240.0, vcKn = 71.65, angleDeg = 45.0
    )

    /**
     * ld is computed from the code formula, never typed in: a number a metre short is exactly what hid this defect.
     * For a 25 mm top bar at fcu 30 and fy 400 the engine's own value is 1600 mm.
     */
    private val ldOfTheCase: Double = ceil(
        RcDevelopmentLength.ecpTension(fcuMpa = 30.0, fyMpa = 400.0, dbMm = 25.0, topBarWithMoreThan300mmBelow = true)
            .length / 50.0
    ) * 50.0

    @Test
    fun theEngineDevelopmentLengthIsTheOneTheCheckUses() {
        assertEquals(1600.0, ldOfTheCase, 1e-9)
    }

    @Test
    fun theBarIsNotBentUpWhenTheBeamEndCannotAnchorIt() {
        val r = BeamBentUpBars.design(input(ldOfTheCase))
        assertEquals(BeamBentUpBars.Status.NOT_APPLICABLE, r.status)
        val reason = r.reason ?: ""
        // The requirement and the ld behind it are both on the line, so the reader can check the claim.
        assertTrue(reason, reason.contains("1760"))
        assertTrue(reason, reason.contains("1600"))
        assertTrue(reason, reason.contains("stays straight"))
    }

    /** Negative control for the gate: the same section still places a bar when the anchorage it needs is nothing. */
    @Test
    fun theSameSectionStillBendsTheBarWhenTheAnchorageIsThere() {
        val r = BeamBentUpBars.design(input(0.0))
        assertEquals(BeamBentUpBars.Status.DESIGNED, r.status)
        assertTrue(r.bentBars.isNotEmpty())
    }
}
