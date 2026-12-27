// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The confined zone at each end is present only when the column has a seismic case.
 *
 * A 0 here would be worse than absent: the drawing would print a zero-length confined zone and the schedule a count of
 * zero ties, which reads as a design that needed none rather than as a column with no seismic case at all.
 */
class InclinedColumnDetailingConfinementTest {

    private fun design(lo: Double?, so: Double? = null) = InclinedColumnDetailing.design(
        clearHeightAlongAxisMm = 3000.0,
        largerSectionMm = 400.0,
        smallerSectionMm = 400.0,
        smallestBarMm = 16.0,
        tieDiameterMm = 10.0,
        fyMpa = 420.0,
        inclined = false,
        seismicLoMm = lo,
        zoneSpacingMm = so
    )

    @Test
    fun `no seismic case means no confined zone, not a zero one`() {
        assertNull(design(null).seismicConfinement)
    }

    @Test
    fun `a zero lo is absent rather than a zero-length zone`() {
        assertNull(design(0.0).seismicConfinement)
    }

    @Test
    fun `lo is carried through as the zone length`() {
        val zone = design(650.0).seismicConfinement
        assertNotNull(zone)
        assertEquals("the zone is lo, not a second computation of it", 650.0, zone!!.confinementZoneLengthMm, 1e-9)
    }

    /**
     * The count is the clause's positions, not a formula that happens to match: the first tie at so/2 from the face and
     * the rest at so, so the ties are the ones at so/2 + k so that do not pass the zone, floor((lo - so/2)/so) + 1.
     *
     * Three bands, with so = 75 throughout:
     *  - lo 450 (exact multiple, 450/75 = 6): ties at 37.5 .. 412.5, six of them. floor(450/75) + 1 gave 7.
     *  - lo 465 (remainder 0.2, under half a spacing): ties at 37.5 .. 412.5, six of them. ceil(465/75) gave 7.
     *  - lo 500 (remainder 0.67, over half): ties at 37.5 .. 487.5, seven of them. Every formula agrees.
     *  - lo 30 (shorter than so/2): the tie at 37.5 is outside the zone, and the count floors at one rather than zero.
     */
    private fun countAt(lo: Double) = design(lo, so = 75.0).seismicConfinement!!.tiesInConfinementZone

    @Test
    fun `the tie count is the clause's positions in every band`() {
        assertEquals("lo 450 with so 75: 37.5 .. 412.5, six ties", 6, countAt(450.0))
        assertEquals("lo 465 with so 75: 37.5 .. 412.5, six ties, and ceil gave 7", 6, countAt(465.0))
        assertEquals("lo 500 with so 75: 37.5 .. 487.5, seven ties", 7, countAt(500.0))
        assertEquals("lo 30 with so 75: no tie fits, and the count floors at one", 1, countAt(30.0))
    }

    @Test
    fun `ties inside the zone sit at so and the rest at not more than 2 so`() {
        val result = design(650.0, so = 150.0)
        val zone = result.seismicConfinement!!
        assertEquals("ties inside the zone sit at so", 150.0, zone.tieSpacingInZoneMm, 1e-9)
        // 650 with so 150: (650 - 75)/150 = 3.83, so four ties at 75 .. 525, not the five both old formulas gave.
        assertEquals("650 with so 150: 75 .. 525, four ties", 4, zone.tiesInConfinementZone)
        assertEquals(minOf(2.0 * zone.tieSpacingInZoneMm, 200.0), zone.spacingOutsideZoneMm, 1e-9)
    }

    @Test
    fun `a seismic ECP column takes its confined length from 6-8-1-3's L0`() {
        val result = InclinedColumnDetailing.design(
            clearHeightAlongAxisMm = 3000.0, largerSectionMm = 500.0, smallerSectionMm = 400.0,
            smallestBarMm = 16.0, tieDiameterMm = 10.0, fyMpa = 420.0, inclined = false, seismic = true
        )
        val zone = result.seismicConfinement
        assertNotNull("a seismic column must carry the confined zone", zone)
        assertEquals("the zone is 6-8-1-3's L0, not a second number", result.criticalLengthMm, zone!!.confinementZoneLengthMm, 1e-9)
        assertEquals(500.0, result.criticalLengthMm, 1e-9)
    }

    @Test
    fun `a non-seismic vertical column carries no zone at all`() {
        val result = InclinedColumnDetailing.design(
            clearHeightAlongAxisMm = 3000.0, largerSectionMm = 500.0, smallerSectionMm = 400.0,
            smallestBarMm = 16.0, tieDiameterMm = 10.0, fyMpa = 420.0, inclined = false
        )
        assertNull(result.seismicConfinement)
        assertTrue("a vertical column permits laps", result.lapSplicesPermitted)
    }

    @Test
    fun `a zone longer than the member is capped at the member`() {
        val zone = design(5000.0).seismicConfinement!!
        assertEquals(3000.0, zone.confinementZoneLengthMm, 1e-9)
    }
}
