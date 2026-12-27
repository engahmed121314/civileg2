package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.ecp.ECPRetainingWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The water table is an entered value, not something the app assumes.
 *
 * The geometry derived it as H + 1.0 m, which is below the base for every wall: the app designed every wall dry. On a
 * site with water that is not a conservative default, it is the wrong one - the thrust comes out low, the factors look
 * comfortable and the wall is under-designed, with nothing on the page to show that a water table was never considered.
 *
 * The page now asks for the depth and refuses to design without it. This pins the two halves that can be checked
 * without a device: the geometry carries the entered depth instead of the derived one, and a wall designed on that
 * depth is a different wall.
 */
class RetainingWallWaterTableEntryTest {

    @Test
    fun theEnteredDepthReplacesTheDerivedOne() {
        assertEquals("the entered depth is the one the design runs on", 2.0,
            RetainingWallDerivedGeometry.forHeight(4.0, 2.0).waterTableDepthM, 1e-9)
        assertEquals("a caller that says nothing keeps the old derived value", 5.0,
            RetainingWallDerivedGeometry.forHeight(4.0).waterTableDepthM, 1e-9)
    }

    @Test
    fun theSentenceSaysWhichOfTheTwoItIs() {
        val entered = RetainingWallDerivedGeometry.forHeight(4.0, 2.0).derived
            .first { it.key == RetainingWallDerivedGeometry.Key.WATER_TABLE_DEPTH }
        assertTrue("an entered depth must not be described as an assumption: " + entered.noteEn,
            entered.noteEn.contains("entered on the page"))
        val derived = RetainingWallDerivedGeometry.forHeight(4.0).derived
            .first { it.key == RetainingWallDerivedGeometry.Key.WATER_TABLE_DEPTH }
        assertTrue("and the derived one must still say it was assumed: " + derived.noteEn,
            derived.noteEn.contains("the app assumed"))
    }

    /**
     * The other half: the depth reaches the design. The same wall with water at 2.0 m is not the wall with water below
     * its base - the thrust grows and the factors fall - so a page that collected the depth and never passed it would
     * be caught here.
     */
    @Test
    fun aWallWithWaterInItIsNotTheSameWall() {
        fun design(depth: Double): RetainingWallResult {
            val g = RetainingWallDerivedGeometry.forHeight(4.0, depth)
            return ECPRetainingWall().designRetainingWall(
                RetainingWallInput(
                    wallHeight = 4.0,
                    stemBaseThickness = g.stemBaseThicknessM, stemTopThickness = g.stemTopThicknessM,
                    baseWidth = g.baseWidthM, baseThickness = g.baseThicknessM,
                    toeLength = g.toeLengthM, heelLength = g.heelLengthM,
                    soilDensity = 18.0, frictionAngle = 30.0, surchargeLoad = 10.0,
                    waterTableDepth = g.waterTableDepthM, fcu = 25.0, fy = 360.0, isCohesiveBackfill = false
                )
            )
        }
        val dry = design(5.0)
        val wet = design(2.0)
        assertTrue("water above the base must raise the thrust: " + wet.paTotal + " vs " + dry.paTotal,
            wet.paTotal > dry.paTotal)
        assertNotEquals("and the wall it designs must not be the dry wall", dry.overturningFS, wet.overturningFS, 1e-9)
    }
}
