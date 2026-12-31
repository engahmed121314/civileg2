package com.civileg.app.domain.calculations.beam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hooked development length carries its modification factors, and the factors are the whole point of the function: a
 * test at one ordinary case would leave every factor at 1.0 and prove nothing about any of them. Each factor is pinned at
 * its extremes, the two floors get a case each, and the strength cap gets one.
 */
class HookedDevelopmentLengthTest {

    private val fc = 30.0
    private val fy = 420.0
    private val db = 16.0

    private fun plain() = RcDevelopmentLength.aciHookedTension(fc, fy, db)

    @Test
    fun `the cover factor shortens the hook in proportion`() {
        val withCover = RcDevelopmentLength.aciHookedTension(fc, fy, db, psiC = 0.7)
        assertEquals(0.7, withCover / plain(), 1e-9)
    }

    @Test
    fun `the confining factor shortens the hook in proportion`() {
        val confined = RcDevelopmentLength.aciHookedTension(fc, fy, db, psiR = 0.8)
        assertEquals(0.8, confined / plain(), 1e-9)
    }

    @Test
    fun `epoxy coating and lightweight concrete lengthen the hook in proportion`() {
        assertEquals(1.2, RcDevelopmentLength.aciHookedTension(fc, fy, db, psiE = 1.2) / plain(), 1e-9)
        assertEquals(1.0 / 0.75, RcDevelopmentLength.aciHookedTension(fc, fy, db, lambda = 0.75) / plain(), 1e-9)
    }

    @Test
    fun `the factors multiply together rather than one of them being dropped`() {
        val both = RcDevelopmentLength.aciHookedTension(fc, fy, db, psiE = 1.2, psiC = 0.7, psiR = 0.8)
        assertEquals(1.2 * 0.7 * 0.8, both / plain(), 1e-9)
    }

    @Test
    fun `the 150 mm floor governs a small bar at a low grade`() {
        // 0.24 x 200 / sqrt(30) x 10 = 87.6 mm and 8db = 80 mm are both below 150, so the 150 mm minimum is the answer.
        // This expectation was 80 - the 8db term - a number below a floor the same clause imposes, so it would have
        // passed on a code that had dropped the 150 mm minimum entirely.
        assertEquals(150.0, RcDevelopmentLength.aciHookedTension(fc, 200.0, 10.0), 1e-9)
    }

    @Test
    fun `the diameter term governs a short bar in good concrete`() {
        // 0.24 x 420 / sqrt(30) x 10 = 184.0 mm, above both 8db = 80 mm and the 150 mm floor, so neither floor is the
        // answer here. The previous expectation of 150 asserted a floor on a case the floor does not reach.
        assertEquals(184.0348, RcDevelopmentLength.aciHookedTension(fc, 420.0, 10.0), 0.001)
    }

    @Test
    fun `the strength is capped so a high grade mix cannot buy an arbitrarily short hook`() {
        val normal = RcDevelopmentLength.aciHookedTension(30.0, fy, 25.0)
        val atCap = RcDevelopmentLength.aciHookedTension(68.89, fy, 25.0)  // sqrt = 8.3, the cap
        val high = RcDevelopmentLength.aciHookedTension(80.0, fy, 25.0)
        // Above the cap the length stops moving: f'c 80 gives exactly what 68.89 gives.
        assertEquals(atCap, high, 1e-9)
        // And below it the length does move, or the cap is being applied to the strength instead of its root.
        assertTrue("a stronger mix must shorten the hook below the cap", normal > atCap)
    }

    @Test
    fun `the SBC helper is this function with every factor at one`() {
        assertEquals(
            RcDevelopmentLength.aciHookedTension(fc, fy, db),
            RcDevelopmentLength.sbcHookTension(fc, fy, db), 1e-12
        )
    }

    @Test
    fun `the standard 90 degree hook follows the table by bar size`() {
        val small = RcDevelopmentLength.standardNinetyDegreeHook(16.0)
        assertEquals(6.0 * 16.0, small.insideBendDiameterMm, 1e-9)
        // 4db = 64 mm is below the 65 mm floor, so the extension is 65. The expectation was 64, below the floor it was
        // meant to prove.
        assertEquals(65.0, small.extensionMm, 1e-9)
        assertEquals(8.0 * 32.0, RcDevelopmentLength.standardNinetyDegreeHook(32.0).insideBendDiameterMm, 1e-9)
        assertEquals(12.0 * 40.0, RcDevelopmentLength.standardNinetyDegreeHook(40.0).insideBendDiameterMm, 1e-9)
        assertEquals(65.0, RcDevelopmentLength.standardNinetyDegreeHook(12.0).extensionMm, 1e-9)
    }

    @Test
    fun `a non-positive factor is refused rather than quietly producing a length`() {
        assertTrue(runCatching { RcDevelopmentLength.aciHookedTension(fc, fy, db, psiC = 0.0) }.isFailure)
        assertTrue(runCatching { RcDevelopmentLength.aciHookedTension(fc, fy, db, lambda = -1.0) }.isFailure)
    }
}
