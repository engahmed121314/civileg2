// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
 * Section 300 x 600, fcu 30, slab depth 200 mm so d = 200 - 20 - 10 = 170 mm and d/2 = 85 mm.
 *
 * The factor is the point of the change. ECP used to hardcode alpha = 2.0 (the corner value) for every column,
 * which under-read the capacity of an interior column; ACI and SBC hardcoded alpha_s = 40.0 (the interior value),
 * which over-read the capacity of an edge or corner column.
 *
 * Hand values, 300 x 600 at fcu 30, d 170, full perimeter bo = 2 (300 + 600) + 4 x 170 = 2480 mm:
 *  - ECP qcup: alpha 4 -> 1.4132 N/mm2 (the 0.316 sqrt(fcu/gc) term governs), alpha 2 -> 1.2060, alpha 3 ->
 *    1.4132 (still governed by the 0.316 term). Capacity kN = qcup x bo x d / 1000: interior 595.8, corner 508.5.
 *  - ACI takes d = slabDepth - clearCover - 8 = 170 - 20 - 8 = 142 mm, so bo = 1800 + 4 x 142 = 2368 mm.
 *    beta = 600 / 300 = 2. Table 22.6.5.2 rows: (a) 0.33 sqrt(30) = 1.8075,
 *    (b) 0.17 (1 + 2/beta) sqrt(30) = 1.8623, (c) 0.083 (2 + alpha_s d / bo) sqrt(30): alpha_s 40 -> 1.9997,
 *    30 -> 1.7271, 20 -> 1.4544. The least-of governs, so alpha_s 40 takes (a) and alpha_s 30 and 20 take (c).
 *    phi = 0.75, so phi vc bo d / 1000 is 455.8, 435.5 and 366.8 kN.
 *    These three read 167.1, 144.3 and 121.5 kN while rows (b) and (c) were built from 0.33; those numbers were only
 *    right under that reading and have moved with it.
 *  - Truncation, e = 50 mm within d/2: edge bo = 2 x 300 + 600 + 2 x 170 + 2 x 50 = 1640 mm,
 *    corner bo = 300 + 600 + 170 + 2 x 50 = 1170 mm. At e = 85 mm = d/2 the three-sided perimeter
 *    2 x 300 + 600 + 3 x 170 = 1710 mm stands, which is the minimum bo. At e = 200 mm the d/2 outline no longer
 *    reaches the free edge, so the full 2480 mm stands.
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
            columnPlacement = placement
        ).punchingCheck!!

    private fun aciPunching(placement: ColumnPlacement, pu: Double = 500.0): Double {
        val notes = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        return aci.checkPunchingShear(section, pu, 30.0, 170.0, 20.0, false, placement, warnings, notes).capacity
    }

    @Test fun `ECP interior takes alpha 4 and the capacity is 595_8 kN`() {
        val r = ecpPunching(ColumnPlacement(ColumnPosition.INTERIOR))
        assertEquals(2480.0, r.criticalPerimeter, 1e-6)
        assertEquals(595.8, r.capacity, 1.0)
        assertTrue(r.assessed)
    }

    @Test fun `ECP corner takes alpha 2 and the capacity is 508_5 kN`() {
        val r = ecpPunching(ColumnPlacement(ColumnPosition.CORNER, 200.0))
        assertEquals(2480.0, r.criticalPerimeter, 1e-6)
        assertEquals(508.5, r.capacity, 1.0)
    }

    @Test fun `ECP edge 50 mm from the free edge truncates the perimeter to 1640 mm and gives 394_0 kN`() {
        val r = ecpPunching(ColumnPlacement(ColumnPosition.EDGE, 50.0))
        assertEquals(1640.0, r.criticalPerimeter, 1e-6)
        assertEquals(394.0, r.capacity, 1.0)
        assertNotNull("the truncation and its assumption are stated on the row", r.note)
        assertTrue(r.note!!.contains("shorter side"))
    }

    @Test fun `ECP corner 50 mm from both free edges truncates the perimeter to 1170 mm and gives 281_1 kN`() {
        val r = ecpPunching(ColumnPlacement(ColumnPosition.CORNER, 50.0))
        assertEquals(1170.0, r.criticalPerimeter, 1e-6)
        assertEquals(281.1, r.capacity, 1.0)
    }

    @Test fun `an edge 200 mm away is beyond d over 2 so the full perimeter stands`() {
        val r = ecpPunching(ColumnPlacement(ColumnPosition.EDGE, 200.0))
        assertEquals(2480.0, r.criticalPerimeter, 1e-6)
        assertEquals(595.8, r.capacity, 1.0)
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
