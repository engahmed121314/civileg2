// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.CrackSpacing
import com.civileg.app.domain.entities.CrackWidthCheckResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Table 24.3.2 of SBC 304-CR-18 and ACI 318-14, on hand numbers, and the rule that a spacing is never dressed as a
 * width.
 *
 *   s <= lesser of  380 (280 / fs) - 2.5 cc   and   300 (280 / fs)      [mm]
 *
 * Every expected value below is worked from that expression by hand, not read off the implementation.
 */
class CrackSpacingTable2432Test {

    @Test
    fun atTheReferenceStressTheFirstLimitGivesTheTableSFirstRow() {
        // fs = 280 MPa makes 280/fs = 1, so the limits are 380 - 2.5 x 40 = 280 and 300. The lesser is 280.
        assertEquals(280.0, CrackSpacing.maxSpacingMm(fsMpa = 280.0, ccMm = 40.0), 1e-9)
    }

    @Test
    fun aLowerStressRaisesBothLimitsAndTheCoverTermDecides() {
        // fs = 240 MPa: 280/240 = 7/6. 380 x 7/6 = 443.3333, less 2.5 x 50 = 125, leaves 318.3333; 300 x 7/6 = 350.
        assertEquals(318.3333333333, CrackSpacing.maxSpacingMm(fsMpa = 240.0, ccMm = 50.0), 1e-6)
    }

    @Test
    fun aHigherStressTightensTheSpacing() {
        // fs = 400 MPa: 280/400 = 0.7. 380 x 0.7 = 266, less 125, leaves 141; 300 x 0.7 = 210. The lesser is 141.
        assertEquals(141.0, CrackSpacing.maxSpacingMm(fsMpa = 400.0, ccMm = 50.0), 1e-9)
    }

    @Test
    fun thePermittedTwoThirdsFyIsItsOwnNumber() {
        // fy = 420 MPa: (2/3) x 420 = 280 MPa, which is the reference stress, so the limit is the 280 above.
        val fs = CrackSpacing.fsPermittedTwoThirdsFyMpa(420.0)
        assertEquals(280.0, fs, 1e-9)
        assertEquals(280.0, CrackSpacing.maxSpacingMm(fs, ccMm = 40.0), 1e-9)
    }

    @Test
    fun theServiceMomentStressIsTheSectionsOwnLeverArm() {
        // M = 100 kN.m on As = 1200 mm2 at d = 550 mm, j = 0.875: 100e6 / (1200 x 0.875 x 550) = 100e6 / 577 500.
        assertEquals(173.1601731602, CrackSpacing.fsFromServiceMomentMpa(100.0, 1200.0, 550.0), 1e-6)
    }

    @Test
    fun aSpacingOnlyResultCarriesNoWidthAndVerdictsOnTheSpacing() {
        val passing = CrackWidthCheckResult(
            spacingProvidedMm = 190.0,
            spacingMaxMm = 274.0,
            clause = CrackSpacing.SBC_24_3_2
        )
        assertNull("a spacing check must not invent a width", passing.calculatedWidth)
        assertTrue(passing.hasSpacing)
        assertTrue(passing.isComputed)
        assertFalse(passing.isIncomplete)
        assertTrue("190 mm of provided spacing is inside 274 mm", passing.isSafe)

        val failing = passing.copy(spacingProvidedMm = 300.0)
        assertFalse("300 mm of provided spacing is outside 274 mm", failing.isSafe)
    }

    @Test
    fun aSpacingCheckThatDidNotRunIsNotAPass() {
        val noSpacing = CrackWidthCheckResult(spacingMaxMm = 274.0)
        assertFalse(noSpacing.hasSpacing)
        assertFalse(noSpacing.isComputed)
        assertTrue(noSpacing.isIncomplete)
        assertFalse(noSpacing.isSafe)
    }
}
