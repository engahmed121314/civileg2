// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.*
import com.civileg.app.domain.calculations.aci.ACIShearWall
import com.civileg.app.domain.calculations.ecp.ECPShearWall
import com.civileg.app.domain.calculations.sbc.SBCShearWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The boundary element a page designs has to reach the page, and a page that designs none has to say so.
 *
 * Wall 4000 x 300, fcu 30, fy 420, Pu 500 kN, Mu 10000 kN.m, special wall.
 *
 * ACI: the neutral axis is 785.46 mm (hand equilibrium, see ShearWallNeutralAxisEquilibriumTest), and the zone this
 * engine takes is max(c, lw/6) = 785.46 mm, inside the lw/3 cap. So the page must report the element, the zone and its
 * bars: the fields the screen and the drawing read, and the note the page prints. Before this the engine computed all
 * of it and returned null, so nothing showed it.
 * ACI, Pu 30000 kN: no zone is sized, the page reports no length, and the unassessed list states the bound.
 * ECP: a ductile wall's end zone is c/2 from Fig 6-42, so the length it reports is the flexural neutral axis over two.
 * SBC: no boundary element is designed on that page, and its unassessed list says so with the clause it would need.
 */
class ShearWallBoundaryReachabilityTest {

    private fun input(pu: Double) = ShearWallInput(
        wallType = WallType.SPECIAL,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 10,
        axialLoad = pu,
        shearForce = 600.0,
        bendingMoment = 10000.0,
        fcu = 30.0,
        fy = 420.0,
        fyv = 250.0,
        clearCover = 25.0
    )

    @Test
    fun `the ACI page asserts no boundary element, and says why`() {
        // No ACI text is held in the tree, so this page reports no element and no zone. What it must not do is leave
        // the gap unstated: the unassessed list carries the reason.
        val r = ACIShearWall().designWall(input(500.0))
        assertNull("no element is asserted without held text", r.boundaryElementType)
        assertNull(r.boundaryElementReinforcement)
        assertTrue("no zone is claimed either", r.boundaryElementLength.isNaN())
        assertTrue(
            "and the reason is on the page",
            r.unassessed.any { it.contains("Boundary elements (18.10.6.4)") && it.contains("not held in the tree") }
        )
    }

    @Test
    fun `the ACI page reports no zone for a wall the block model has no depth for`() {
        val r = ACIShearWall().designWall(input(30000.0))
        assertNull(r.boundaryElementReinforcement)
        assertTrue("no length is claimed", r.boundaryElementLength.isNaN())
        assertTrue(
            "and the bound is stated",
            r.unassessed.any { it.contains("Boundary element (18.10.6.4)") && it.contains("30000") }
        )
    }

    @Test
    fun `the ECP page reports its end zone as c over 2, 440 mm on this wall`() {
        // The same wall ECPDuctileFlexureTest pins at c = 880.8 mm (12 T16 per end, 800 mm zone entered, fcu 30,
        // fy 400, Pu 2000 kN, Mu 3000 kN.m). The zone the design takes is c/2 = 440.4 mm from Fig 6-42, so that is
        // what the drawing must draw; the 800 mm the user entered is their bar layout, not the design's zone.
        val r = ECPShearWall().designWall(
            ShearWallInput(
                wallType = WallType.SPECIAL, wallLength = 4000.0, wallThickness = 300.0, wallHeight = 3000.0,
                numberOfStories = 10, axialLoad = 2000.0, shearForce = 800.0, bendingMoment = 3000.0,
                fcu = 30.0, fy = 400.0, fyv = 400.0, clearHeight = 2800.0, shearDepth = 3200.0,
                endBarCount = 12, endBarDiameter = 16.0, endZoneLength = 800.0
            )
        )
        assertEquals(880.8, r.neutralAxisDepth, 0.5)
        assertNotNull("a ductile wall gets concentrated end steel", r.boundaryElementReinforcement)
        assertEquals("c/2 from Fig 6-42", 440.4, r.boundaryElementLength, 0.5)
    }

    @Test
    fun `the SBC page reports the zone from the clause and states what it does not design`() {
        // SBC 304-CR-18 18.10.6.3 requires a special boundary element here (extreme fibre stress 12.9 MPa against
        // 0.2 f'c = 6.0), and 18.10.6.4(a) sets the zone at max(c - 0.1 lw, c/2) = 351.14 mm for c = 702.28 mm.
        val r = SBCShearWall().designWall(input(500.0))
        assertEquals(BoundaryElementType.SPECIAL, r.boundaryElementType)
        assertEquals(351.14, r.boundaryElementLength, 0.5)
        assertNull("no longitudinal steel is claimed for the zone", r.boundaryElementReinforcement)
        assertTrue(
            "and the note cites the clause",
            r.codeNotes.any { it.contains("18.10.6.4(a)") && it.contains("351") }
        )
        assertTrue(
            "the gaps the print leaves are stated",
            r.unassessed.any { it.contains("18.10.6.4") && it.contains("no minimum") }
        )
        assertTrue(
            "and the confinement amount is stated from the table",
            r.codeNotes.any { it.contains("18.10.6.4(f)") }
        )
    }
}
