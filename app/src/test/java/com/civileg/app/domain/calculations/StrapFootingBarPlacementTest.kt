// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIStrapFooting
import com.civileg.app.domain.calculations.ecp.ECPStrapFooting
import com.civileg.core.engineering.StrapFootingDesignEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where the strap beam's top row is placed, and what happens when it cannot be.
 *
 * The row used to be checked on the GROSS width: spacing = width / count. That is not a distance any bar sits at. For the
 * medium case - 400 mm beam, 75 mm cover, dia8 stirrup - the gross pitch reads 33.3 mm while the clear distance inside
 * the stirrup is -0.5 mm, the bars overlapping. The remedy was computed the same way, so it offered "dia32 gives 5 bars
 * at 80 mm" for a row that needs 288 mm of usable width in a beam that has 234.
 *
 * What decides the row now: the cited minimum CLEAR spacing of the code lane - SBC 304-CR 2018 25.2.1 / ACI 318M-14
 * 25.2.1, the greatest of 25 mm, the bar diameter and 4/3 dagg, and ECP 203-2025 7-3-3-1, the greatest of the largest
 * bar diameter, the equivalent bundle diameter and 1.5 dagg, both taken with the app's 20 mm aggregate - measured inside
 * cover and stirrup. A row that cannot be placed is refused: placeable is false, the area is not issued as a design, and
 * the sentence carries the section width each standard diameter would need and names the aggregate the rule assumed.
 *
 * Hand numbers for the medium case (600 and 900 kN over 4.0 m, columns 350x450 and 400x500, soil 180, fcu 28, fy 420,
 * strap beam 400 mm wide, cover 75): Ms = 580.14 kN.m, and at the derived depth 600 (d = 525) the ACI lane needs
 * rn = 580.14e6/(0.90 x 400 x 525^2) = 5.847 MPa, rho = 1.717 per cent, As = 3607 mm2 -> 12 dia20.
 * Usable width = 400 - 2 x (75 + 8) = 234 mm. Clear = (234 - 12 x 20)/11 = -0.55 mm.
 * Widths that would place it: 12 dia20 need 240 + 11 x 26.67 + 166 = 699 mm; 8 dia25 need 200 + 7 x 26.67 + 166 = 553 mm;
 * 5 dia32 need 160 + 4 x 32 + 166 = 454 mm.
 */
class StrapFootingBarPlacementTest {

    private val medium = StrapFootingDesignEngine.Inputs(
        600.0, 900.0, 4000.0, 350.0, 450.0, 400.0, 500.0, 180.0, 28.0, 420.0, 400.0
    )

    // the per-code hand case: P1 500, P2 300, c-c 4.0 m, columns 300x500, SBC 150
    private val hand = StrapFootingDesignEngine.Inputs(
        500.0, 300.0, 4000.0, 300.0, 500.0, 300.0, 500.0, 150.0, 25.0, 360.0, 400.0
    )

    @Test
    fun theMediumCaseTopMatIsRefusedWithTheWidthItWouldNeed() {
        val top = ACIStrapFooting().design(medium).strapBeam.topReinforcement
        assertEquals(12, top.numberOfBars)
        assertEquals(20.0, top.barDiameter, 1e-9)
        assertEquals(33.3, top.spacing, 0.1)          // the gross pitch a schedule would print
        assertEquals(234.0, top.usableWidthMm, 1e-9)  // 400 - 2 x (75 cover + 8 stirrup)
        assertEquals(-0.55, top.clearSpacingMm, 0.05) // (234 - 12 x 20) / 11: the bars overlap
        assertEquals(26.67, top.minClearSpacingMm, 0.05) // max(25, 20, 4/3 x 20), SBC 304-CR 2018 25.2.1
        assertFalse("a row that does not fit is not a design", top.placeable)
        assertFalse(top.isSafe)
        val why = top.placementProblem ?: ""
        assertTrue(why, why.contains("cannot be placed"))
        assertTrue(why, why.contains("234 mm usable width"))
        assertTrue("the remedy is a section width, not a bigger bar: $why", why.contains("699 mm"))
        assertTrue(why, why.contains("553 mm"))
        assertTrue(why, why.contains("454 mm"))
        // The rule the verdict rests on names the aggregate it assumed: 20 mm is an app assumption, not an input, and a
        // reader on 40 mm concrete has to be able to see that the answer would change.
        assertTrue(why, why.contains("25.2.1"))
        assertTrue(why, why.contains("20 mm nominal maximum aggregate assumed"))
    }

