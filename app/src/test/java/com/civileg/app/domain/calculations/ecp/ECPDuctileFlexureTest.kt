// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.ShearWallVerdict
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A ductile wall's flexure runs on the end-zone bars the user enters (6-8-3-3-3), never on a supplied default.
 * Hand check, 4000 x 300, fcu 30, fy 400, Pu 2000 kN, d and hu entered, 12 T16 per end over an 800 mm zone from
 * cover 25: six stations per end at 25, 175, 325, 475, 625, 775 mm mirrored, 402.1 mm2 per station, plus the
 * 40 T10 minimum distributed bars; strain compatibility with the 0.67 fcu / 1.5 block gives c = 880.8 mm and
 * Mn = 7800.6 kN.m. The same wall without the end-zone bars cannot run the flexure at all.
 */
class ECPDuctileFlexureTest {
    private val engine = ECPShearWall()
    private val base = ShearWallInput(
        wallType = WallType.SPECIAL, wallLength = 4000.0, wallThickness = 300.0, wallHeight = 3000.0,
        numberOfStories = 10, axialLoad = 2000.0, shearForce = 800.0, bendingMoment = 3000.0,
        fcu = 30.0, fy = 400.0, fyv = 400.0, clearHeight = 2800.0, shearDepth = 3200.0
    )
    private val entered = base.copy(endBarCount = 12, endBarDiameter = 16.0, endZoneLength = 800.0)

    @Test
    fun enteredEndBarsRunTheFlexure() {
        val r = engine.designWall(entered)
        assertEquals(880.8, r.neutralAxisDepth, 0.5)
        assertEquals(7800.6, r.momentCapacity, 1.0)
        assertTrue(r.flexuralOk)
        assertTrue("nothing left open", r.unassessed.isEmpty())
        assertEquals(ShearWallVerdict.PASS, r.verdict)
    }

    @Test
    fun withoutThemTheFlexureIsNotComputedAndSaysWhy() {
        val r = engine.designWall(base)
        assertEquals(ShearWallVerdict.INCOMPLETE, r.verdict)
        assertTrue(r.unassessed.any { it.startsWith("Flexure capacity: ductile wall: the end-zone bars are not entered") })
        assertFalse(r.flexuralOk)
    }

    @Test
    fun aPartEnteredArrangementDoesNotRunEither() {
        for (i in listOf(
            base.copy(endBarCount = 12, endBarDiameter = 16.0),                       // no zone length
            base.copy(endBarCount = 12, endZoneLength = 800.0),                       // no diameter
            base.copy(endBarDiameter = 16.0, endZoneLength = 800.0),                  // no count
            entered.copy(endZoneLength = 40.0),                                       // zone inside the cover
            entered.copy(endZoneLength = 2500.0),                                     // zone past half the wall
            entered.copy(endBarCount = 1)                                             // fewer than two per end
        )) {
            val r = engine.designWall(i)
            assertTrue("${i.endBarCount}/${i.endBarDiameter}/${i.endZoneLength}", r.unassessed.any { it.startsWith("Flexure capacity: ductile wall") })
        }
    }

    @Test
    fun theEnteredBarsAreTheRowThePagePrints() {
        // 12 T16 = 2412.7 mm2 against 0.2 % x 4000 x 300 = 2400 mm2 per end (6-8-3-3-3 c), and the row prints them,
        // not the bars the engine would have suggested.
        val r = engine.designWall(entered.copy(endBarCount = 8, endBarDiameter = 20.0))
        assertEquals(8, r.boundaryElementReinforcement!!.bars)
        assertEquals(20, r.boundaryElementReinforcement!!.diameter)
        assertEquals(8 * Math.PI * 20 * 20 / 4.0, r.boundaryElementReinforcement!!.providedArea, 1e-6)
        assertFalse("8 T20 = 2513 is still above the 2400 floor", !r.boundaryElementReinforcement!!.let { it.providedArea >= it.requiredArea })
    }
}
