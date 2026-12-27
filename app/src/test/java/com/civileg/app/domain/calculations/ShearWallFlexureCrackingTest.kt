// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.ecp.ECPShearWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * ECP 203 6-8-3-4 (ج): the ultimate flexural capacity of a shear wall section must not be
 * less than the larger of the section's cracking resistance or the ultimate moments applied to it.
 *
 * Mcr is Eq 4-71-a with fctr from Eq 4-71-b/c: 0.6 sqrt(fcu) for fy up to 500 N/mm2 and
 * 0.37 sqrt(fcu) above. Both branches are checked here against arithmetic done from the print, not from the
 * constant the tree already carried.
 */
class ShearWallFlexureCrackingTest {

    private fun wall(
        bendingMoment: Double = 3000.0,
        fy: Double = 400.0,
        fcu: Double = 30.0,
        wallType: WallType = WallType.SPECIAL
    ) = ShearWallInput(
        wallType = wallType,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 10,
        axialLoad = 5000.0,
        shearForce = 800.0,
        bendingMoment = bendingMoment,
        fcu = fcu,
        fy = fy,
        fyv = 250.0,
        clearCover = 25.0,
        // The flexure of a ductile wall runs on the end-zone bars, so Mn exists only when they are entered.
        endZoneLength = 800.0,
        endBarCount = 6,
        endBarDiameter = 16.0
    )

    /** Eq 4-71-a with the rectangular section the flexure solves: fctr bw Lw^3/12 / (Lw/2), in kN.m. */
    private fun mcrKnm(fcu: Double, fy: Double, bw: Double = 300.0, lw: Double = 4000.0): Double {
        val fctr = if (fy <= 500.0) 0.6 * sqrt(fcu) else 0.37 * sqrt(fcu)
        val ig = bw * lw * lw * lw / 12.0
        return fctr * ig / (lw / 2.0) / 1e6
    }

    private fun row(res: com.civileg.app.domain.ShearWallResult) =
        res.safetyChecks.firstOrNull { it.name.contains("6-8-3-4") }

    @Test
    fun theCrackingResistanceIsComparedWhenTheEnteredMomentIsSmaller() {
        // 0.6 sqrt(30) = 3.29 N/mm2 on a 300 x 4000 section gives Mcr = 2629 kN.m, far above a 0.1 kN.m moment.
        val res = ECPShearWall().designWall(wall(bendingMoment = 0.1))
        val r = row(res)
        assertNotNull("the check runs: ${res.safetyChecks.map { it.name }}", r)
        assertEquals(mcrKnm(30.0, 400.0), r!!.limit, 1.0)
        assertTrue("the note says the cracking resistance governed: ${res.codeNotes}",
            res.codeNotes.any { it.contains("the cracking resistance governs") })
    }

    @Test
    fun theEnteredMomentIsComparedWhenItIsLargerAndTheSheetSaysItIsTheEngineersValue() {
        // A moment above both Mcr and the section's capacity: the entered moment is then the term compared against,
        // the row fails, and the note must say that moment is the engineer's demand rather than one the app derived.
        // The capacity does not depend on the entered moment, so half again the capacity is above it by construction.
        val capacity = ECPShearWall().designWall(wall(bendingMoment = 3000.0)).momentCapacity
        val applied = capacity * 1.5
        val res = ECPShearWall().designWall(wall(bendingMoment = applied))
        val r = row(res)
        assertNotNull(r)
        assertEquals(applied, r!!.limit, 1e-6)
        assertFalse("Mn below the entered moment fails the clause", r.isSafe)
        assertTrue("the note names the governing term and whose value it is: ${res.codeNotes}",
            res.codeNotes.any { it.contains("entered by the engineer governs") && it.contains("not one this app derived") })
    }

    @Test
    fun aGradeAboveFiveHundredTakesTheOtherBranchOfEquationFourSevenOne() {
        // Eq 4-71-c: 0.37 sqrt(fcu) above fy 500, so Mcr is 1621 kN.m rather than 2629.
        val res = ECPShearWall().designWall(wall(bendingMoment = 0.1, fy = 520.0))
        val r = row(res)
        assertNotNull(r)
        assertEquals(mcrKnm(30.0, 520.0), r!!.limit, 1.0)
        assertTrue("the two branches differ by the ratio of their coefficients",
            mcrKnm(30.0, 520.0) < mcrKnm(30.0, 400.0))
    }

    @Test
    fun theCheckIsDuctileWallOnlyBecauseSectionSixEightThreeIs() {
        // 6-8-3-1 limits the section to ductile walls; an ordinary wall is designed by 6-5 and gets no row here.
        val res = ECPShearWall().designWall(wall(wallType = WallType.ORDINARY))
        assertNull(row(res))
    }

    @Test
    fun theRowComparesTheEnginesOwnCapacity() {
        val res = ECPShearWall().designWall(wall(bendingMoment = 9000.0))
        val r = row(res)
        assertNotNull(r)
        assertEquals("the provided side is the Mn the result reports", res.momentCapacity, r!!.value, 1e-6)
    }
}
