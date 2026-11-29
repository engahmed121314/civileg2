package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ColumnBarFitTest {
    private val ecp = ColumnBarFit.Input(ColumnBarFit.Code.ECP, 300.0, 600.0, false, 25.0, 10.0, 5200.0)

    @Test fun oddCountIsRejectedWithExactMessage() {
        val f = ColumnBarFit.check(ecp, 16, 9)
        assertFalse(f.fits)
        assertTrue(f.countError!!.contains("even"))
        assertTrue(f.countError!!.contains("use 10"))
    }

    @Test fun countForAreaIsEvenAndCoversRequiredSteel() {
        val f = ColumnBarFit.check(ecp, 22)
        assertEquals(14, f.countForArea)
        assertTrue(f.asProvidedMm2 >= 5200.0)
        assertTrue(f.fits)
    }

    @Test fun smallBarsThatDoNotFitThePerimeterAreReported() {
        val f = ColumnBarFit.check(ecp, 16)
        assertFalse(f.fits)
        assertEquals(14, f.maxCountThatFits)
    }

    @Test fun economicPicksLeastSteelThatFits() {
        val c = ColumnBarFit.economic(ecp)
        assertNotNull(c.fit)
        assertEquals(22, c.fit!!.diameter)
    }

    @Test fun saferNeverExceedsWhatFits() {
        val c = ColumnBarFit.safer(ecp)
        assertEquals(14, c.fit!!.count)
        assertFalse(c.saferAvailable)
    }

    @Test fun noDiameterFitsASmallSection() {
        val c = ColumnBarFit.economic(ecp.copy(widthMm = 200.0, depthMm = 200.0, asRequiredMm2 = 9000.0))
        assertNull(c.fit)
    }
}
