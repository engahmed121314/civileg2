package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SBCCantileverSlabTest {
    private val engine = SBCAdvancedSlab()

    private fun run(
        h: Double = 200.0, l: Double = 1.5, back: Double = 3.0, width: Double = 1.0,
        dead: Double = 5.0, live: Double = 3.0, fc: Double = 25.0, fy: Double = 420.0,
        combo: LoadCombination = LoadCombination.DEAD_LIVE
    ) = engine.designCantileverKind(h, l, back, width, fc, fy, dead, live, combo)

    private fun mu(r: AdvancedSlabResult): Double =
        r.codeNotes.first { it.startsWith("Mu- = ") }.substringAfter("= ", "").substringAfter("= ").substringBefore(" kN.m/m").toDouble()

    @Test
    fun goldenVector() {
        // wu = 1.2*5 + 1.6*3 = 10.8; Mu- = 10.8*1.5^2/2 = 12.15 kN.m/m; d = 200-20-5 = 175; flexure As = 186 < As,min = 0.0018*1000*200 = 360
        val r = run()
        assertEquals(12.15, mu(r), 0.005)
        assertEquals(360.0, r.flexureResult.requiredReinforcement, 0.5)
        // Vu at d = wu*(l - d) = 10.8*(1.5 - 0.175) = 14.31 kN/m
        assertEquals(14.31, r.shearCheck.appliedShear, 0.01)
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
        assertEquals(4.0, mu(b) / mu(a), 1e-6)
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
        // The clause, the condition and the missing input, in place of a verdict word: no back span means the
        // development length cannot be compared with the embedment the support offers.
        assertTrue(none.flexureResult.missingInputWarnings!!.any {
            it.contains("Anchorage") && it.contains("25.4.2.3") && it.contains("enter the back span")
        })
        assertTrue(none.flexureResult.missingInputWarnings!!.none { it.contains("NOT ASSESSED") })
        assertTrue(none.flexureResult.isSafe)
        // a longer back span can only help: it never turns a pass into a fail
        assertTrue(run(back = 6.0).flexureResult.isSafe)
        // bars extend at least ld (300 mm min) into the back span: length > cantilever + 300 - cover
        assertTrue(run(back = 6.0).reinforcementLayout.topBars.length >= 1500.0 - 20.0 + 300.0)
    }

    @Test
    fun backSpanShorterThanCantilever_warnsPractice() {
        val r = run(l = 2.0, back = 1.0)
        assertTrue(r.warnings.any { it.contains("Practice") })
    }

    @Test
    fun thinCantilever_isNotAssessedForDeflection() {
        val r = run(h = 100.0, l = 2.5, dead = 2.4, live = 2.0)
        assertFalse(r.flexureResult.serviceabilityAssessed)
        assertTrue(r.deflectionCheck.message.contains("NOT ASSESSED"))
        assertTrue(r.flexureResult.missingInputWarnings!!.any { it.contains("Deflection") })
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
