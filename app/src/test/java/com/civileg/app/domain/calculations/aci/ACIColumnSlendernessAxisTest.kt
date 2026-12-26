package com.civileg.app.domain.calculations.aci

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * The slenderness ratio and the stiffness beside it are taken about the same axis.
 *
 * ACI 318M-14 6.6.4.4.2 gives Pc = pi^2 (EI)eff / (K Lu)^2 and 6.6.4.4.4 gives (EI)eff. Both are properties of the
 * section about the axis the column is bending about, and the ratio the short-column limit is compared with,
 * lambda = K Lu / r, is the radius of gyration about that same axis. This function takes r on the weak axis - the
 * smaller side over sqrt(12) - so the I beside it has to be the weak axis's too: (the longer side) x (the smaller
 * side)^3 / 12.
 *
 * It was width x depth^3 / 12, which is the strong axis whenever depth is greater than width. A 300 x 800 column
 * therefore had its ratio computed on the 300 mm side and its stiffness on the 800 mm side, and the same section
 * entered as 800 x 300 came back with a different Pc - which no section property can depend on. Every test this
 * function had used a square section, where the two axes are the same number, which is why none of them caught it.
 */
class ACIColumnSlendernessAxisTest {

    private val column = ACIColumn()

    private fun slenderness(width: Double, depth: Double, lengthM: Double = 3.0, k: Double = 1.0) =
        column.calculateSlendernessEffect(lengthM, k, width, depth, 30.0, 0.01)

    @Test
    fun `the ratio is the radius of gyration on the smaller side`() {
        val (ratio, slender, _) = slenderness(300.0, 800.0)
        // r = 300 / sqrt(12) = 86.6025 mm, lambda = 1.0 x 3000 / 86.6025 = 34.641.
        assertEquals(3000.0 / (300.0 / sqrt(12.0)), ratio, 1e-9)
        assertTrue("34.6 is above the 22 limit for a braced tied column, so the column is slender", slender)
    }

    @Test
    fun `the same section the other way round gives the same ratio and the same critical load`() {
        // 300 x 800 and 800 x 300 are one column, not two. The ratio already ignored the order of the two inputs; the
        // stiffness did not, and this is the case that says so: on the strong-axis I the two Pc values differ by
        // 300 x 800^3 against 800 x 300^3, a factor of (800/300)^2 = 7.11.
        val a = slenderness(300.0, 800.0)
        val b = slenderness(800.0, 300.0)
        assertEquals("the ratio cannot depend on which side is called width", a.first, b.first, 1e-9)
        assertEquals(
            "nor can the critical load: the section is the same section",
            a.third, b.third, 1e-9 * a.third
        )
    }

    @Test
    fun `the critical load is the weak-axis one, not the strong-axis one`() {
        // Two shapes, 400 x 400 and 300 x 800, each at the function's 1 per cent steel. About the axis each one bends
        // about, Ig is 400 x 400^3 / 12 = 2.13333e9 mm4 for the square and 800 x 300^3 / 12 = 1.80000e9 for the deep
        // one, so the deep section is the less stiff of the two and its Pc must come out lower. On the strong axis it
        // would be 300 x 800^3 / 12 = 1.28000e10, six times the square's, and Pc would come out six times higher.
        val square = slenderness(400.0, 400.0).third
        val deep = slenderness(300.0, 800.0).third
        assertTrue(
            "the 300 x 800 section is the less stiff one about the axis it bends about, so its Pc is the smaller",
            deep < square
        )
        // 0.4 Ec Ig + Es As (d/2 - d')^2, with Ec = 4700 sqrt(24) = 23025.2036 and d' = 40:
        //   square: Ag 160000, As 1600, 0.4 x 23025.2036 x 2.13333e9 + 200000 x 1600 x 160^2
        //           = 1.9648174e13 + 8.1920000e12 = 2.7840174e13
        //   deep:   Ag 240000, As 2400, 0.4 x 23025.2036 x 1.80000e9 + 200000 x 2400 x 110^2
        //           = 1.6578147e13 + 5.8080000e12 = 2.2386147e13
        //   ratio = 0.8040951
        assertEquals(0.8040951, deep / square, 1e-6)
    }
}
