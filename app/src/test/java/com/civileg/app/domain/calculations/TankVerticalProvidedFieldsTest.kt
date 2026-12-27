// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A circular tank wall provides two different sets of steel, and the result carries both.
 *
 * astProvided on that path is the hoop area over its two layers. The vertical steel the same page judges against clause
 * 6-5-2-2-1's four limits was computed and never exposed. It is carried out now as a per-face area and a two-face total.
 *
 * The case that made this worth fixing is the one where the two areas coincided: 3141.59 against 1570.80 was read for a
 * day as a units disagreement because on that input the hoop and the vertical were the same number. They are the same
 * number on ordinary circular tanks for a reason, and it is not an accident of the input: at t >= 350 mm the clause
 * 4-3-2-7 item 1 floor governs both directions, and over the two faces it is one area, so both faces take the same bar at
 * the same spacing. The pair separates only where one of the two design forces passes that floor - a wide tank for the
 * hoop, a tall wall for the vertical. So the test pins the equality with its floor inside that range, and pins the
 * separation on a tank past it.
 *
 * The fields are nullable on purpose: a design saved before they existed has no value in them, and absent must read as
 * "not recorded" rather than as a wall with no vertical steel.
 */
class TankVerticalProvidedFieldsTest {

    @Test
    fun `a circular wall carries its vertical steel beside the hoop area`() {
        val res = ECPTank().calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        val wall = res.wallReinforcement
        val perFace = wall.verticalProvidedPerFaceMm2
        val total = wall.verticalProvidedTotalMm2
        assertNotNull("the circular path records the vertical steel per face", perFace)
        assertNotNull("and over the two faces", total)
        assertEquals("the total is the two faces", 2.0 * perFace!!, total!!, 1e-9)
    }

    @Test
    fun `on an ordinary tank both areas are the same minimum steel`() {
        // 12 m diameter, 4.0 m wall, 3.5 m of water, fcu 35, fy 400: t = 350 mm, d = 307 mm.
        // Hoop tension T = 9.81 x 3.5 x 6 = 206.01 kN/m, so the hoop needs 206.01 x 1.40 x 1000 / (400/1.15) = 829.19
        // mm2/m in total, 414.6 on each of its two layers. The vertical moment M = 9.81 x 3.5^3 / 15 = 28.04 kN.m/m
        // needs 372.66 mm2/m.
        // Both are below the same clause 4-3-2-7 item 1 floor: rho at t = 350 mm is 0.20625% of b.t, 721.875 mm2/m on
        // each face, which is 1443.75 over the two. Both faces then take 10 mm at 100 mm = 785.40, and the hoop over two
        // layers is that same 1570.80. The two areas being equal here is the floor, not a defect and not a coincidence.
        val twelve = ECPTank().calculateTank(12000.0, 12000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        val wall = twelve.wallReinforcement
        assertEquals("hoop over two layers, 10 mm at 100 mm", 1570.7963267948967, wall.astProvided, 1e-9)
        assertEquals(
            "the vertical over two faces sits on the same floor",
            1570.7963267948967, wall.verticalProvidedTotalMm2!!, 1e-9
        )
    }

    @Test
    fun `past the floor the hoop governs and the two areas separate`() {
        // Same wall, water depth, grade and thickness as the tank above; only the diameter changes, 12 m to 24 m. The hoop
        // tension doubles with the radius to 412.02 kN/m and needs 1658.38 mm2/m in total, 829.19 on each layer, past the
        // 1443.75 floor, so the hoop is designed and the vertical stays on the floor: 12 mm at 120 mm over the two layers
        // = 1884.96 against the vertical's unchanged 1570.80. This is the case that shows astProvided is the hoop area.
        val wide = ECPTank().calculateTank(24000.0, 24000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        val wall = wide.wallReinforcement
        val vertical = wall.verticalProvidedTotalMm2
        assertNotNull("the circular path records the vertical steel over the two faces", vertical)
        assertEquals("hoop over two layers, 12 mm at 120 mm", 1884.955592153876, wall.astProvided, 1e-9)
        assertEquals("the vertical stays on the 4-3-2-7 floor", 1570.7963267948967, vertical!!, 1e-9)
    }

    @Test
    fun `a rectangular wall records no vertical pair`() {
        val res = ECPTank().calculateTank(4000.0, 3000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        assertNull(res.wallReinforcement.verticalProvidedPerFaceMm2)
        assertNull(res.wallReinforcement.verticalProvidedTotalMm2)
    }
}
