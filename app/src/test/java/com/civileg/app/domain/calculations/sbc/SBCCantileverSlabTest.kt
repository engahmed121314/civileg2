// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SBCCantileverSlabTest {
    private val engine = SBCAdvancedSlab()

    // The cantilever is a slab not exposed to weather or in contact with ground, with Dia 36 bars and
    // smaller, so it takes SBC 304-CR-18 Table 20.6.1.3.1's 20 mm row - the same row the advanced slab
    // page passes. The golden vector's d = 200 - 20 - 5 = 175 is that row's cover.
    private fun run(
        h: Double = 200.0, l: Double = 1.5, back: Double = 3.0, width: Double = 1.0,
        dead: Double = 5.0, live: Double = 3.0, fc: Double = 25.0, fy: Double = 420.0,
        combo: LoadCombination = LoadCombination.DEAD_LIVE
    ) = engine.designCantileverKind(h, l, back, width, fc, fy, dead, live, combo,
        coverRow = SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER)

    private fun mu(r: AdvancedSlabResult): Double =
        r.codeNotes.first { it.startsWith("Mu- = ") }.substringAfter("= ", "").substringAfter("= ").substringBefore(" kN.m/m").toDouble()

    @Test
    fun goldenVector() {
        // wu = 1.4*5 + 1.7*3 = 12.1 (SBC 304 Table 5.3.1 Eq 5.3.1b); Mu- = 12.1*1.5^2/2 = 13.6125 kN.m/m; d = 200-20-5 = 175; flexure As = 208 < As,min = 0.0018*1000*200 = 360
        val r = run()
        assertEquals(13.61, mu(r), 0.005)
        assertEquals(360.0, r.flexureResult.requiredReinforcement, 0.5)
        // Vu at d = wu*(l - d) = 12.1*(1.5 - 0.175) = 16.03 kN/m
        assertEquals(16.03, r.shearCheck.appliedShear, 0.01)
        // Table 7.3.1.1 cantilever l/10: 1500/10 = 150 <= 200
        assertEquals(150.0, r.flexureResult.minThickness, 1e-9)
        assertTrue(r.flexureResult.serviceabilityAssessed)
        assertEquals(1.5 * 1.0 * 0.2, r.concreteVolume, 1e-9)
        assertTrue(r.flexureResult.isSafe)
        assertEquals(0, r.reinforcementLayout.bottomBars.numberOfBars)
        assertTrue(r.reinforcementLayout.topBars.length > 1500.0)
    }

    @Test
    fun lengthSensitivity_momentGrowsWithLengthSquared() {
        val a = run(l = 1.5)
        val b = run(l = 3.0)
        // mu = wu l^2/2 with wu = 1.4*5 + 1.7*3 = 12.1 (SBC 304 Table 5.3.1 Eq 5.3.1b) and nothing added to the
        // moment: 12.1*1.5^2/2 = 13.6125 and 12.1*3.0^2/2 = 54.45. The note prints two decimals, so the text
        // carries 13.61 and 54.45, and the ratio of those two prints is 4.000734753857458: the moments
        // themselves are exactly in the ratio 4, and 1e-6 on the ratio of two two-decimal prints was an
        // assertion about the note's formatting, not about the model. Both moments are pinned instead.
        assertEquals(13.61, mu(a), 0.0)
        assertEquals(54.45, mu(b), 0.0)
        val heavyA = run(h = 300.0, l = 2.0, dead = 8.0, live = 5.0)
        val heavyB = run(h = 300.0, l = 3.0, dead = 8.0, live = 5.0)
        assertTrue(heavyB.flexureResult.requiredReinforcement > heavyA.flexureResult.requiredReinforcement)
        assertTrue(heavyB.shearCheck.appliedShear > heavyA.shearCheck.appliedShear)
    }

    @Test
    fun inputChange_everyInputMovesTheResult() {
        val base = run(h = 250.0, l = 2.5, dead = 8.0, live = 5.0)
        assertTrue(mu(run(h = 250.0, l = 2.5, dead = 11.0, live = 5.0)) > mu(base))
        assertTrue(mu(run(h = 250.0, l = 2.5, dead = 8.0, live = 8.0)) > mu(base))
        assertEquals(2.5 * 2.0 * 0.25, run(h = 250.0, l = 2.5, width = 2.0, dead = 8.0, live = 5.0).concreteVolume, 1e-9)
        assertTrue(run(h = 300.0, l = 2.5, dead = 8.0, live = 5.0).concreteVolume > base.concreteVolume)
        assertTrue(run(h = 250.0, l = 2.5, dead = 8.0, live = 5.0, fy = 500.0).flexureResult.minThickness > base.flexureResult.minThickness)
    }

    @Test
    fun anchorage_failsWhenBackSpanTooShort_andIsNotAssessedWithoutBackSpan() {
        val short = run(back = 0.2)
        assertFalse(short.flexureResult.isSafe)
        assertTrue(short.flexureResult.failedCheckReasons!!.any { it.contains("Anchorage") })
        val none = run(back = 0.0)
        assertTrue(none.flexureResult.warningsEn.orEmpty().any { it.contains("Anchorage") && it.contains("NOT ASSESSED") })
        assertTrue(none.flexureResult.isSafe)
        // a longer back span can only help: it never turns a pass into a fail
        assertTrue(run(back = 6.0).flexureResult.isSafe)
        // bars extend at least ld (300 mm min) into the back span: length > cantilever + 300 - cover
        assertTrue(run(back = 6.0).reinforcementLayout.topBars.length >= 1500.0 - 20.0 + 300.0)
    }

    @Test
    fun backSpanShorterThanCantilever_warnsPractice() {
        val r = run(l = 2.0, back = 1.0)
        assertTrue(r.warningsEn.orEmpty().any { it.contains("Practice") })
    }

    @Test
    fun thinCantilever_isNotAssessedForDeflection() {
        val r = run(h = 100.0, l = 2.5, dead = 2.4, live = 2.0)
        assertFalse(r.flexureResult.serviceabilityAssessed)
        // The state, not the verdict word: required, under the one-way member clause 7.3.2 and its 24.2.
        assertTrue(r.deflectionCheck!!.message.contains("check required"))
        assertTrue(r.deflectionCheck!!.message.contains("7.3.2"))
        assertFalse(r.deflectionCheck!!.message.contains("NOT ASSESSED"))
        val en = r.flexureResult.warningsEn.orEmpty()
        assertTrue("English warnings were $en",
            en.any { it.contains("7.3.2") && it.contains("24.2") && it.contains("is required") })
    }

    @Test
    fun overloaded_failsWithNamedReasonAndRefusals() {
        val r = run(h = 120.0, l = 4.0, dead = 15.0, live = 15.0)
        assertFalse(r.flexureResult.isSafe)
        assertTrue(r.flexureResult.failedCheckReasons!!.isNotEmpty())
        assertTrue(runCatching { run(combo = LoadCombination.DEAD_LIVE_WIND) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { run(l = 0.0) }.exceptionOrNull() is IllegalArgumentException)
    }
}
