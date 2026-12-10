package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The spacing along the span, pinned on the five cases it was worked by hand for.
 *
 * Every number here was computed on paper first and then compared with what the code prints: the concrete-only
 * level from Eq [4-29], the two sections where the demand falls to it, the minimum spacing from Eq [4-40] capped by
 * clause 4-2-2-1-6(w), and which situation the note on the page reports. The member is 250 x 542 mm, fcu 25 MPa,
 * fy 360 MPa, 5 m span, 10 mm two-leg stirrups throughout, so the minimum spacing the clause allows is 200 mm.
 *
 * A new calculation with no test is a calculation that will quietly stop being true.
 */
class BeamShearZonesTest {

    private fun input(wu: Double, vu: Double, adopted: Double, code: DesignCode = DesignCode.ECP) =
        BeamShearZones.Input(
            code = code, fcu = 25.0, fy = 360.0, bMm = 250.0, dMm = 542.0, spanM = 5.0,
            wuKnPerM = wu, vuKn = vu, stirrupDiaMm = 10.0, legs = 2, adoptedSpacingMm = adopted
        )

    /** wu 35.25 kN/m simply supported, vu = wu L / 2 = 88.13 kN: the concrete alone carries every section. */
    @Test
    fun `one zone at the minimum spacing when the concrete alone carries the span`() {
        val result = BeamShearZones.alongSpan(input(wu = 35.25, vu = 88.125, adopted = 200.0))

        // Eq [4-29] as a shear force: 0.16 sqrt(25/1.5) x 250 x 542 = 88.51 kN, above the 88.13 kN demand.
        assertEquals(88.508, result.concreteOnlyKn, 0.01)
        assertTrue(result.boundariesMm.isEmpty())

        assertEquals(1, result.zones.size)
        val zone = result.zones[0]
        assertEquals(0.0, zone.startMm, 1e-9)
        assertEquals(5000.0, zone.endMm, 1e-9)
        // The minimum steel is 5D8/m = 251 mm2/m, so 2D10 needs 625 mm2/m per metre, i.e. 277.8 mm; clause
        // 4-2-2-1-6(w) caps it at 200 mm, and 200 is what the zone carries.
        assertEquals(200.0, zone.spacingMm, 1e-9)
        assertTrue(zone.isMinimum)
        assertEquals(BeamShearZones.Situation.MINIMUM_THROUGHOUT, result.situation)
    }

    /** wu 117.25 kN/m simply supported, vu = 293.13 kN: the demand crosses the concrete-only level twice. */
    @Test
    fun `three zones with both roots when the demand crosses the concrete-only level`() {
        val result = BeamShearZones.alongSpan(input(wu = 117.25, vu = 293.125, adopted = 117.6))

        // (293.125 - 88.508) / 0.11725 = 1745.1 mm and (293.125 + 88.508) / 0.11725 = 3254.9 mm.
        assertEquals(2, result.boundariesMm.size)
        assertEquals(1745.13, result.boundariesMm[0], 1.0)
        assertEquals(3254.87, result.boundariesMm[1], 1.0)

        assertEquals(3, result.zones.size)
        assertEquals(0.0, result.zones[0].startMm, 1e-9)
        assertEquals(result.boundariesMm[0], result.zones[0].endMm, 1e-9)
        assertEquals(117.6, result.zones[0].spacingMm, 1e-9)
        assertFalse(result.zones[0].isMinimum)

        assertEquals(result.boundariesMm[0], result.zones[1].startMm, 1e-9)
        assertEquals(result.boundariesMm[1], result.zones[1].endMm, 1e-9)
        assertEquals(200.0, result.zones[1].spacingMm, 1e-9)
        assertTrue(result.zones[1].isMinimum)

        assertEquals(result.boundariesMm[1], result.zones[2].startMm, 1e-9)
        assertEquals(5000.0, result.zones[2].endMm, 1e-9)
        assertEquals(117.6, result.zones[2].spacingMm, 1e-9)
        assertFalse(result.zones[2].isMinimum)

        assertEquals(BeamShearZones.Situation.MINIMUM_MIDDLE, result.situation)
    }

