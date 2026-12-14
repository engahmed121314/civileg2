package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.ShearWallVerdict
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * s0 is the clause's four-term minimum, and the tie it needs is a value the page can point at.
 *
 * 6-8-3-3-3 (د) refers the concentrated end bars to 6-8-2-3-2, whose item (ي) prints four limits: the bar-diameter
 * term, 24 x the tie diameter, half the smaller section dimension, and 150 mm. The engine applied three of them and
 * printed a spacing it called an upper bound, because the tie diameter was not an input. Now it is: the page prefills
 * the print's own minimum for a tie (a quarter of the largest longitudinal bar, not less than 8 mm, 6-4-7 item ح), the
 * field is overridable, and clearing it refuses the spacing instead of deriving one behind the user's back.
 */
class ECPWallTieSpacingTest {

    private fun wall(tieDiameter: Double? = null, cleared: Boolean = false, endBar: Double? = null) = ShearWallInput(
        wallType = WallType.SPECIAL,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 1,
        axialLoad = 1500.0,
        shearForce = 300.0,
        bendingMoment = 2000.0,
        fcu = 30.0,
        fy = 400.0,
        fyv = 250.0,
        clearCover = 25.0,
        clearHeight = 3000.0,
        shearDepth = 3200.0,
        endBarCount = if (endBar != null) 4 else null,
        endBarDiameter = endBar,
        endZoneLength = if (endBar != null) 400.0 else 0.0,
        tieDiameterMm = tieDiameter,
        tieDiameterCleared = cleared
    )

    @Test
    fun `the tie is carried on the result with the basis it was derived from`() {
        val res = ECPShearWall().designWall(wall())
        val tie = res.boundaryElementTieDiameterMm
        val s0 = res.boundaryElementTieSpacingMm
        assertNotNull("the page prints the tie, so the result must carry it", tie)
        assertNotNull("the spacing the design stands behind must be a value", s0)
        val largest = maxOf(res.boundaryElementReinforcement!!.diameter.toDouble(), res.verticalReinforcement.diameter.toDouble())
        assertEquals("a quarter of the largest longitudinal bar, not less than 8 mm (6-4-7 ح)", maxOf(largest / 4.0, 8.0), tie!!, 1e-9)
        assertNotNull("a derived diameter must say where it came from", res.boundaryElementTieBasis)
        // The four-term minimum, not the three-term one that stood here.
        val smaller = minOf(300.0, 300.0)
        val expected = minOf(8.0 * res.boundaryElementReinforcement.diameter, 24.0 * tie, smaller / 2.0, 150.0)
        assertEquals(expected, s0!!, 1e-9)
        assertEquals(expected.toInt(), res.boundaryElementReinforcement.spacing)
    }

    @Test
    fun `the 24 x tie diameter term is applied, not printed beside the spacing`() {
        // A tie small enough for the clause's own term to govern: 24 x 5 = 120 mm, under the 150 mm cap and under the
        // bar-diameter term. The engine that printed an upper bound returned 150 here.
        val res = ECPShearWall().designWall(wall(tieDiameter = 5.0))
        assertEquals(5.0, res.boundaryElementTieDiameterMm!!, 1e-9)
        assertEquals(120.0, res.boundaryElementTieSpacingMm!!, 1e-9)
        assertNull("an entered diameter is the user's, not a derived one", res.boundaryElementTieBasis)
    }

    @Test
    fun `a cleared tie diameter refuses the spacing and holds the verdict`() {
        val res = ECPShearWall().designWall(wall(cleared = true))
        assertNull("no tie diameter means no s0", res.boundaryElementTieSpacingMm)
        assertEquals("the row must not carry a spacing the design refused", 0, res.boundaryElementReinforcement!!.spacing)
        assertTrue(
            "the reason must name the missing input: ${res.unassessed}",
            res.unassessed.any { it.startsWith("Tie spacing s0") }
        )
        assertTrue("a refused s0 is not a pass", res.verdict != ShearWallVerdict.PASS)
    }
}
