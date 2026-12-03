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

    // Live case: 300x300, ECP, cover 40, ties 8, As required 2785 mm2.
    private val c300 = ColumnBarFit.Input(ColumnBarFit.Code.ECP, 300.0, 300.0, false, 40.0, 8.0, 2785.0)

    @Test fun section300x300With2785CannotPlaceEnoughSteelAndSaysWhy() {
        val c = ColumnBarFit.economic(c300)
        assertNull(c.fit)
        // best legal is 8 dia 20 = 2513 mm2 (3 bars per side at 70 mm clear)
        assertTrue(c.reason, c.reason.contains("8 dia 20"))
        assertTrue(c.reason, c.reason.contains("2513"))
        assertTrue(c.reason, c.reason.contains("2785"))
        assertTrue(c.reason, c.reason.contains("70 mm"))
        val best = ColumnBarFit.bestLegal(c300)!!
        assertEquals(20, best.diameter)
        assertEquals(8, best.count)
    }

    @Test fun section300x300With2785FitsOnceCleanSpacingAllowsIt() {
        // 8 dia 22 = 3041 mm2 needs 69 mm clear; it fits at 65 mm cover-to-bar tolerance only with a bigger section
        val c = ColumnBarFit.economic(c300.copy(widthMm = 320.0, depthMm = 320.0))
        assertNotNull(c.fit)
        assertTrue(c.fit!!.asProvidedMm2 >= 2785.0)
        assertTrue(c.fit!!.fits)
    }

    @Test fun smallerRequirementFitsIn300x300() {
        val c = ColumnBarFit.economic(c300.copy(asRequiredMm2 = 2400.0))
        assertNotNull(c.fit)
        assertEquals(8, c.fit!!.count)
        assertEquals(20, c.fit!!.diameter)
    }

    @Test fun sbcSameSectionPlacesMoreBars() {
        val sbc = ColumnBarFit.Input(ColumnBarFit.Code.SBC_ACI, 300.0, 300.0, false, 50.0, 8.0, 2785.0)
        val c = ColumnBarFit.economic(sbc)
        assertNotNull(c.reason, c.fit)
        assertTrue(c.fit!!.asProvidedMm2 >= 2785.0)
    }

    // ECP floor: 0.6% of the gross section. 400 x 600 = 240000 mm2 -> 1440 mm2; As required 500 mm2 gives 8 dia 16 = 1608 (not 4 dia 12).
    @Test fun ecpMinimumSteelIs06PercentOfGross() {
        val inp = ColumnBarFit.Input(ColumnBarFit.Code.ECP, 400.0, 600.0, false, 40.0, 8.0, 500.0)
        val f = ColumnBarFit.check(inp, 16)
        assertEquals(8, f.countForArea)   // 1440 / 201.06 = 7.16 -> 8
        val low = ColumnBarFit.check(inp, 12, 4)  // 452 mm2 = 0.19%
        assertFalse(low.fits)
        assertTrue(low.countError!!.contains("0.6%"))
    }
}
