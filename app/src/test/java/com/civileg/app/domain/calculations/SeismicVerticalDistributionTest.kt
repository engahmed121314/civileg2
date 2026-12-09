package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACISeismic
import com.civileg.app.domain.calculations.base.SeismicVerticalDistribution
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The vertical distribution exponent k is a function of the period (12.8.3), not a constant.
 *
 * Hand values, base shear 1000 kN, three equal 300 kN floors at 3, 6 and 9 m:
 *  - k = 1.00: sum(w h) = 5400, F = 166.667 / 333.333 / 500.000, base overturning = 7000 kN.m
 *  - k = 1.75 (T = 2.0 s): h^1.75 = 6.838521 / 23.001952 / 46.765372, sum(w h^k) = 22981.753418,
 *    F = 89.268922 / 300.263666 / 610.467412, base overturning = 7563.595471 kN.m
 * A longer period moves force up the building: the top floor takes 610.47 kN instead of 500.00 kN.
 */
class SeismicVerticalDistributionTest {

    private val weights = listOf(300.0, 300.0, 300.0)
    private val heights = listOf(3.0, 6.0, 9.0)

    @Test
    fun `k follows the period band of 12_8_3`() {
        assertEquals(1.0, SeismicVerticalDistribution.kExponent(0.3), 0.0)
        assertEquals(1.0, SeismicVerticalDistribution.kExponent(0.5), 0.0)
        assertEquals(1.5, SeismicVerticalDistribution.kExponent(1.5), 1e-12)
        assertEquals(1.75, SeismicVerticalDistribution.kExponent(2.0), 1e-12)
        assertEquals(2.0, SeismicVerticalDistribution.kExponent(2.5), 0.0)
        assertEquals(2.0, SeismicVerticalDistribution.kExponent(4.0), 0.0)
    }

    @Test
    fun `the basis sentence names the period when there is one`() {
        val withPeriod = SeismicVerticalDistribution.basis(1.75, 2.0)
        assertTrue(withPeriod, withPeriod.contains("k = 1.75") && withPeriod.contains("T = 2.000 s"))
        val withoutPeriod = SeismicVerticalDistribution.basis(1.0, null)
        assertTrue(withoutPeriod, withoutPeriod.contains("k = 1.00 assumed") && withoutPeriod.contains("no period was supplied"))
    }

    @Test
    fun `a supplied period moves the force up the building`() {
        val rows = ACISeismic().distributeSeismicForces(1000.0, weights, heights, fundamentalPeriod = 2.0)
        assertEquals(3, rows.size)
        assertEquals(1.75, rows[0].exponentK, 1e-12)
        // h^k = 3^1.75 = 6.838521, 6^1.75 = 23.001952, 9^1.75 = 46.765372; sum(w h^k) = 300 x 76.605845
        // = 22981.753418; F = 1000 x 300 x h^k / 22981.753418 = 89.268922 / 300.263666 / 610.467412 kN
        assertEquals(89.268922, rows[0].lateralForce, 1e-6)
        assertEquals(300.263666, rows[1].lateralForce, 1e-6)
        assertEquals(610.467412, rows[2].lateralForce, 1e-6)
        assertEquals(1000.0, rows[0].storyShear, 1e-6)
        // 1000 - 89.268922 = 910.731078 kN
        assertEquals(910.731078, rows[1].storyShear, 1e-6)
        // sum F h = 89.268922 x 3 + 300.263666 x 6 + 610.467412 x 9 = 7563.595471 kN.m
        assertEquals(7563.595471, rows[0].overturningMoment, 1e-6)
        assertTrue(rows[0].exponentBasis.contains("k = 1.75"))
    }

    @Test
    fun `no period keeps the old numbers and says they are an assumption`() {
        val rows = ACISeismic().distributeSeismicForces(1000.0, weights, heights)
        assertEquals(1.0, rows[0].exponentK, 0.0)
        // k = 1: sum(w h) = 300 x 18 = 5400; F1 = 1000 x 300 x 3 / 5400 = 166.666667 kN
        assertEquals(166.666667, rows[0].lateralForce, 1e-6)
        assertEquals(500.0, rows[2].lateralForce, 1e-6)
        assertEquals(7000.0, rows[0].overturningMoment, 1e-6)
        assertTrue(rows[0].exponentBasis.contains("assumed"))
    }

    @Test
    fun `the ECP distribution states that no exponent applies`() {
        val rows = com.civileg.app.domain.calculations.ecp.ECPSeismic().distributeSeismicForces(1000.0, weights, heights)
        assertEquals(1.0, rows[0].exponentK, 0.0)
        assertTrue(rows[0].exponentBasis.contains("ECP 201"))
        // ECP's own form is h^1: the same numbers as the k = 1 case.
        assertEquals(166.666667, rows[0].lateralForce, 1e-6)
        assertEquals(500.0, rows[2].lateralForce, 1e-6)
    }
}
