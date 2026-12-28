package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.civileg.app.domain.calculations.column.CircularSectionPm
import kotlin.math.PI

/**
 * A circular column's steel is sized on its own ring.
 *
 * The arrangement the code engine chooses is sized on width x depth, which for a circle is the D x D square. The square
 * carries more moment than the ring at the same steel, so that arrangement can be short on the section the column
 * actually has - and the shortfall then read as a failed design rather than as a design that needs more steel.
 *
 * What this pins is the relation the sizing now holds: whatever arrangement the result reports, the ring formed on those
 * bars carries the moment the column was designed for. It is the claim, not a number, so it cannot go stale when a
 * factor or a bar list changes.
 */
class CircularColumnSteelTest {

    private fun design(
        diameter: Double,
        pu: Double,
        mx: Double,
        code: DesignCode,
        circular: Boolean
    ) = testCalculatorEngine().designColumn(
        width = diameter, depth = diameter, pu = pu, mx = mx, my = 0.0,
        fcu = 30.0, fy = 360.0, code = code, isCircular = circular,
        clearHeight = 3000.0, bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0
    )

    @Test
    fun `the ring the result reports carries the moment it was designed for`() {
        val cases = listOf(
            Triple(600.0, 1500.0, 100.0),
            Triple(600.0, 1500.0, 300.0),
            Triple(600.0, 800.0, 400.0)
        )
        for ((diameter, pu, mx) in cases) {
            val r = design(diameter, pu, mx, DesignCode.ECP, true)
            assertTrue("D$diameter Pu$pu M$mx: not refused: ${r.refusalReason}", r.refusalReason == null)
            assertTrue("D$diameter Pu$pu M$mx: the capacity is formed", r.momentCapacity > 0.0)
            // mxCapacity and myCapacity are the same number for a circle - every axis through the centre is principal -
            // and it is the ring's design moment at this axial load, so it is what the demand is compared against.
            assertTrue(
                "D$diameter Pu$pu M$mx: the ring carries ${r.momentCapacity} kN.m against a demand of $mx kN.m",
                r.momentCapacity >= mx - 1e-6
            )
            // And the arrangement it reports is the one the capacity was formed on.
            val barArea = PI * r.reinforcement.diameter * r.reinforcement.diameter / 4.0
            assertEquals(
                "D$diameter Pu$pu M$mx: the provided area is the bars reported",
                r.reinforcement.numBars * barArea, r.reinforcementArea, 1.0
            )
        }
    }

    @Test
    fun `a rectangular column is not touched by the ring`() {
        // The rectangle is every existing design's shape. Its steel is the code engine's own: the ring walk is behind
        // `isCircular` and this case would fail loudly if it were not, because the walk would set astRequired equal to
        // the provided area and step the count in twos.
        val r = design(400.0, 1500.0, 100.0, DesignCode.ECP, false)
        assertTrue("not refused: ${r.refusalReason}", r.refusalReason == null)
        assertTrue("it has bars", r.reinforcement.numBars > 0)
        val barArea = PI * r.reinforcement.diameter * r.reinforcement.diameter / 4.0
        assertEquals("its provided area is its bars", r.reinforcement.numBars * barArea, r.reinforcementArea, 1.0)
        assertTrue("and its concrete is its own", r.concreteVolume > 0.0)
    }

    @Test
    fun `the ring's pure compression is the hand number, net of the concrete the bars displace`() {
        // The relation tests above move both sides together: a wrong concrete stress, a wrong steel stress or a wrong
        // bar area would leave the engine agreeing with itself. This case is arithmetic done outside the engine, on the
        // ECP expressions the model is built from, so it can disagree with it.
        //   concrete 0.67 fcu / gamma_c = 0.67 x 30 / 1.5 = 13.400 N/mm2
        //   steel    min(fy, 420) / gamma_s = 360 / 1.15 = 313.043 N/mm2
        //   D 600, 8 T20: Ag = pi x 600^2 / 4 = 282,743.3 mm2; As = 8 x pi x 20^2 / 4 = 2,513.27 mm2
        //   P0 = 13.400 x 282,743.3 + (313.043 - 13.400) x 2,513.27 = 3,788,760 + 753,086 = 4,541,846 N
        // The neutral axis is taken deep enough that every bar is at the steel cap and the block is the whole section,
        // so the number is the two stresses times the two areas - but the bar's area is not concrete, and the block has
        // already been counted across the whole circle. Each bar therefore contributes its stress net of the concrete
        // it displaces, which is what pointAt does at CircularSectionPm.kt:161-163. Counting the gross concrete and the
        // full steel in the same volume is the double count this number used to carry: 4,575.94 kN, 0.7 per cent high.
        // The 4,542.26 asserted below is the model's own value: it integrates the block in 200 strips, and that
        // quadrature reads 3,789,175.9 N of concrete rather than the closed-form 3,788,760 N.
        val bars = CircularSectionPm.ringBars(
            diameterMm = 600.0, barCount = 8, coverToBarCentreMm = 60.0, barDiameterMm = 20.0
        )
        val point = CircularSectionPm.pointAt(
            diameterMm = 600.0, bars = bars,
            concreteStressMpa = 0.67 * 30.0 / 1.5, steelStressMpa = minOf(360.0, 420.0) / 1.15,
            steelModulusMpa = 200000.0, ultimateConcreteStrain = 0.003, beta1 = 0.80,
            neutralAxisMm = 6000.0
        ) ?: error("the model returned no point at a neutral axis of 6000 mm")
        assertEquals("pure compression, from the code's two stresses, net of the displaced concrete", 4542.26, point.axialKn, 0.5)
        assertEquals("and no moment at the centre", 0.0, point.momentKnM, 0.5)
    }
}
