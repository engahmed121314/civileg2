package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.FootingCover
import com.civileg.app.domain.calculations.base.FootingDesignResult
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ECP combined footing's depth belongs to the bar it places, not to the half-Dia-20 stand-in.
 *
 * The engine designs its steel at a stand-in depth, takes the bar that design selects, and runs again at half that
 * bar; the second pass is what the result carries. The depth is read back off the one-way shear check, which the
 * engine fills with `effectiveDepth / 2`, so the assertion compares the depth it used against the deepest bar the
 * result states - a property that holds only if both passes agree on the bar.
 */
class EcpCombinedFootingTwoPassDepthTest {

    private val depth = 800.0
    private val cover = FootingCover.ECP_DEFAULT_MM
    private val fcu = 30.0
    private val fy = 360.0
    private val qa = 200.0

    private fun design(p1: Double, p2: Double): FootingDesignResult {
        val e = ECPFooting()
        e.coverMm = cover
        return e.designCombinedFooting(
            fcu = fcu, fy = fy, axialLoad1 = p1, axialLoad2 = p2,
            distanceBetweenColumns = 4000.0, soilBearingCapacity = qa, footingDepth = depth,
            loadCombination = LoadCombination.DEAD_LIVE,
            columnWidth = 400.0, columnDepth = 400.0, col2Width = 400.0, col2Depth = 400.0,
            serviceLoad1Kn = p1 / 1.5, serviceLoad2Kn = p2 / 1.5
        )
    }

    /** The deepest bar the result states: the governing row, the other direction, the top mat and the transverse rows. */
    private fun deepestBarMm(r: FootingDesignResult): Double = (
        listOfNotNull(r.reinforcement, r.secondaryReinforcement, r.topReinforcement) + r.transverseReinforcement
        ).maxOf { it.barDiameter }

    private val sweep = listOf(
        1500.0 to 1200.0, 2200.0 to 1800.0, 3000.0 to 2400.0, 4000.0 to 800.0, 2400.0 to 4000.0
    )

    @Test
    fun `the depth the result carries is h less the cover and half the deepest bar placed`() {
        for ((p1, p2) in sweep) {
            val r = design(p1, p2)
            val check = r.oneWayShearCheck
            assertNotNull("the engine states a one-way shear check at ${p1.toInt()}/${p2.toInt()} kN", check)
            val usedDepth = check!!.criticalSection * 2.0
            val placed = deepestBarMm(r)
            assertEquals(
                "d follows the deepest placed bar (Dia $placed) at ${p1.toInt()}/${p2.toInt()} kN",
                depth - cover - placed / 2.0, usedDepth, 1e-6
            )
        }
    }

    @Test
    fun `the depth is not the stand-in whenever the design places a bar that is not Dia 20`() {
        var corrected = 0
        for ((p1, p2) in sweep) {
            val r = design(p1, p2)
            val usedDepth = r.oneWayShearCheck!!.criticalSection * 2.0
            val placed = deepestBarMm(r)
            val standIn = depth - cover - 10.0
            if (placed != 20.0) {
                corrected++
                assertEquals(
                    "d moves off the stand-in by half the bar difference",
                    (20.0 - placed) / 2.0, usedDepth - standIn, 1e-6
                )
            }
        }
        assertTrue("the sweep has to meet a bar that is not Dia 20", corrected > 0)
    }
}
