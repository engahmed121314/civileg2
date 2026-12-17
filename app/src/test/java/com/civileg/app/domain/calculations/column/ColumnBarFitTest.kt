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

    /**
     * ECP 203-2025 gives the maximum longitudinal steel by column position: 4 per cent interior, 5 edge, 6 corner,
     * and 8 at a lap. A 300 x 600 section is 180,000 mm2, so 5 per cent is 9,000 mm2 - a ratio an edge column may
     * legally hold and an interior one may not. The fit must read the limit the caller supplies rather than the
     * interior 4 per cent for every column.
     */
    @Test fun aLegalEdgeColumnRatioIsNotReportedAsAboveTheInteriorMaximum() {
        val edge = ecp.copy(maxSteelMm2 = 9000.0)          // 5 per cent of 300 x 600
        val f = ColumnBarFit.check(edge, 25, 20)            // 20 D25 = 9817 mm2, 5.45 per cent
        assertTrue("5.45 per cent is legal for an edge column, whose limit is 5 per cent of Ag supplied by the caller: " +
            "${f.countError}", f.countError == null || !f.countError!!.contains("above the"))
        val interior = ColumnBarFit.check(ecp.copy(maxSteelMm2 = 7200.0), 25, 20)   // 4 per cent
        assertNotNull("the same section against the interior 4 per cent must still be refused", interior.countError)
        assertTrue(interior.countError!!.contains("above the"))
    }

    @Test fun withoutASuppliedLimitTheCodesOwnMaximumStands() {
        val f = ColumnBarFit.check(ecp, 25, 20)
        assertNotNull("maxSteelMm2 = 0 means the caller does not know the position, and the 4 per cent of the code " +
            "applies", f.countError)
        assertTrue(f.countError!!.contains("4% maximum"))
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
}
