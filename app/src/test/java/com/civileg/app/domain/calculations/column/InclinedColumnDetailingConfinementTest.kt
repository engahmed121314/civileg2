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

    private fun design(lo: Double?) = InclinedColumnDetailing.design(
        clearHeightAlongAxisMm = 3000.0,
        largerSectionMm = 400.0,
        smallerSectionMm = 400.0,
        smallestBarMm = 16.0,
        tieDiameterMm = 10.0,
        fyMpa = 420.0,
        inclined = false,
        seismicLoMm = lo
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

    @Test
    fun `the tie count is the intervals that fit plus the one at the interface`() {
        val result = design(650.0)
        val zone = result.seismicConfinement!!
        val so = result.tieSpacingCriticalMm
        assertEquals("ties inside the zone sit at so", so, zone.tieSpacingInZoneMm, 1e-9)
        assertEquals((650.0 / so).toInt() + 1, zone.tiesInConfinementZone)
        assertEquals(minOf(2.0 * so, 200.0), zone.spacingOutsideZoneMm, 1e-9)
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
