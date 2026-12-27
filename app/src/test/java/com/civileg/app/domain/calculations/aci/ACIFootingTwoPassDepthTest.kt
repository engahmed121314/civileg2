package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.base.FootingCover
import com.civileg.app.domain.calculations.base.FootingDirection
import com.civileg.app.domain.calculations.base.FootingDesignResult
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The effective depth of a footing is h less the cover and half a bar, and the bar is not known until the steel is
 * designed from the moments. The engine used to take half a Dia 20 bar for every footing and check the shear and
 * punching capacities on it, then print a note saying the checks had been run on a bar the design might not place.
 *
 * It now runs the d-dependent part twice: once at a stand-in half-bar to find the bar, once at that bar's half, and
 * the second pass is the result. These tests hold the two properties that makes true - d is the bar that is placed,
 * and the steel reported is the steel that d gives - and show that d and the capacity move with the bar.
 */
class ACIFootingTwoPassDepthTest {

    private val depth = 800.0
    private val column = 400.0
    private val cover = FootingCover.ACI_DEFAULT_MM
    private val fcu = 30.0
    private val fy = 420.0
    private val sbc = 300.0

    private fun design(axial: Double): FootingDesignResult = ACIFooting().designIsolatedFooting(
        fcu = fcu, fy = fy, columnWidth = column, columnDepth = column, axialLoad = axial,
        momentX = 0.0, momentY = 0.0, soilBearingCapacity = sbc, footingDepth = depth,
        loadCombination = LoadCombination.DEAD_LIVE, serviceAxialLoad = axial / 1.4
    )

    /** Loads chosen to walk the bar selection from the smallest diameter it offers to the largest. */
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
    fun `d and the capacity move with the bar`() {
        val results = sweep.map { design(it) }
        val byDia = results.groupBy { it.reinforcement.barDiameter }.toSortedMap()
        assertTrue(
            "the sweep has to reach more than one bar size or it proves nothing: ${byDia.keys}",
            byDia.size >= 2
        )
        val small = byDia.values.first().first()
        val large = byDia.values.last().first()
        val smallDia = small.reinforcement.barDiameter
        val largeDia = large.reinforcement.barDiameter
        assertTrue("the sweep reached a larger bar: $smallDia then $largeDia", largeDia > smallDia)

        // Half a bar each way: the depth difference is exactly half the diameter difference, whatever the sizes are.
        assertEquals(
            "d moves by half the bar difference",
            (largeDia - smallDia) / 2.0,
            small.effectiveDepthMm!! - large.effectiveDepthMm!!, 1e-9
        )
        // The case this was built for: Dia 12 against Dia 25 is 6.5 mm of depth.
        if (smallDia == 12.0 && largeDia == 25.0) {
            assertEquals("Dia 12 against Dia 25 is 6.5 mm of d", 6.5, small.effectiveDepthMm!! - large.effectiveDepthMm!!, 1e-9)
        }

        // A capacity computed on the depth has to move with it: the deeper section carries more.
        val smallCapacity = small.punchingShearCheck.shearCapacity
        val largeCapacity = large.punchingShearCheck.shearCapacity
        assertTrue(
            "punching capacity has to follow d: d ${small.effectiveDepthMm} gives $smallCapacity kN, " +
                "d ${large.effectiveDepthMm} gives $largeCapacity kN",
            smallCapacity > largeCapacity
        )
    }

    @Test
    fun `the reported steel is the steel its own depth gives`() {
        for (axial in listOf(700.0, 1200.0, 2000.0)) {
            val r = design(axial)
            val d = r.effectiveDepthMm!!
            val qFactored = axial / (r.requiredWidth * r.requiredLength / 1e6)
            val cantX = (r.requiredWidth - column) / 2.0 / 1000.0
            val muX = qFactored * (r.requiredLength / 1000.0) * cantX * cantX / 2.0
            val again = ACIFooting().flexurePerMeter(
                fcu = fcu, fy = fy, footingDepth = depth, effectiveDepth = d,
                designMoment = muX / (r.requiredLength / 1000.0), direction = FootingDirection.SHORT
            )
            val reported = r.reinforcementAlongWidth!!
            assertEquals(
                "the steel reported is the steel d = $d gives, at ${axial.toInt()} kN",
                again.astRequired, reported.astRequired, 1e-6
            )
            assertEquals(
                "and the same bar comes out of it",
                again.barDiameter, reported.barDiameter, 1e-9
            )
        }
    }

    @Test
    fun `the page states which bar each pass picked`() {
        val notes = design(1200.0).codeNotes.joinToString(" | ")
        assertTrue("pass 1 is named with the bar it picked: $notes", notes.contains("Pass 1 assumed a"))
        assertTrue("pass 2 is named with the bar it picked: $notes", notes.contains("pass 2 took that bar's half"))
        assertTrue(
            "and the note says which pass is reported",
            notes.contains("the two passes agree") || notes.contains("The second pass is reported")
        )
    }
}
