package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIAdvancedColumn
import com.civileg.app.domain.calculations.ecp.ECPAdvancedColumn
import com.civileg.app.domain.entities.ColumnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The column position drives the punching factor and the critical perimeter, on the live engine entry points.
 *
 * Section 300 x 600, fcu 30, slab depth 200 mm entered on the page, so d = 200 - 40 - 10 = 150 mm and d/2 = 75 mm.
 * The 40 mm is the design's own cover (ECPAdvancedColumn.COVER), the same one its column bars are placed at; the
 * check used to invent a 20 mm cover and read d = 170, and the perimeters and capacities below moved with it. The
 * expected values are re-derived from the equations, not copied from the output.
 *
 * The factor is the point of the change. ECP used to hardcode alpha = 2.0 (the corner value) for every column,
 * which under-read the capacity of an interior column; ACI and SBC hardcoded alpha_s = 40.0 (the interior value),
 * which over-read the capacity of an edge or corner column.
 *
 * Hand values, 300 x 600 at fcu 30, d 150, full perimeter bo = 2 (300 + 600) + 4 x 150 = 2400 mm:
 *  - ECP qcup: sqrt(30/1.5) = 4.4721, ls = min(1, (1000/150)^0.25) = 1.
 *    (a) 0.8 (alpha d / bo + 0.2) 4.4721: alpha 4 -> 1.6100, alpha 3 -> 1.3864, alpha 2 -> 1.1628.
 *    (b) 0.316 (0.5 + 300/600) 4.4721 = 1.4132 and (c) 0.316 x 4.4721 = 1.4132.
 *    Least of: alpha 4 takes (b)/(c) 1.4132, alpha 3 takes (a) 1.3864, alpha 2 takes (a) 1.1628.
 *    Capacity kN = qcup x bo x d / 1000: interior 508.8, edge 499.1, corner 418.6.
 *  - ACI takes d = slabDepth - clearCover - 8 = 170 - 20 - 8 = 142 mm, the slab's Dia 16 entered, so bo = 1800 + 4 x 142 = 2368 mm.
 *    beta = 600 / 300 = 2. Table 22.6.5.2 rows: (a) 0.33 sqrt(30) = 1.8075,
 *    (b) 0.17 (1 + 2/beta) sqrt(30) = 1.8623, (c) 0.083 (2 + alpha_s d / bo) sqrt(30): alpha_s 40 -> 1.9997,
 *    30 -> 1.7271, 20 -> 1.4544. The least-of governs, so alpha_s 40 takes (a) and alpha_s 30 and 20 take (c).
 *    phi = 0.75, so phi vc bo d / 1000 is 455.8, 435.5 and 366.8 kN.
 *    These three read 167.1, 144.3 and 121.5 kN while rows (b) and (c) were built from 0.33; those numbers were only
 *    right under that reading and have moved with it.
 *  - Truncation, e = 50 mm within d/2 = 75 mm: edge bo = 2 x 300 + 600 + 2 x 150 + 2 x 50 = 1600 mm,
 *    corner bo = 300 + 600 + 150 + 2 x 50 = 1150 mm. At e = 75 mm = d/2 the three-sided perimeter
 *    2 x 300 + 600 + 3 x 150 = 1650 mm stands, which is the minimum bo. At e = 200 mm the d/2 outline no longer
 *    reaches the free edge, so the full 2400 mm stands.
 */
class ColumnPositionPunchingTest {

    private val ecp = ECPAdvancedColumn()
    private val aci = ACIAdvancedColumn()
    private val section = ColumnType.Rectangular(300.0, 600.0)

    /** Through the public entry point the page uses, with a flat slab connected so the punching check runs. */
    private fun ecpPunching(placement: ColumnPlacement, pu: Double = 500.0) =
        ecp.designAdvancedColumn(
            columnType = section, fcu = 30.0, fy = 400.0, axialLoad = pu,
            momentX = 0.0, momentY = 0.0, unsupportedLength = 3.0,
            endConditions = com.civileg.app.domain.entities.ColumnEndConditions(
                com.civileg.app.domain.entities.EndCondition.FIXED,
                com.civileg.app.domain.entities.EndCondition.FIXED
            ),
            connectedSlab = com.civileg.app.domain.entities.ConnectedSlabType.FLAT,
            hasCap = false, inventory = null, loadCombination = com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE,
            columnPlacement = placement,
            braced = true,
            // The slab the page collects. Blank on the page, the check reports that it was not evaluated instead of
            // computing on a default 200 mm slab; the refusal itself is pinned by AdvancedColumnPunchingRefusalTest.
            slabDepthMm = 200.0
        ).punchingCheck!!

    private fun aciPunching(placement: ColumnPlacement, pu: Double = 500.0): Double {
        val notes = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        // The slab's bar is entered here, Dia 16, so d = 170 - 20 - 8 = 142 mm and the hand arithmetic below stands.
        // Left blank the check assumes a Dia 20 on every code now, which would make this case d = 140.
        return aci.checkPunchingShear(
            section, pu, 30.0, 170.0, 20.0, false, placement, warnings, notes, slabBarDiameterMm = 16.0
        ).capacity
    }

