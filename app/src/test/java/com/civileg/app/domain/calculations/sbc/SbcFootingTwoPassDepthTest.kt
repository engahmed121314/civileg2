package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.FootingCover
import com.civileg.app.domain.calculations.base.FootingDesignResult
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The SBC twin of ACIFootingTwoPassDepthTest. The SBC isolated footing carried the same stand-in - half a Dia 20 bar,
 * with a note afterwards saying the capacities had been checked on a bar the design might not place - and is cut the
 * same way: the d-dependent part runs twice and the second pass, on half the bar the first pass picked, is the result.
 * These hold the two properties that makes true.
 */
class SbcFootingTwoPassDepthTest {

    // ── The combined path, same two properties ──
    // The combined footing carries three rows of bars - the bottom mat, the top mat and the transverse strips under
    // each column - and the depth follows the deepest of them. maxOf over those three is the rule only while those
    // three are the only places this path places a bar; a fourth row makes it the wrong rule and it grows with the row.
    private fun combined(axial: Double) = SBCFooting().designCombinedFooting(
        30.0, 400.0, axial, 1000.0, 3000.0, 200.0, 600.0, LoadCombination.DEAD_ONLY,
        400.0, 400.0, 400.0, 400.0, axial / 1.4, 1000.0 / 1.4
    )

    private fun deepestBarOf(r: FootingDesignResult) = maxOf(
        r.reinforcement.barDiameter,
        r.topReinforcement?.barDiameter ?: 0.0,
        r.transverseReinforcement.maxOf { it.barDiameter }
    )

    private val depth = 800.0
    private val column = 400.0
    private val cover = FootingCover.SBC_DEFAULT_MM
    private val fcu = 30.0
    private val fy = 420.0
    private val sbc = 300.0

    private fun design(axial: Double): FootingDesignResult = SBCFooting().designIsolatedFooting(
        fcu = fcu, fy = fy, columnWidth = column, columnDepth = column, axialLoad = axial,
        momentX = 0.0, momentY = 0.0, soilBearingCapacity = sbc, footingDepth = depth,
        loadCombination = LoadCombination.DEAD_LIVE, serviceAxialLoad = axial / 1.4
    )

    private val sweep = listOf(150.0, 300.0, 500.0, 700.0, 900.0, 1200.0, 1600.0, 2000.0, 2500.0, 3000.0)

    @Test
    fun `d is h less the cover and half the bar the design places`() {
        for (axial in sweep) {
            val r = design(axial)
            val d = r.effectiveDepthMm
            assertNotNull("the engine states its effective depth at ${axial.toInt()} kN", d)
            assertEquals(
                "d follows the placed bar (Dia ${r.reinforcement.barDiameter}) at ${axial.toInt()} kN",
                depth - cover - r.reinforcement.barDiameter / 2.0, d!!, 1e-6
            )
        }
    }

    @Test
    fun `the depth is the bar placed, not the stand-in`() {
        // Same finding as the ACI twin: on an ordinary pad the minimum steel governs, so the engine picks one bar
        // whatever the load and a test that waits for two bar sizes waits forever. The correction is still on every
        // footing - the stand-in assumed half a Dia 20 bar and the bar placed is smaller, so d was short by the
        // difference - and that is what this asserts.
        var corrected = 0
        for (axial in sweep) {
            val r = design(axial)
            val d = r.effectiveDepthMm!!
            val placed = r.reinforcement.barDiameter
            val standIn = depth - cover - 10.0
            assertEquals("d is the placed bar's depth", depth - cover - placed / 2.0, d, 1e-6)
            if (placed != 20.0) {
                corrected++
                assertEquals("and d moves off the stand-in by half the bar difference", (20.0 - placed) / 2.0, d - standIn, 1e-9)
            }
        }
        assertTrue("the sweep has to meet a bar that is not Dia 20", corrected > 0)
    }

    @Test
    fun `combined d is h less the cover and half the deepest bar it places`() {
        for (axial in sweep) {
            val r = combined(axial)
            val d = r.effectiveDepthMm
            assertNotNull("the combined path states its effective depth at ${axial.toInt()} kN", d)
            assertEquals(
                "d follows the deepest placed bar at ${axial.toInt()} kN",
                600.0 - FootingCover.SBC_DEFAULT_MM - deepestBarOf(r) / 2.0, d!!, 1e-6
            )
        }
    }

    @Test
    fun `combined d is the bar placed, not the stand-in`() {
        var corrected = 0
        for (axial in sweep) {
            val r = combined(axial)
            val placed = deepestBarOf(r)
            val standIn = 600.0 - FootingCover.SBC_DEFAULT_MM - 10.0
            if (placed != 20.0) {
                corrected++
                assertEquals(
                    "d moves off the stand-in by half the bar difference at ${axial.toInt()} kN",
                    (20.0 - placed) / 2.0, r.effectiveDepthMm!! - standIn, 1e-9
                )
            }
        }
        assertTrue("the sweep has to meet a bar that is not Dia 20", corrected > 0)
    }
}
