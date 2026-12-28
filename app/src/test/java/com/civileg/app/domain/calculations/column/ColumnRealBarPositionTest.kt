package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The column moment capacity is computed from the bars at their layout positions (the perimeter rule of the column
 * drawing), not from half of the steel on each face. assessmentComplete is set by that computation only.
 */
class ColumnRealBarPositionTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))
    private val barArea = Math.PI * 16 * 16 / 4

    @Test fun `8 bars in 300 x 300 are rows of 3, 2 and 3 bars at 58, 150 and 242 mm`() {
        // inset = cover 40 + tie 10 + bar 16 / 2 = 58; of the 4 bars beyond the corners the first pair goes to the
        // horizontal faces and the second pair to the vertical faces (equal spacing tie goes to the horizontal faces)
        val p = ColumnBarPlacement.rectangular(300.0, 300.0, 40.0, 10.0, 16.0, 8)
        assertTrue(p.placed)
        assertEquals(1, p.perHorizontalFace)
        assertEquals(1, p.perVerticalFace)
        val rows = ColumnBarPlacement.rows(p.points!!.map { it.second }, barArea)
        assertEquals(listOf(58.0, 150.0, 242.0), rows.map { it.first })
        assertEquals(3 * barArea, rows[0].second, 1e-9)
        assertEquals(2 * barArea, rows[1].second, 1e-9)
        assertEquals(3 * barArea, rows[2].second, 1e-9)
    }

    @Test fun `an odd count puts the extra bar on the bottom face, all bars are placed`() {
        val p = ColumnBarPlacement.rectangular(300.0, 300.0, 40.0, 10.0, 16.0, 9)
        assertTrue(p.placed)
        assertEquals(9, p.points!!.size)
    }

    @Test fun `fewer than four bars or bars that do not fit are not placed and say why`() {
        val few = ColumnBarPlacement.rectangular(300.0, 300.0, 40.0, 10.0, 16.0, 3)
        assertFalse(few.placed)
        assertNotNull(few.reason)
        val tight = ColumnBarPlacement.rectangular(100.0, 300.0, 40.0, 10.0, 16.0, 8)
        assertFalse(tight.placed)
        assertTrue(tight.reason!!.contains("do not fit"))
    }

    @Test fun `ECP 300 x 300 with 8 D16, Pu 500 kN, Mx 60 kN m has the placed capacity of the hand case and is complete`() {
        // Hand case (script port of the placed model): fcu 25, fy 420, rows 3 A at 58, 2 A at 150, 3 A at 242 mm, A = 201.06 mm2.
        // e = 120 mm, t = 300, e/t = 0.4, Eq 3-16 brace 1.0333: gamma_c 1.55, gamma_s 1.1883.
        // Capacity with the bars at their positions 70.07 kN.m; the half-steel-per-face model gave 82.16 kN.m, 17 % more.
        val r = engine.designColumn(
            width = 300.0, depth = 300.0, pu = 500.0, mx = 60.0, my = 0.0, fcu = 25.0, fy = 420.0,
            code = DesignCode.ECP, clearHeight = 3000.0, preferredDiameter = 16, autoOptimize = false,
            manualNumBars = 8, autoIncludeSelfWeight = false
        )
        assertEquals(10, r.stirrups.diameter)
        assertEquals(8, r.reinforcement.numBars)
        assertEquals(70.07, r.mxCapacity, 0.4)
        assertTrue(r.assessmentComplete)
        assertTrue(r.momentBasisNote!!.contains("layout positions"))
    }

    @Test fun `a circular section is placed on its ring, and the note says so`() {
        val r = engine.designColumn(
            width = 400.0, depth = 400.0, pu = 500.0, mx = 40.0, my = 0.0, fcu = 25.0, fy = 420.0,
            code = DesignCode.ECP, isCircular = true, clearHeight = 3000.0, autoIncludeSelfWeight = false
        )
        // The bars are on the ring, so the capacity is formed on their real positions and the assessment is complete.
        assertTrue(r.assessmentComplete)
        assertTrue("the basis names the ring: ${r.momentBasisNote}", r.momentBasisNote!!.contains("ring"))
        assertFalse(
            "and does not fall back to half the steel on each face: ${r.momentBasisNote}",
            r.momentBasisNote!!.contains("Half of the steel")
        )
        assertFalse(r.warnings.any { it.startsWith("Moment capacity is not computed at the real bar positions") })
    }
}

