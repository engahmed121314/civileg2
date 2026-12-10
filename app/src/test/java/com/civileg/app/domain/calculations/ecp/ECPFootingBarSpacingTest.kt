package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.BoundaryConstraints
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203 7-3-3-1: the bar spacing of a footing mat is checked against the mix being placed.
 *
 * The clause sets the CLEAR distance between adjacent bars as the greater of the largest bar diameter, the equivalent
 * bundle diameter and 1.5 x the nominal maximum aggregate. The engine holds a spacing on CENTRES, so the floor it
 * compares against is that clear distance plus the bar diameter. A footing mat is single bars in a layer, so the bundle
 * term is the bar diameter itself, and each direction's floor is that direction's own bar against the mix.
 *
 * The aggregate is a property of the mix the user is placing, so the engine has no default for it: a design without it
 * is refused rather than checked against an assumed mix.
 *
 * FootingBarSpacingClauseTest pins the clause's own arithmetic (b, a, and the two centres values). This test holds the
 * engine against it.
 */
class ECPFootingBarSpacingTest {

    private val footing = ECPFooting()

    private fun design(maxAggregateMm: Double?, axial: Double = 800.0, depth: Double = 400.0) =
        footing.designIsolatedFooting(
            fcu = 25.0,
            fy = 360.0,
            columnWidth = 300.0,
            columnDepth = 300.0,
            axialLoad = axial,
            momentX = 0.0,
            momentY = 0.0,
            soilBearingCapacity = 200.0,
            footingDepth = depth,
            loadCombination = LoadCombination.DEAD_LIVE,
            constraints = BoundaryConstraints(),
            serviceAxialLoad = axial / LoadCombination.DEAD_LIVE.getFactorForCode(DesignCode.ECP),
            maxAggregateMm = maxAggregateMm
        )

    // ── The engine holds the spacing against it ─────────────────────────────────────────────────────────────────

    @Test
    fun `engine spacing is never below the floor the mix sets`() {
        for (aggregate in listOf(5.0, 20.0, 40.0, 60.0)) {
            val r = design(aggregate).reinforcement
            val floor = ECP2025FootingRules.minCentresBarToBarMm(r.barDiameter, r.barDiameter, aggregate)
            assertTrue(
                "aggregate $aggregate mm: spacing ${r.spacing} mm is below the ${floor} mm floor for a ${r.barDiameter} mm bar",
                r.spacing >= floor
            )
        }
    }

    @Test
    fun `a coarse mix pushes the spacing out past the flat floor it replaced`() {
        // 60 mm aggregate: 1.5 x 60 + the bar diameter is at least 102 mm on centres, so a result at the old flat 100 mm
        // would be below the clause. This is the case the removed floor got wrong.
        val r = design(60.0).reinforcement
        assertTrue("spacing ${r.spacing} mm for ${r.barDiameter} mm bars under a 60 mm mix", r.spacing >= 102.0)
    }

    @Test
    fun `a fine mix's floor is below the old flat floor`() {
        // Nothing in the clause asks for 100 mm on centres: a 5 mm aggregate with 12 mm bars is satisfied at 24 mm, so the
        // floor the engine holds is the bar diameter term, not a fixed 100.
        val r = design(5.0).reinforcement
        val floor = ECP2025FootingRules.minCentresBarToBarMm(r.barDiameter, r.barDiameter, 5.0)
        assertTrue("fine mix floor $floor mm", floor < 100.0)
        assertTrue("spacing ${r.spacing} mm", r.spacing >= floor)
    }

    // ── No design without the aggregate ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `a design without the nominal maximum aggregate is refused`() {
        val refused = assertThrows(IllegalArgumentException::class.java) { design(null) }
        val message = refused.message ?: ""
        assertTrue(
            "the refusal names the field the page has to ask for: $message",
            message.contains("Nominal maximum aggregate")
        )
        assertTrue("the refusal names the clause: $message", message.contains("7-3-3-1"))
    }

    @Test
    fun `a non positive aggregate is refused`() {
        assertThrows(IllegalArgumentException::class.java) { design(0.0) }
        assertThrows(IllegalArgumentException::class.java) { design(-20.0) }
    }
}
