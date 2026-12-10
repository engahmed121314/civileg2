package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.utils.BeamSteelTakeoff
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.ceil

/**
 * The stirrup weight pinned to arithmetic done by hand, with no engine in the loop.
 *
 * A test that compares the engine's weight with a takeoff built from the engine's own zones cannot fail: it is one
 * number compared with itself through one function. This one states a beam, works out the schedule and the weight on
 * paper, and asserts that number, so it fails if the zone rule moves, if the count rule moves, or if the weight rule
 * moves - the three things the end-to-end test could not see.
 *
 * The beam: 600 x 600, effective depth 542 mm, fcu 25 MPa, fy 360 MPa, 6.00 m span, wu 44 kN/m so the design shear at
 * the face is 132 kN, four-leg 10 mm stirrups, and a designed spacing of 195 mm.
 */
class BeamStirrupScheduleWeightTest {

    private fun input(adoptedSpacingMm: Double) = BeamShearZones.Input(
        code = DesignCode.ECP, fcu = 25.0, fy = 360.0, bMm = 600.0, dMm = 542.0, spanM = 6.0,
        wuKnPerM = 44.0, vuKn = 132.0, stirrupDiaMm = 10.0, legs = 4, adoptedSpacingMm = adoptedSpacingMm
    )

    @Test
    fun `the stirrup schedule and its weight are the hand arithmetic`() {
        val zones = BeamShearZones.alongSpan(input(adoptedSpacingMm = 195.0))

        // The concrete alone carries the whole span: 0.16 sqrt(25/1.5) x 600 x 542 = 212.4 kN against a 132 kN demand,
        // so there is no section where the demand reaches that level and no boundary to divide the span at.
        assertEquals(212.42, zones.concreteOnlyKn, 0.01)
        assertEquals(0, zones.boundariesMm.size)
        assertEquals(BeamShearZones.Situation.MINIMUM_THROUGHOUT, zones.situation)

        // The minimum web reinforcement: mu_min = max(0.4/360, 0.0010) = 0.00111, so 0.00111 x 600 x 1000 = 666.7
        // mm2/m, above the 5D8/m floor of 251.3. Four 10 mm legs are 314.16 mm2, so 314.16 x 1000 / 666.7 = 471.2 mm,
        // and the clause's ceiling on vertical stirrup spacing cuts that to 200 mm.
        assertEquals(1, zones.zones.size)
        assertEquals(0.0, zones.zones[0].startMm, 1e-9)
        assertEquals(6000.0, zones.zones[0].endMm, 1e-9)
        assertEquals(200.0, zones.zones[0].spacingMm, 1e-9)

        val zoneLengths = zones.zones.map { BeamSteelTakeoff.ZoneLength(it.endMm - it.startMm, it.spacingMm) }
        // 6000 / 200 = 30 stirrups. The designed spacing is 195 mm and 6000 / 195 rounds up to 31: that span-based
        // count is one stirrup more than the drawing has, and it is the number the old schedule printed.
        assertEquals(listOf(30), BeamSteelTakeoff.zoneCounts(zoneLengths))
        assertEquals(31, ceil(6000.0 / 195.0).toInt())

        val takeoff = BeamSteelTakeoff.of(
            spanMm = 6000.0, widthMm = 600.0, depthMm = 600.0, coverMm = 50.0,
            bottomDiaMm = 16.0, bottomCount = 4, topDiaMm = 16.0, topCount = 2,
            stirrupDiaMm = 10.0, stirrupLegs = 4, supportSpacingMm = 195.0,
            zoneLengths = zoneLengths,
            code = "ECP", fyMpa = 360.0, fcuMpa = 25.0
        )

        // Mark 3, the closed stirrup: 2 x (500 - 10) + 2 x (500 - 10) = 1960 mm of perimeter inside the 50 mm cover,
        // less the four corner shortenings 4 x (2 x 25 - (pi/2) x 25) = 42.9 mm, plus two 135 degree hooks of
        // 0.75 pi x 25 + 75 = 133.9 mm each, which comes to 2184.9 mm and is cut at 2190 mm. At 10 mm the bar weighs
        // 0.6165 kg/m, so 0.6165 x 2.190 x 30 = 40.504 kg.
        // Mark 4, the two internal legs of a four-leg stirrup: 500 mm each, 2 x 30 = 60 of them, so
        // 0.6165 x 0.500 x 60 = 18.495 kg.
        assertEquals(2190.0, takeoff.line("3")!!.cutMm, 1e-9)
        assertEquals(30, takeoff.line("3")!!.count)
        assertEquals(60, takeoff.line("4")!!.count)
        assertEquals(40.504050, takeoff.kg("3"), 1e-6)
        assertEquals(18.495000, takeoff.kg("4"), 1e-6)
        assertEquals(58.999050, takeoff.kg("3") + takeoff.kg("4"), 1e-6)
    }

    @Test
    fun `one crossing inside the span gives two zones and a heavier schedule`() {
        // The same beam with a 300 kN face shear: the demand is above the concrete-only level at the face and falls
        // below it 1990.4 mm along the span, so one boundary divides it. The far root, (300 + 212.42) / 0.044 = 11646
        // mm, is outside the 6000 mm span and is not a boundary.
        val zones = BeamShearZones.alongSpan(
            BeamShearZones.Input(
                code = DesignCode.ECP, fcu = 25.0, fy = 360.0, bMm = 600.0, dMm = 542.0, spanM = 6.0,
                wuKnPerM = 44.0, vuKn = 300.0, stirrupDiaMm = 10.0, legs = 4, adoptedSpacingMm = 195.0
            )
        )
        assertEquals(1, zones.boundariesMm.size)
        assertEquals(1990.4, zones.boundariesMm[0], 1.0)
        assertEquals(BeamShearZones.Situation.MINIMUM_MIDDLE, zones.situation)
        assertEquals(2, zones.zones.size)
        // The near length carries the demand, so it keeps the designed 195 mm; the far length is below the
        // concrete-only level and takes the minimum web reinforcement, which the ceiling puts at 200 mm.
        assertEquals(195.0, zones.zones[0].spacingMm, 1e-9)
        assertEquals(200.0, zones.zones[1].spacingMm, 1e-9)

        val counts = BeamSteelTakeoff.zoneCounts(
            zones.zones.map { BeamSteelTakeoff.ZoneLength(it.endMm - it.startMm, it.spacingMm) }
        )
        // 1990.4 / 195 rounds up to 11 and 4009.6 / 200 rounds up to 21, so 32 stirrups. One 195 mm spacing over the
        // whole span would draw 31: the zone schedule is one stirrup heavier here, because the far length is counted
        // against the 200 mm the minimum allows rather than against the 195 mm the design adopted.
        assertEquals(listOf(11, 21), counts)
        assertEquals(32, counts.sum())
    }
}
