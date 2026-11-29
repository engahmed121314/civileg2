package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Footing minimum steel ratio per ECP 203-2025 clause 4-2-1-2-ج, Eq 4-9 (printed page 4-10):
 *   μmin = 0.225*sqrt(fcu)/fy, not less than 1.1/fy,
 *   and not less than the absolute floors: 0.25% mild steel (fy<=280);
 *   high-grade: 0.15% for fcu<=30, 0.18% for fcu>=40, linear interpolation between.
 *
 * Hand calcs:
 *   fcu=25, fy=360: max(0.225*5/360 = 0.003125, 1.1/360 = 0.0030556, floor 0.0015) = 0.003125
 *   fcu=25, fy=400: max(0.0028125, 0.00275, 0.0015)                              = 0.0028125
 *   fcu=40, fy=400: max(0.225*6.32456/400 = 0.00355756, 0.00275, floor 0.0018)   = 0.00355756
 *   fcu=30, fy=500: max(0.225*5.47723/500 = 0.00246475, 0.0022, 0.0015)          = 0.00246475
 *   fcu=35, fy=360: max(0.225*5.91608/360 = 0.00369755, 0.0030556, floor 0.00165)= 0.00369755
 *   fcu=25, fy=240 (mild): max(0.225*5/240 = 0.00468750, 1.1/240 = 0.00458333, floor 0.0025) = 0.0046875
 */
class ECPFootingMinSteelTest {

    @Test
    fun `mu min follows Eq 4-9 with floors`() {
        assertEquals(0.003125, ECPFooting.minFootingSteelRatio(25.0, 360.0), 1e-9)
        assertEquals(0.0028125, ECPFooting.minFootingSteelRatio(25.0, 400.0), 1e-9)
        assertEquals(0.00355756, ECPFooting.minFootingSteelRatio(40.0, 400.0), 1e-6)
        assertEquals(0.00246475, ECPFooting.minFootingSteelRatio(30.0, 500.0), 1e-6)
        assertEquals(0.00369755, ECPFooting.minFootingSteelRatio(35.0, 360.0), 1e-6)
        assertEquals(0.0046875, ECPFooting.minFootingSteelRatio(25.0, 240.0), 1e-9)
    }

    @Test
    fun `floor governs for high fy and low fcu`() {
        // fcu=25, fy=1000 (hypothetical): max(0.001125, 0.0011, 0.0015) = floor 0.0015
        assertEquals(0.0015, ECPFooting.minFootingSteelRatio(25.0, 1000.0), 1e-12)
        // fcu=45 (floor capped at 0.18%), fy=1000: max(0.001509, 0.0011, 0.0018) = 0.0018
        assertEquals(0.0018, ECPFooting.minFootingSteelRatio(45.0, 1000.0), 1e-12)
    }
}
