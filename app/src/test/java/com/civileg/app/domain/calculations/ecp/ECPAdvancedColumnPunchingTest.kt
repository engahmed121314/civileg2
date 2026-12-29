package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.ColumnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 Eq 4-46 (printed pp.4-27, 4-28): qcup = least of
 * (a) 0.8 ls (alpha d/b0 + 0.2) sqrt(fcu/gc), (b) 0.316 ls (0.5 + a/b) sqrt(fcu/gc), (c) 0.316 ls sqrt(fcu/gc), max 1.70 MPa,
 * ls = min(1, (1000/d)^0.25), alpha 2 for a corner column.
 *
 * The case is the corner value the engine used to hardcode, so every number below is unchanged: the placement is
 * stated now instead of assumed, and it is a CORNER column standing 200 mm from both free edges. That distance is
 * beyond d/2 = 85 mm, so the critical perimeter is the full four-sided one (2280 mm) and only alpha changes the
 * answer. This test's point is the Eq 4-46 capacity, not the position; the position itself is pinned by
 * ColumnPositionPunchingTest.
 * Hand case: column 400 x 400, slab 200 mm entered on the page, fcu 25. The depth is the slab less this design's own
 * cover (ECPAdvancedColumn.COVER = 40 mm, the same cover the column's own bars are placed at) less half a Dia 20 bar:
 * d = 200 - 40 - 10 = 150 mm. Before this the check used an invented 20 mm cover, d = 170, and printed a capacity
 * 22 per cent higher than the section it describes; the slab's cover is now read from the design, and the half bar,
 * which is not this design's, is named on the card rather than assumed in the code.
 * b0 = 2 x 800 + 4 x 150 = 2200 mm, ls = 1 (1.607 capped), sqrt(25/1.5) = 4.0825.
 * qa = 0.8 x (2 x 150/2200 + 0.2) x 4.0825 = 1.099, qb = 1.935, qc = 1.290 -> q = 1.099 MPa,
 * capacity 1.099 x 2200 x 150 / 1000 = 362.52 kN.
 * Before: capacity 0.316 x 5 / 1.5 = 1.053 MPa (408.3 kN) and the load was multiplied by an unsourced 0.90.
 * Pu = 370 kN: stress 370000 / (2200 x 150) = 1.121 MPa > 1.099 fails (before: 0.9 x 1.161 = 1.045 < 1.053 passed).
 */
class ECPAdvancedColumnPunchingTest {
    private val col = ECPAdvancedColumn()
    private val type = ColumnType.Rectangular(400.0, 400.0)

    /** The corner column this case has always been: alpha 2, and far enough from the free edges to keep bo whole. */
    private val cornerFar = ColumnPlacement(ColumnPosition.CORNER, 200.0)

    /** The slab the page collects. Passing it is the point: the check no longer has a slab of its own. */
    private val slabMm = 200.0

    @Test fun `capacity follows Eq 4-46 least of the three`() {
        val r = col.checkPunching(type, 100.0, 25.0, false, cornerFar, footingDepth = slabMm)
        assertEquals(2200.0, r.criticalPerimeter, 1e-6)
        assertEquals(362.52, r.capacity, 0.2)
        assertTrue(r.isSafe)
        // The depth is the entered slab less the design's own cover less half a Dia 20 bar, and the card says so.
        val d = slabMm - ECPAdvancedColumn.COVER - 10.0
        assertEquals("d follows from the entered slab, not from a default", 2200.0, 2 * 800 + 4 * d, 1e-9)
        assertTrue(r.note!!.contains("200 mm"))
        assertTrue(r.note!!.contains("40 mm"))
    }

    @Test fun `applied load is not reduced by an unsourced factor`() {
        assertFalse(col.checkPunching(type, 370.0, 25.0, false, cornerFar, footingDepth = slabMm).isSafe)
        // 360000 / (2200 x 150) = 1.091 <= 1.099
        assertTrue(col.checkPunching(type, 360.0, 25.0, false, cornerFar, footingDepth = slabMm).isSafe)
    }
}