    @Test
    fun aRowWhosePitchClearsTheOldSixtyMillimetreFloorIsStillRefused() {
        // At a derived depth of 1000 the same case needs 1751 mm2, 6 dia20 at 66.7 mm on centres - which cleared the
        // 60 mm pitch the call site used to hold the strap beam to. The clear distance inside the stirrup is
        // (234 - 120)/5 = 22.8 mm, below the 26.7 mm the row is held to, so the row is refused. This is the case that
        // used to print as safe.
        val top = ACIStrapFooting().design(medium.copy(strapBeamDepth = 1000.0)).strapBeam.topReinforcement
        assertEquals(6, top.numberOfBars)
        assertEquals(66.7, top.spacing, 0.1)
        assertEquals(22.8, top.clearSpacingMm, 0.1)
        assertFalse(top.placeable)
        assertFalse(top.isSafe)
        assertTrue(
            "the remedy names the diameter that does fit this width: ${top.placementProblem}",
            top.placementProblem.orEmpty().contains("Ø25 would place 4 bars")
        )
    }

    @Test
    fun aRowThatFitsIsIssuedAndStatesItsClearSpacing() {
        // 400 x 1100: As 1563 mm2 -> 5 dia20 at 80.0 mm on centres, clear (234 - 100)/4 = 33.5 mm, above 26.67.
        val r = ACIStrapFooting().design(medium.copy(strapBeamDepth = 1100.0))
        val top = r.strapBeam.topReinforcement
        assertEquals(5, top.numberOfBars)
        assertEquals(80.0, top.spacing, 0.1)
        assertEquals(33.5, top.clearSpacingMm, 0.1)
        assertTrue(top.placeable)
        assertNull(top.placementProblem)
        assertTrue(top.isSafe)
        assertTrue("no placement warning once the row fits: ${r.warningsEn}", r.warningsEn.none { it.contains("cannot be placed") })
    }

    @Test
    fun theEcpLaneHoldsTheRowToTheRecordedClauseNotTwentyFiveMillimetres() {
        // ECP 203-2025 7-3-3-1: the clear distance is the greater of the largest bar diameter, the equivalent bundle
        // diameter and 1.5 x the nominal maximum aggregate. With the app's 20 mm aggregate that is 30 mm for dia20 - not
        // the 25 mm of the design reference, which understates the clause. The clause is recorded at ECPFooting.kt:423-429
        // and was not re-read from the print for this patch, so the number and the aggregate it rests on are both printed.
        val top = ECPStrapFooting().design(medium).strapBeam.topReinforcement
        assertEquals(30.0, top.minClearSpacingMm, 1e-9)
        assertEquals(9, top.numberOfBars)
        assertEquals(6.75, top.clearSpacingMm, 0.1)
        assertFalse(top.placeable)
        val why = top.placementProblem ?: ""
        assertTrue("the clause is named: $why", why.contains("7-3-3-1"))
        assertTrue("the assumed aggregate is named: $why", why.contains("20 mm nominal maximum aggregate assumed"))
        assertTrue(
            "the ECP remedy names the diameter that fits: $why",
            why.contains("Ø32 would place 4 bars")
        )
    }

    @Test
    fun theFootingPadsKeepTheirSelectionAndArePlacedInsideTheCover() {
        // The placement check runs on the pads too and must change nothing there: case 0, footing 1 is 2550 mm wide with
        // 18 dia16 at 141.7 mm on centres, usable 2550 - 2 x 75 = 2400, clear (2400 - 288)/17 = 124.2 mm.
        val bar = ACIStrapFooting().design(hand).footing1.reinforcement
        assertEquals(18, bar.numberOfBars)
        assertEquals(141.7, bar.spacing, 0.1)
        assertEquals(2400.0, bar.usableWidthMm, 1e-9)
        assertEquals(124.2, bar.clearSpacingMm, 0.2)
        assertTrue(bar.placeable)
        assertTrue(bar.isSafe)
    }
}
