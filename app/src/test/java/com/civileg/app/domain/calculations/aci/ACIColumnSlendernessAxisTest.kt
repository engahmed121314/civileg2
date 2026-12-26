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

    /**
     * beta_dns is an input, not a constant: 6.6.4.4.4(a) divides (EI)eff by (1 + beta_dns). A half here is a stand-in
     * for a value the engineer enters; the tests below that compare two sections are ratios, so the divisor cancels.
     */
    private companion object { const val BETA_DNS = 0.5 }

    private fun slenderness(width: Double, depth: Double, lengthM: Double = 3.0, k: Double = 1.0) =
        column.calculateSlendernessEffect(lengthM, k, width, depth, 30.0, BETA_DNS)

    @Test
    fun `the ratio is the radius of gyration on the smaller side`() {
        val measured = slenderness(300.0, 800.0)
        // r = 300 / sqrt(12) = 86.6025 mm, lambda = 1.0 x 3000 / 86.6025 = 34.641.
        assertEquals(3000.0 / (300.0 / sqrt(12.0)), measured.slendernessRatio, 1e-9)
        assertTrue("34.6 is above the 22 limit for a braced tied column, so the column is slender", measured.isSlender)
    }

    @Test
    fun `the same section the other way round gives the same ratio and the same critical load`() {
        // 300 x 800 and 800 x 300 are one column, not two. The ratio already ignored the order of the two inputs; the
        // stiffness did not, and this is the case that says so: on the strong-axis I the two Pc values differ by
        // 300 x 800^3 against 800 x 300^3, a factor of (800/300)^2 = 7.11.
        val a = slenderness(300.0, 800.0)
        val b = slenderness(800.0, 300.0)
        assertEquals("the ratio cannot depend on which side is called width", a.slendernessRatio, b.slendernessRatio, 1e-9)
        assertEquals(
            "nor can the critical load: the section is the same section",
            a.criticalLoadKn, b.criticalLoadKn, 1e-9 * a.criticalLoadKn
        )
    }

    @Test
    fun `the critical load is the weak-axis one, not the strong-axis one`() {
        // Two shapes, 400 x 400 and 300 x 800, at the same beta_dns. (EI)eff is 6.6.4.4.4(a) - 0.4 Ec Ig / (1 + beta_dns),
        // the concrete term alone - so the two critical loads differ by their Ig values and by nothing else: about the
        // axis each one bends about, 400 x 400^3 / 12 = 2.13333e9 mm4 for the square and 800 x 300^3 / 12 = 1.80000e9
        // for the deep one. The deep section is the less stiff of the two, so its Pc is lower and the ratio is 0.84375.
        // The steel term this test used to include was 6.6.4.4.4(b)'s, carrying (a)'s 0.4 coefficient, and it was
        // removed on purpose when the function took (a): it is not a stiffness this function forms any more.
        // On the strong axis 300 x 800 would be 300 x 800^3 / 12 = 1.28000e10, six times the square's, and Pc would
        // come out higher than the square's instead of lower.
        val square = slenderness(400.0, 400.0).criticalLoadKn
        val deep = slenderness(300.0, 800.0).criticalLoadKn
        assertTrue(
            "the 300 x 800 section is the less stiff one about the axis it bends about, so its Pc is the smaller",
            deep < square
        )
        //   square: Ig 2.13333e9,  deep: Ig 1.80000e9,  ratio 1.8 / 2.13333 = 0.84375
        assertEquals(0.84375, deep / square, 1e-9)
    }
}
