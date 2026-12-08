package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.ecp.ECPAdvancedBeam
import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The live ECP rectangular beam computes its crack width on the section's own lever arm and bar spacing.
 *
 * The check used to fall back to 50 x the bar diameter for the effective depth - 800 mm for D16 and 1000 mm for D20
 * whatever the section - and to a 75 mm bar spacing no section chose, so the width it printed was low, which is the
 * direction that hides a failure. The engine now passes the depth it designed with and the spacing its bars have.
 *
 * Every expected number below is worked out in the test from the print's formula, wk = 3.3 (fs/Es) acr, using the
 * section geometry and the moment the result's own diagram carries. Nothing is read back from the engine's width.
 */
class ECPBeamCrackLeverArmTest {

    /** ECPAdvancedBeam's cover plus stirrup, the same 50 mm the design subtracts from the total depth. */
    private val cover = 50.0
    private val widthMm = 300.0
    private val depthMm = 700.0

    private fun design() = ECPAdvancedBeam().designBeam(
        BeamType.SimplySupported(6.0), BeamSectionType.RECTANGULAR,
        fcu = 30.0, fy = 420.0, deadLoad = 30.0, liveLoad = 20.0,
        width = widthMm, depth = depthMm,
        inventory = null, loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test
    fun theWidthIsComputedOnTheSectionsDepthAndBarSpacing() {
        val r = design()
        val crack = r.crackWidthCheck
        assertNotNull("the check must produce a result on a section with steel and moment", crack)
        val reported = crack!!.calculatedWidth
        assertNotNull("the check must produce a width here, not a reason", reported)

        val bars = r.flexureResult
        val layout = BeamRowFit.layout(
            BeamBarLayout.Code.ECP, widthMm, bars.barDiameter.toInt(), bars.numberOfBars, cover
        )
        assertTrue("premise: the bars must fit and share the first row", layout.ok && layout.rows[0] > 1)

        val spacing = (widthMm - 2.0 * cover) / (layout.rows[0] - 1)
        val d = depthMm - cover - BeamRowFit.shiftMm(layout)
        val moment = r.momentDiagram.maxOf { abs(it.second) }
        val fs = moment * 1e6 / (bars.astProvided * 0.85 * d)
        val expected = 3.3 * (fs / 200000.0) * (40.0 + spacing / 2.0)

        assertEquals(
            "wk must be 3.3 (fs/Es) acr with the section's own d = $d mm and spacing = $spacing mm",
            expected, reported!!, expected * 0.005
        )
    }

    @Test
    fun theWidthIsNotTheOneFiftyTimesTheBarDiameterWouldGive() {
        val r = design()
        val bars = r.flexureResult
        val reported = r.crackWidthCheck!!.calculatedWidth!!
        val moment = r.momentDiagram.maxOf { abs(it.second) }

        // What the old fallbacks produced: a lever arm of 50 x db and acr = 40 + 75 mm.
        val dFabricated = 50.0 * bars.barDiameter
        val fsFabricated = moment * 1e6 / (bars.astProvided * 0.85 * dFabricated)
        val fabricated = 3.3 * (fsFabricated / 200000.0) * (40.0 + 75.0)

        assertTrue(
            "the reported width $reported mm must not be the fabricated one $fabricated mm",
            abs(reported - fabricated) > fabricated * 0.01
        )
    }
}
