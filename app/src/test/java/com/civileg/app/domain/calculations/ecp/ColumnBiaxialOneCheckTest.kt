package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.utils.ColumnMomentReview
import com.civileg.app.domain.entities.ColumnEndConditions
import com.civileg.app.domain.entities.ColumnPlacement
import com.civileg.app.domain.entities.ColumnPosition
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.ConnectedSlabType
import com.civileg.app.domain.entities.EndCondition
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One biaxial check for both column pages.
 *
 * The column page and the advanced page used to form Eq 6-47 from two capacity solvers, two bar idealisations, two
 * covers and two axial capacities, and the advanced page only ran it when both moments passed a 0.1 kN.m threshold
 * the code does not contain. These cases pin the three things that follow from forming it once: a circular section is
 * checked at all, its Po is the circle's own area rather than the square drawn around it, and the advanced page
 * reports a check without a threshold standing in for the neglect test.
 */
class ColumnBiaxialOneCheckTest {

    private val fcu = 30.0
    private val fy = 420.0
    private val steel = 2412.74 // twelve 16 mm bars

    private fun circle(puKn: Double = 2200.0, mxKn: Double = 120.0, myKn: Double = 60.0) =
        ColumnMomentReview.ecpSection(
            circular = true, widthMm = 600.0, depthMm = 600.0,
            astProvidedMm2 = steel, barDiameterMm = 16.0, numberOfBars = 12, tiesDiameterMm = 10.0,
            coverMm = 40.0, position = EcpColumnRules.Position.MIDDLE,
            fcu = fcu, fy = fy, puKn = puKn, mxKn = mxKn, myKn = myKn
        )

    @Test
    fun `a circular column is checked, and its bars are not placed on a rectangle perimeter`() {
        val c = circle()
        assertTrue("a circle has a biaxial verdict: ${c.review.basis}", c.review.assessed)
        assertNull("a circle's bars are not placed on a rectangle's perimeter", c.placement.points)
    }

    @Test
    fun `the exponent's Po is the circle's own area, not the square around it`() {
        // Eq 4-12-a at 0.35 x 30 on 282 743.34 mm2 of concrete and 0.67 x 420 on 2 412.74 mm2 of steel is
        // 3 622.42 kN; on the 360 000 mm2 square it is 4 433.61 kN. Po is a number a reader takes off the card, so
        // it is pinned.
        assertEquals("Eq 4-12-a on the circle", 3622.42, circle().axialCapacityKn, 0.5)
        val square = ColumnMomentReview.ecpSection(
            circular = false, widthMm = 600.0, depthMm = 600.0,
            astProvidedMm2 = steel, barDiameterMm = 16.0, numberOfBars = 12, tiesDiameterMm = 10.0,
            coverMm = 40.0, position = EcpColumnRules.Position.MIDDLE,
            fcu = fcu, fy = fy, puKn = 2200.0, mxKn = 120.0, myKn = 60.0
        )
        assertEquals("Eq 4-12-a on the 600 x 600 rectangle", 4433.61, square.axialCapacityKn, 0.5)
    }

    @Test
    fun `the exponent is the row the circle's ratio selects`() {
        // 2 200 / 3 622.42 = 0.607, Table 6-12-c's 1.25 row; on the square's 4 433.61 it would be 0.496 and the 1.20
        // row. The basis sentence carries the exponent the check was formed at.
        val c = circle()
        assertTrue("the printed exponent is the circle's: ${c.review.basis}",
            c.review.basis.contains("alpha_c = 1.25"))
        assertEquals(1.25, c.alpha, 1e-9)
    }

    private fun advanced(momentX: Double, momentY: Double) = ECPAdvancedColumn().designAdvancedColumn(
        columnType = ColumnType.Rectangular(400.0, 600.0), fcu = fcu, fy = fy, axialLoad = 1500.0,
        momentX = momentX, momentY = momentY, unsupportedLength = 3.0,
        endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.FLAT, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR), braced = true
    )

    @Test
    fun `the advanced page reports a check when a moment is under the old threshold`() {
        // 0.05 kN.m on one axis is under the 0.1 the page used to require, and it is not the code's neglect test: the
        // check is reported, and the neglect rule is what drops a moment that does not matter.
        val r = advanced(momentX = 0.05, momentY = 200.0)
        assertNotNull("a biaxial check is reported", r.biaxialCheck)
        assertTrue("and it is a formed check: ${r.biaxialCheck?.formula}", r.biaxialCheck!!.assessed)
    }
}
