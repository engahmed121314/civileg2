package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam sheet's link cut length, pinned by hand rather than by whatever the engine says.
 *
 * The sheet prints this number in its reinforcement review table, so the arithmetic is pinned here with the working
 * beside it: a pin that moves without a reason in the print is the signal that the rows changed.
 */
class BarShapeGeometryTest {

    @Test
    fun `closed link cut length, the beam sheet's own numbers`() {
        // b 250, h 500, cover 50, link phi 8: outside dimensions 150 x 400.
        //   bend diameter = 4 x 8 = 32 (SBC 304 / ACI 318 Table 25.3.2, Dia 10 to Dia 16 row)
        //   centreline radius R = 32/2 + 8/2 = 20
        //   perimeter = 2 (150 - 8) + 2 (400 - 8) = 284 + 784 = 1068
        //   four corners = 4 (2R - (pi/2) R) = 4 (40 - 31.4159) = 34.3363 off
        //   two 135 degree hooks = 2 ((3 pi / 4) R + max(6 x 8, 75)) = 2 (47.1239 + 75) = 244.2478 on
        //   cut = 1068 - 34.3363 + 244.2478 = 1277.9115
        assertEquals(1277.9115, BarShapeGeometry.closedLinkCutMm(150.0, 400.0, 8.0), 0.001)

        // Same section with a phi 10 link: bend 4 x 10 = 40, R = 40/2 + 10/2 = 25, and the perimeter is measured to
        //   the centreline of THIS bar, so it is 2 (150 - 10) + 2 (400 - 10) = 280 + 780 = 1060,
        //   corners = 4 (50 - 39.2699) = 42.9204 off, hooks = 2 (58.9049 + 75) = 267.8097 on,
        //   cut = 1060 - 42.9204 + 267.8097 = 1284.8894.
        assertEquals(1284.8894, BarShapeGeometry.closedLinkCutMm(150.0, 400.0, 10.0), 0.001)

        // Negative control: the flat max(10 db, 100 mm) tail this replaced would give 2 (150 + 400) + 200 = 1300 for
        // the phi 8 link with no corner taken off at all. If the pin above ever drifts back to that shape, this fails.
        assertTrue(BarShapeGeometry.closedLinkCutMm(150.0, 400.0, 8.0) < 1300.0)
    }

    @Test
    fun `the corner deduction is the geometry of the printed bend diameter`() {
        // At 90 degrees: 2R - (pi/2) R. R = 20 gives 40 - 31.41593 = 8.58407.
        assertEquals(8.58407, BarShapeGeometry.cornerDeductionMm(32.0, 8.0, 90.0), 1e-5)
        // At 135 degrees: 2 R tan(67.5) - (3 pi/4) R = 96.5685 - 47.1239 = 49.4446 for the same R. The deduction is
        // larger than at 90 degrees because the legs meet further from the arc, which is why the link's hooks add
        // their arc and tail without a corner deduction: their legs are drawn as tails, not as centreline legs.
        assertEquals(49.44465, BarShapeGeometry.cornerDeductionMm(32.0, 8.0, 135.0), 1e-5)
        // The arc the corner gives back, same R and angle.
        assertEquals(47.12389, BarShapeGeometry.arcMm(32.0, 8.0, 135.0), 1e-5)
    }
}
