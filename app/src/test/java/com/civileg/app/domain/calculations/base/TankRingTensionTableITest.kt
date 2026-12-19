package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ring-tension table, read off printed page 167 (scan PDF page 6) and its worked example on printed 164.
 *
 * The table's heights run from the free top: 0.0H at the top to 0.9H, and the base, 1.0H, is not one of its columns. The
 * worked example for H2/(D t) = 10 on printed 164 carries the base value as 0.000, which is what a fixed base does to the
 * ring: no radial movement, no ring tension.
 *
 * The largest coefficient in a row is the design value, and where it sits moves with H2/(D t): at the free top for the
 * stiffest wall the table prints, at 0.7H for the most slender. The code reads every printed height and takes the
 * largest, so both are inside what it does.
 */
class TankRingTensionTableITest {

    private val tol = 1e-9

    @Test
    fun `the printed heights are the free top to 0_9H and stop there`() {
        assertEquals(10, TankRingTension.heights.size)
        assertEquals(0.0, TankRingTension.heights.first(), tol)
        assertEquals(0.9, TankRingTension.heights.last(), tol)
        // No 1.0H column: the base is not in the table, so there is nothing there to read.
        assertTrue(TankRingTension.heights.none { it >= 1.0 })
    }

    @Test
    fun `each printed row's largest coefficient is the printed one, at the printed height`() {
        // H2/(D t) to the largest coefficient in that row and the height it sits at.
        val printed = listOf(
            Triple(0.4, 0.149, 0.0), Triple(0.8, 0.263, 0.0), Triple(1.2, 0.283, 0.0),
            Triple(1.6, 0.268, 0.1), Triple(2.0, 0.285, 0.3), Triple(3.0, 0.362, 0.5),
            Triple(4.0, 0.429, 0.5), Triple(5.0, 0.477, 0.5), Triple(6.0, 0.514, 0.6),
            Triple(8.0, 0.575, 0.6), Triple(10.0, 0.608, 0.6), Triple(12.0, 0.633, 0.7),
            Triple(14.0, 0.666, 0.7), Triple(16.0, 0.687, 0.7)
        )
        for ((parameter, coefficient, height) in printed) {
            assertEquals("coefficient at $parameter", coefficient, TankRingTension.coefficient(parameter)!!, 1e-9)
            assertEquals("height at $parameter", height, TankRingTension.governingHeight(parameter)!!, 1e-12)
        }
    }

    @Test
    fun `the chapter's worked example row is the table's row`() {
        // Printed 164, the example for H2/(D t) = 10, listed 0.0H to 1.0H: the 0.608 at 0.6H is the boxed value.
        val printed = listOf(
            -0.011, 0.098, 0.208, 0.323, 0.437, 0.542, 0.608, 0.589, 0.440, 0.179
        )
        val row = TankRingTension.coefficients(10.0)!!
        for (i in printed.indices) {
            assertEquals("at ${TankRingTension.heights[i]}H", printed[i], row[i], 1e-9)
        }
        assertEquals(0.608, TankRingTension.coefficient(10.0)!!, 1e-9)
        assertEquals(0.6, TankRingTension.governingHeight(10.0)!!, 1e-12)
    }

    @Test
    fun `between two printed rows the coefficient is linear at every height`() {
        // 7.0 sits halfway between the 6.0 and 8.0 rows, so every height is the mean of the two printed values.
        val seven = TankRingTension.coefficients(7.0)!!
        val six = TankRingTension.coefficients(6.0)!!
        val eight = TankRingTension.coefficients(8.0)!!
        for (i in seven.indices) {
            assertEquals("at ${TankRingTension.heights[i]}H", (six[i] + eight[i]) / 2.0, seven[i], 1e-9)
        }
        assertEquals(0.5445, TankRingTension.coefficient(7.0)!!, 1e-9)
        assertEquals(0.6, TankRingTension.governingHeight(7.0)!!, 1e-12)
    }

    @Test
    fun `outside the printed range nothing is estimated`() {
        assertNull(TankRingTension.coefficient(0.3))
        assertNull(TankRingTension.coefficient(20.0))
        assertNull(TankRingTension.governingHeight(0.3))
        // H 2 m, D 30 m, t 0.5 m gives H2/(D t) = 0.27, below the lowest printed row; H 10 m, D 5 m, t 0.25 m gives 80,
        // above the highest.
        assertNull(TankRingTension.tensionKnPerM(2.0, 30.0, 0.5, 9.81))
        assertNull(TankRingTension.tensionKnPerM(10.0, 5.0, 0.25, 9.81))
        assertTrue(TankRingTension.basis(2.0, 30.0, 0.5).contains("NOT COMPUTED"))
    }

    @Test
    fun `the tension is the coefficient on w H R`() {
        // H 3.5 m, D 7 m, t 0.25 m: H2/(D t) = 7.0, halfway between the 6.0 and 8.0 rows, 0.5445 at 0.6H, R 3.5 m.
        val tension = TankRingTension.tensionKnPerM(3.5, 7.0, 0.25, 10.0)!!
        assertEquals(0.5445 * 10.0 * 3.5 * 3.5, tension, 1e-6)
        // The line a reader checks it with: parameter, coefficient, height, and the rows it sits between.
        assertEquals(
            "HOOP TENSION: H2/(D t) = 7.00, COEFFICIENT 0.5445 AT 0.6H, ROWS 6.0 AND 8.0.",
            TankRingTension.basis(3.5, 7.0, 0.25)
        )
    }
}
