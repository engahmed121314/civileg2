package com.civileg.app.domain.calculations.beam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BeamBarLayoutTest {
    private val ecp = BeamBarLayout.Code.ECP

    @Test fun referenceExampleBarsPerRow() {
        // the design reference Details of Reinforcement for Beams: b = 250, dia 16, n = (250-25)/(16+25) = 5
        assertEquals(5, BeamBarLayout.barsPerRow(ecp, 250.0, 16, 25.0))
    }

    @Test fun wideBeamTakesTenBarsInOneRow() {
        val l = BeamBarLayout.layout(ecp, 600.0, 16, 10, 25.0, 8.0)
        assertEquals(listOf(10), l.rows)
        assertTrue(l.ok)
    }

    @Test fun narrowBeamUsesTwoRowsAndLowersD() {
        val l = BeamBarLayout.layout(ecp, 250.0, 16, 10, 25.0, 8.0)
        assertEquals(listOf(5, 5), l.rows)
        assertTrue(l.centroidMm > l.rowCentroidMm[0])
    }

    @Test fun fourRowsAreRejectedOnTheEcpPath() {
        val l = BeamBarLayout.layout(ecp, 250.0, 25, 10, 40.0, 8.0)
        assertFalse(l.ok)
        assertTrue(l.problem!!.contains("3 rows"))
    }

    @Test fun distributeMatchesTheBook() {
        assertEquals(listOf(2, 2), BeamBarLayout.distribute(4, 3))
        assertEquals(listOf(3, 2), BeamBarLayout.distribute(5, 3))
        assertEquals(listOf(3, 3), BeamBarLayout.distribute(6, 3))
        assertEquals(listOf(3, 2, 2), BeamBarLayout.distribute(7, 3))
    }
}
