package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIAdvancedColumn
import com.civileg.app.domain.entities.ColumnType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Table 22.6.5.2 read as printed: vc is the least of
 *   (a) 0.33 lambda sqrt(fc')
 *   (b) 0.17 (1 + 2/beta) lambda sqrt(fc')
 *   (c) 0.083 (2 + alpha_s d/bo) lambda sqrt(fc')
 * and the minimum is taken for every column position, because the position changes alpha_s (22.6.5.3) and never the
 * rows. Each case below is a hand number from those rows and names which row governs, because the least-of is what
 * hid the wrong coefficients: a row that comes out too low hides the row that governs, and a row that comes out too
 * high is never the minimum and so is never seen.
 *
 * fc' 30 MPa, lambda 1.0, phi 0.75 (21.2.1), and d = slabDepth - clearCover - 8 as the check computes it.
 *
 * 1. Square interior column 400 x 400, slabDepth 228, cover 20 so d 200, alpha_s 40:
 *    bo = 2 (400 + 200) + 2 (400 + 200) = 2400 mm, beta = 1.
 *    (a) 0.33 x 5.477226 = 1.8075
 *    (b) 0.17 x (1 + 2/1) x 5.477226 = 2.7934
 *    (c) 0.083 x (2 + 40 x 200 / 2400) x 5.477226 = 0.083 x 5.3333 x 5.477226 = 2.4246
 *    (a) governs: capacity = 0.75 x 1.8075 x 2400 x 200 / 1000 = 650.7 kN.
 *    Under the old expressions the minimum was the /12 row at 0.8033 MPa and 289.2 kN, so this case moved by 2.25x.
 *
 * 2. Elongated edge column 200 x 600, slabDepth 170, cover 20 so d 142, free edge 200 mm away so the full perimeter
 *    stands, alpha_s 30: bo = 2 (200 + 600) + 4 x 142 = 2168 mm, beta = 600 / 200 = 3.
 *    (a) 1.8075
 *    (b) 0.17 x (1 + 2/3) x 5.477226 = 1.5519
 *    (c) 0.083 x (2 + 30 x 142 / 2168) x 5.477226 = 1.8025
 *    (b) governs: capacity = 0.75 x 1.5519 x 2168 x 142 / 1000 = 358.3 kN.
 *    This is the case that fails loudly if row (b) goes back to 0.33: 0.33 x (1 + 2/3) x 5.477226 = 3.012 MPa is
 *    larger than (a), so the least-of would not catch it and the capacity would read 695 kN.
 *
 * 3. The same section as a corner column, alpha_s 20:
 *    (c) 0.083 x (2 + 20 x 142 / 2168) x 5.477226 = 1.5047 and it governs:
 *    capacity = 0.75 x 1.5047 x 2168 x 142 / 1000 = 347.4 kN.
 */
class ACIPunchingTable22652Test {

    private val aci = ACIAdvancedColumn()

    private fun capacity(
        width: Double,
        depth: Double,
        slabDepth: Double,
        placement: ColumnPlacement
    ): Double {
        val notes = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        // The slab's bar is entered, Dia 16, so d is slabDepth - cover - 8 mm as the hand arithmetic below computes it.
        // Blank, the check assumes a Dia 20 on every code now, and these cases would each be 2 mm shallower.
        return aci.checkPunchingShear(
            ColumnType.Rectangular(width, depth), 500.0, 30.0, slabDepth, 20.0, false, placement, warnings, notes,
            slabBarDiameterMm = 16.0
        ).capacity
    }

    @Test fun `square interior column takes row a and gives 650_7 kN`() {
        assertEquals(650.7, capacity(400.0, 400.0, 228.0, ColumnPlacement(ColumnPosition.INTERIOR)), 1.0)
    }

    @Test fun `elongated edge column takes row b and gives 358_3 kN`() {
        assertEquals(358.3, capacity(200.0, 600.0, 170.0, ColumnPlacement(ColumnPosition.EDGE, 200.0)), 1.0)
    }

    @Test fun `elongated corner column takes row c and gives 347_4 kN`() {
        assertEquals(347.4, capacity(200.0, 600.0, 170.0, ColumnPlacement(ColumnPosition.CORNER, 200.0)), 1.0)
    }
}