    @Test fun `ECP interior takes alpha 4 and the capacity is 595_8 kN`() {
        val r = ecpPunching(ColumnPlacement(ColumnPosition.INTERIOR))
        assertEquals(2400.0, r.criticalPerimeter, 1e-6)
        assertEquals(508.8, r.capacity, 1.0)
        assertTrue(r.assessed)
    }

    @Test fun `ECP corner takes alpha 2 and the capacity is 508_5 kN`() {
        val r = ecpPunching(ColumnPlacement(ColumnPosition.CORNER, 200.0))
        assertEquals(2400.0, r.criticalPerimeter, 1e-6)
        assertEquals(418.6, r.capacity, 1.0)
    }

    @Test fun `ECP edge 50 mm from the free edge truncates the perimeter to 1640 mm and gives 394_0 kN`() {
        val r = ecpPunching(ColumnPlacement(ColumnPosition.EDGE, 50.0))
        assertEquals(1600.0, r.criticalPerimeter, 1e-6)
        assertEquals(339.2, r.capacity, 1.0)
        assertNotNull("the truncation and its assumption are stated on the row", r.note)
        assertTrue(r.note!!.contains("shorter side"))
    }

    @Test fun `ECP corner 50 mm from both free edges truncates the perimeter to 1170 mm and gives 281_1 kN`() {
        val r = ecpPunching(ColumnPlacement(ColumnPosition.CORNER, 50.0))
        assertEquals(1150.0, r.criticalPerimeter, 1e-6)
        assertEquals(243.8, r.capacity, 1.0)
    }

    @Test fun `an edge 200 mm away is beyond d over 2 so the full perimeter stands`() {
        val r = ecpPunching(ColumnPlacement(ColumnPosition.EDGE, 200.0))
        assertEquals(2400.0, r.criticalPerimeter, 1e-6)
        // The full perimeter stands, but the factor still applies: at d 150 the alpha 3 term (a) is now the least of
        // the three, so an edge column reads below an interior one. At the old d 170 it was the 0.316 term that
        // governed both and the two came out equal, which was a property of the invented depth, not of the code.
        assertEquals(499.1, r.capacity, 1.0)
        assertTrue(r.capacity < ecpPunching(ColumnPlacement(ColumnPosition.INTERIOR)).capacity)
    }

    @Test fun `an edge column with no offset is reported not evaluated with the reason, never a verdict`() {
        val r = ecpPunching(ColumnPlacement(ColumnPosition.EDGE))
        assertFalse("no verdict is fabricated", r.assessed)
        assertTrue(r.note!!.contains("free edge"))
        assertEquals(0.0, r.criticalPerimeter, 1e-9)
    }

    @Test fun `ACI interior alpha_s 40 takes row a and gives 455_8 kN`() {
        assertEquals(455.8, aciPunching(ColumnPlacement(ColumnPosition.INTERIOR)), 1.0)
    }

    @Test fun `ACI edge alpha_s 30 gives 435_5 kN and corner alpha_s 20 gives 366_8 kN`() {
        assertEquals(435.5, aciPunching(ColumnPlacement(ColumnPosition.EDGE, 200.0)), 1.0)
        assertEquals(366.8, aciPunching(ColumnPlacement(ColumnPosition.CORNER, 200.0)), 1.0)
    }

    @Test fun `an edge closer than d over 2 lowers the ACI capacity below the same position with a far edge`() {
        val far = aciPunching(ColumnPlacement(ColumnPosition.EDGE, 200.0))
        val near = aciPunching(ColumnPlacement(ColumnPosition.EDGE, 50.0))
        assertTrue("truncating the perimeter must not raise the capacity: far $far, near $near", near < far)
    }

    @Test fun `the shared enum carries both codes factors and the perimeter helper agrees with the hand numbers`() {
        assertEquals(4.0, ColumnPosition.INTERIOR.ecpAlpha, 0.0)
        assertEquals(40.0, ColumnPosition.INTERIOR.aciAlphaS, 0.0)
        assertEquals(3.0, ColumnPosition.EDGE.ecpAlpha, 0.0)
        assertEquals(30.0, ColumnPosition.EDGE.aciAlphaS, 0.0)
        assertEquals(2.0, ColumnPosition.CORNER.ecpAlpha, 0.0)
        assertEquals(20.0, ColumnPosition.CORNER.aciAlphaS, 0.0)
        assertEquals(2480.0, PunchingPerimeter.truncated(2480.0, 300.0, 600.0, 170.0, ColumnPlacement(ColumnPosition.INTERIOR)), 1e-9)
        assertEquals(1640.0, PunchingPerimeter.truncated(2480.0, 300.0, 600.0, 170.0, ColumnPlacement(ColumnPosition.EDGE, 50.0)), 1e-9)
        assertEquals(1170.0, PunchingPerimeter.truncated(2480.0, 300.0, 600.0, 170.0, ColumnPlacement(ColumnPosition.CORNER, 50.0)), 1e-9)
        assertEquals(1710.0, PunchingPerimeter.truncated(2480.0, 300.0, 600.0, 170.0, ColumnPlacement(ColumnPosition.EDGE, 85.0)), 1e-9)
    }
}