    /**
     * The same load on a propped cantilever, vu = 5 wu L / 8 = 366.41 kN at the fixed end: the diagram crosses zero
     * inside the span and rises again, and the far length lands above the concrete-only level, so it is a third zone
     * at the designed spacing rather than at the minimum.
     */
    @Test
    fun `the far length is a third zone at the designed spacing on a propped cantilever`() {
        val result = BeamShearZones.alongSpan(input(wu = 117.25, vu = 366.40625, adopted = 117.6))

        assertEquals(2, result.boundariesMm.size)
        assertEquals(2370.13, result.boundariesMm[0], 1.0)
        assertEquals(3879.87, result.boundariesMm[1], 1.0)

        assertEquals(3, result.zones.size)
        assertEquals(200.0, result.zones[1].spacingMm, 1e-9)
        assertTrue(result.zones[1].isMinimum)
        // The length from 3880 mm to the far end: the magnitude there falls to 219.8 kN at the hinged end, which is
        // still above the 88.51 kN the concrete alone carries, so it keeps the designed spacing.
        assertEquals(117.6, result.zones[2].spacingMm, 1e-9)
        assertFalse(result.zones[2].isMinimum)
        assertEquals(result.boundariesMm[1], result.zones[2].startMm, 1e-9)
        assertEquals(5000.0, result.zones[2].endMm, 1e-9)

        assertEquals(BeamShearZones.Situation.MINIMUM_MIDDLE, result.situation)
    }

    /**
     * The 300 x 500 beam a generated sheet printed: fcu 30 MPa, fy 420 MPa, 6.0 m span, wu 42.25 kN/m, vu 126.8 kN at
     * the face, 2D10 stirrups. Its minimum web reinforcement is 300 mm2/m, which 2D10 satisfies at 523.6 mm, and the
     * clause's ceiling cuts that to 200 mm.
     */
    private fun sweepInput(adopted: Double) =
        BeamShearZones.Input(
            code = DesignCode.ECP, fcu = 30.0, fy = 420.0, bMm = 300.0, dMm = 441.2, spanM = 6.0,
            wuKnPerM = 42.25, vuKn = 126.8, stirrupDiaMm = 10.0, legs = 2, adoptedSpacingMm = adopted
        )

    /**
     * The demand crosses the concrete-only level twice, so the two sentences on the sheet described two regions, but
     * the minimum web reinforcement and the designed spacing are the same 200 mm, so the schedule draws one. One
     * spacing over the span, and the note must say that rather than either of the two things it used to say.
     */
    @Test
    fun `one zone at the designed spacing when the design equals the minimum`() {
        val result = BeamShearZones.alongSpan(sweepInput(adopted = 200.0))

        // Eq [4-29]: 0.16 sqrt(30/1.5) x 300 x 441.2 = 94.71 kN, and the roots of 126.8 - 42.25x are 759.6 and
        // 5242.8 mm, both inside the span.
        assertEquals(94.709, result.concreteOnlyKn, 0.01)
        assertEquals(2, result.boundariesMm.size)
        assertEquals(759.6, result.boundariesMm[0], 1.0)
        assertEquals(5242.8, result.boundariesMm[1], 1.0)

        assertEquals(1, result.zones.size)
        val zone = result.zones[0]
        assertEquals(0.0, zone.startMm, 1e-9)
        assertEquals(6000.0, zone.endMm, 1e-9)
        assertEquals(200.0, zone.spacingMm, 1e-9)
        // The ends carry the demand on their own, so the concrete alone does not carry this zone even though its
        // spacing is the number the minimum also comes to.
        assertFalse(zone.isMinimum)
        assertEquals(BeamShearZones.Situation.DESIGNED_EQUALS_MINIMUM, result.situation)
    }

    /**
     * The same beam with 150 mm adopted: the two spacings are now different numbers, so the schedule draws three
     * zones, the middle one at the minimum web reinforcement and the two ends at the designed spacing.
     */
    @Test
    fun `three zones when the designed spacing is below the minimum`() {
        val result = BeamShearZones.alongSpan(sweepInput(adopted = 150.0))

        assertEquals(3, result.zones.size)
        assertEquals(150.0, result.zones[0].spacingMm, 1e-9)
        assertFalse(result.zones[0].isMinimum)
        assertEquals(200.0, result.zones[1].spacingMm, 1e-9)
        assertTrue(result.zones[1].isMinimum)
        assertEquals(150.0, result.zones[2].spacingMm, 1e-9)
        assertFalse(result.zones[2].isMinimum)
        assertEquals(result.boundariesMm[0], result.zones[1].startMm, 1e-9)
        assertEquals(result.boundariesMm[1], result.zones[1].endMm, 1e-9)
        assertEquals(6000.0, result.zones[2].endMm, 1e-9)
        assertEquals(BeamShearZones.Situation.MINIMUM_MIDDLE, result.situation)
    }
}
