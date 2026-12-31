package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.calculations.beam.BeamBentUpBars
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.DxfExporter
import com.civileg.app.utils.ElementDxfDrawings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sheet on a beam that HAS bought a bent-up bar: what the elevation draws and what the schedule under it carries,
 * asserted on one DESIGNED result.
 *
 * Every beam fixture in the artifact suite sits below the gate that buys a crank - CalculatorEngine refuses the bar when
 * the stirrups alone carry Vu - so the drawing half of the bent-up feature had never been exercised by any test or any
 * page. This one feeds the sheet the engine's own DESIGNED result, so the drawing, the marks and the schedule are
 * checked without a beam loaded past what anyone would design.
 *
 * The input is the case BeamBentUpBarsTest pins: b 250, h 600, d 540, cover 40, stirrup 8, four O20, fcu 25, fy 360,
 * wu 40 kN/m over 6 m, fixed-fixed, Vu 200 kN against Vc 0 - DESIGNED at both ends with the mid-depth crossings at 540
 * and 903 mm. Rise = 600 - 2 (40 + 8) - 20 = 484 mm, run at 45 degrees = 484 mm, half run 242 mm, so the first bar leaves
 * the bottom layer 540 + 242 = 782 mm from the support axis and reaches the top bar 540 - 242 = 298 mm from it.
 */
class BeamBentUpOnTheSheetTest {

    private fun bentFixedFixed(): BeamBentUpBars.Result = BeamBentUpBars.design(
        BeamBentUpBars.Input(
            code = DesignCode.ECP, fcu = 25.0, fy = 360.0, b = 250.0, h = 600.0, d = 540.0,
            cover = 40.0, stirrupDia = 8.0, barDia = 20.0, bottomBars = 4, wu = 40.0, spanM = 6.0,
            diagram = BeamBentUpBars.MomentDiagram.of(BeamBentUpBars.SupportCase.FIXED_FIXED, 40.0, 6.0),
            developmentLengthMm = 800.0, vuKn = 200.0, vcKn = 0.0
        )
    )

    /** The same call the view model makes, with the bent-up result as the only difference between the two sheets. */
    private fun sheet(bent: BeamBentUpBars.Result?) = ElementDxfDrawings.beamSheet(
        title = "BEAM FIXED-FIXED",
        widthMm = 250.0,
        depthMm = 600.0,
        spanMm = 6000.0,
        coverMm = 40.0,
        bottomDiaMm = 20.0,
        bottomCount = 4,
        topDiaMm = 20.0,
        topCount = 2,
        stirrupDiaMm = 8.0,
        supportSpacingMm = 150.0,
        midSpacingMm = 200.0,
        supportZoneMm = 1000.0,
        fyMpa = 360.0,
        fcuMpa = 25.0,
        code = "ECP",
        bentUp = bent
    )

    private fun count(dxf: String, entity: String): Int =
        Regex("\n0\n$entity\n").findAll(dxf).count()

    @Test
    fun theBarLeavesTheBottomFartherOutThanItReachesTheTop() {
        // The two ends in the terms the drawing reads them: the bar is at the top over the support and descends away
        // from it. Reversing these two is what makes a cranked bar draw as a hairpin.
        val first = bentFixedFixed().bentBars.first()
        assertEquals(540.0, first.midDepthMm, 1e-9)
        assertEquals("leaves the bottom layer", 782.0, first.startMm, 1e-9)
        assertEquals("reaches the top bar level", 298.0, first.endMm, 1e-9)
        assertTrue("the top end is the near one", first.endMm < first.midDepthMm && first.midDepthMm < first.startMm)
    }

    @Test
    fun theElevationDrawsTheBarAndTheScheduleCarriesItUnderOneMark() {
        val bent = bentFixedFixed()
        assertEquals(BeamBentUpBars.Status.DESIGNED, bent.status)
        assertEquals(2, bent.bentBars.size)
        val withBar = DxfExporter().renderToString(sheet(bent))
        val withoutBar = DxfExporter().renderToString(sheet(null))

        // 1. The mark the sheet names is the mark the take-off gives the cranked bars. Mark 4 belongs to the internal
        // legs of a multi-leg stirrup (BeamSteelTakeoff.kt:163) and mark 5 to the bars that leave the bottom layer (:169).
        assertTrue("the sheet names the cranked bar mark 5: $withBar", withBar.contains("MARK 5 - BENT-UP"))
        assertTrue("and the legend says where it is scheduled", withBar.contains("SCHEDULED AS MARK 5"))
        assertFalse("no mark 4 may be left naming a bent-up bar", withBar.contains("MARK 4"))

        // 2. The elevation draws it: one polyline per bent bar, and the sheet with no bar draws none of them.
        assertEquals(
            "one crank polyline per bent bar",
            count(withoutBar, "LWPOLYLINE") + bent.bentBars.size,
            count(withBar, "LWPOLYLINE")
        )

        // 3. The schedule weighs the bar once, in the right mark. Hand working: barLen = 6000 - 2 x 40 = 5920 mm, and the
        //    drawn developed length is 2 x 258 (top legs) + 2 x sqrt(484^2 + 484^2) (inclines) + 4436 (bottom run)
        //    = 6321.0 mm. Mark 1 is the two bars that stay: 4 bottom bars less the 2 that left.
        assertTrue("mark 1 keeps only the bars that stay: $withBar", withBar.contains("2%%c20  L=5920"))
        // 6320.96 mm exactly, and fmt() prints an integer whenever the value is within 0.05 of one, so the sheet reads
        // L=6321. The label is the whole row - count, diameter, cut - so it cannot match mark 1's 2%%c20  L=5920.
        assertTrue("mark 5 carries the cranked bar at its developed length: $withBar", withBar.contains("L=6321"))
        assertTrue("with no bar bought, all four stay in the bottom layer: $withoutBar", withoutBar.contains("4%%c20  L=5920"))
        // The elevation says the same thing at the bottom bar: two of the four left the layer, so two run full length.
        assertTrue("the elevation counts the bars that stay: $withBar", withBar.contains("1 2T20  L=5920"))
    }
}
