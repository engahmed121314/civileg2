// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The one-way kind on the SBC advanced page must use its own inputs. It used to return a 5.0 x 5.0 m flat plate with a 400 mm column. */
class SBCOneWaySlabTest {
    private val engine = SBCAdvancedSlab()

    private fun run(
        h: Double = 150.0, span: Double = 3.0, width: Double = 2.0, end: EdgeCondition = EdgeCondition.SIMPLY_SUPPORTED,
        dead: Double = 4.0, live: Double = 2.0, fc: Double = 25.0, fy: Double = 420.0,
        combo: LoadCombination = LoadCombination.DEAD_LIVE
    ) = engine.designSlab(SlabType.OneWay(h, span, width, end), fc, fy, dead, live, null, combo, SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER, 1.15)

    @Test
    fun simpleSpan_goldenVector() {
        // wu = 1.4*4 + 1.7*2 = 9.0 kN/m2 (SBC 304 Table 5.3.1 Eq 5.3.1b), M+ = 9*3^2/8 = 10.125 kN.m/m, d = 150 - 20 - 5 = 125 mm.
        // As from flexure = 218 mm2/m is below As,min = 0.0018*1000*150 = 270 mm2/m (Table 7.6.1.1), so As,min governs.
        val r = run()
        assertEquals(270.0, r.flexureResult.requiredReinforcement, 0.5)
        assertTrue(r.flexureResult.providedReinforcement >= r.flexureResult.requiredReinforcement)
        assertTrue(r.flexureResult.barSpacing <= 300.0)
        assertEquals(3000.0 / 20.0 * (0.4 + 420.0 / 700.0), r.flexureResult.minThickness, 1e-9)
        assertTrue(r.flexureResult.isSafe)
        // Vu at d: 9*3/2 - 9*0.125 = 12.375 kN/m
        assertEquals(12.375, r.shearCheck.appliedShear, 0.01)
        // Not the old fabricated 5 x 5 m flat plate: volume is span*width*h
        assertEquals(3.0 * 2.0 * 0.150, r.concreteVolume, 1e-9)
        assertTrue(r.punchingShearCheck == null)
    }

    @Test
    fun spanSensitivity_momentGrowsWithSpanSquared() {
        // Heavy load so flexure, not As,min, governs.
        val a = run(h = 250.0, span = 3.0, dead = 8.0, live = 5.0)
        val b = run(h = 250.0, span = 5.0, dead = 8.0, live = 5.0)
        assertTrue(b.flexureResult.requiredReinforcement > a.flexureResult.requiredReinforcement)
        assertTrue(b.shearCheck.appliedShear > a.shearCheck.appliedShear)
        assertTrue(b.flexureResult.codeNotes.any { it.contains("Mu+ = " + String.format(java.util.Locale.US, "%.2f", (1.4 * 8.0 + 1.7 * 5.0) * 25.0 / 8.0)) })
    }

    @Test
    fun inputChange_everyInputMovesTheResult() {
        val base = run(h = 200.0, span = 4.0, dead = 6.0, live = 4.0)
        assertTrue(run(h = 200.0, span = 4.0, dead = 9.0, live = 4.0).flexureResult.requiredReinforcement > base.flexureResult.requiredReinforcement)
        assertTrue(run(h = 200.0, span = 4.0, dead = 6.0, live = 7.0).flexureResult.requiredReinforcement > base.flexureResult.requiredReinforcement)
        assertEquals(4.0 * 3.0 * 0.200, run(h = 200.0, span = 4.0, width = 3.0, dead = 6.0, live = 4.0).concreteVolume, 1e-9)
        assertTrue(run(h = 250.0, span = 4.0, dead = 6.0, live = 4.0).concreteVolume > base.concreteVolume)
        // fy changes the minimum steel ratio and the thickness limit
        assertTrue(run(h = 200.0, span = 4.0, dead = 6.0, live = 4.0, fy = 500.0).flexureResult.minThickness > base.flexureResult.minThickness)
    }

    @Test
    fun endCondition_continuousAddsSupportTopBars() {
        val ss = run(h = 200.0, span = 4.0, dead = 6.0, live = 4.0)
        val cont = run(h = 200.0, span = 4.0, dead = 6.0, live = 4.0, end = EdgeCondition.CONTINUOUS)
        assertEquals(0, ss.reinforcementLayout.topBars.numberOfBars)
        assertTrue(cont.reinforcementLayout.topBars.numberOfBars > 0)
        assertTrue(cont.reinforcementLayout.topBars.length > 4000.0 / 3.0)
        // 1.15 wu ln/2 at the first interior support
        assertTrue(cont.shearCheck.appliedShear > ss.shearCheck.appliedShear)
        val fixed = run(h = 200.0, span = 4.0, dead = 6.0, live = 4.0, end = EdgeCondition.FIXED)
        assertTrue(fixed.reinforcementLayout.topBars.numberOfBars > 0)
    }

    @Test
    fun thinSlab_isNotAssessedForDeflectionAndNeverAcceptedAsExempt() {
        val r = run(h = 100.0, span = 5.0, dead = 3.0, live = 2.0)
        assertFalse(r.flexureResult.serviceabilityAssessed)
        val en = r.flexureResult.warningsEn.orEmpty()
        assertTrue("English warnings were $en",
            en.any { it.contains("7.3.2") && it.contains("24.2") && it.contains("is required") })
        // The state, not the verdict word: required, under the one-way member clause 7.3.2 and its 24.2.
        assertTrue(r.deflectionCheck!!.message.contains("check required"))
        assertTrue(r.deflectionCheck!!.message.contains("7.3.2"))
        assertFalse(r.deflectionCheck!!.message.contains("NOT ASSESSED"))
        assertEquals(false, r.flexureResult.serviceabilityCodeAcceptance)
    }

    @Test
    fun overloadedSection_failsWithNamedReason() {
        val r = run(h = 100.0, span = 6.0, dead = 20.0, live = 20.0)
        assertFalse(r.flexureResult.isSafe)
        assertTrue(r.flexureResult.failedCheckReasons!!.isNotEmpty())
        assertEquals(true, r.flexureResult.assessedFailure)
    }

    @Test
    fun deadLoadBelowSelfWeight_isWarned() {
        val r = run(h = 200.0, dead = 2.0)
        assertTrue(r.warningsEn.orEmpty().any { it.contains("self-weight") })
    }

    @Test
    fun unsupportedCombination_isRefusedNotAveraged() {
        val e = runCatching { run(combo = LoadCombination.DEAD_LIVE_WIND) }.exceptionOrNull()
        assertTrue(e is IllegalArgumentException)
    }

    @Test
    fun freeEnd_isRefusedAsCantilever() {
        val e = runCatching { run(end = EdgeCondition.FREE) }.exceptionOrNull()
        assertTrue(e is IllegalArgumentException)
    }

    @Test
    fun deflectionNote_carriesTheSameTwoThicknessesInBothLanguages() {
        // h = 120 mm is below Table 7.3.1.1 for a 3.0 m simple span: 3000/20 x (0.4 + 420/700) = 150 mm.
        // The note is therefore the "calculation required" one, and the Arabic twin must quote the same
        // two thicknesses the English does - one value behind both, not two sentences kept in step by hand.
        val r = run(h = 120.0, span = 3.0)
        val en = r.warningsEn.orEmpty()
        val ar = r.warnings
        val i = en.indexOfFirst { it.contains("Table 7.3.1.1 l/") }
        assertTrue("no deflection note in ${en.size} English warnings: $en", i >= 0)
        val enPair = Regex("""h = (\d+) mm < (\d+) mm""").find(en[i])
        val arPair = Regex("""h (\d+) مم أقل من (\d+) مم""").find(ar[i])
        assertTrue("English note: ${en[i]}", enPair != null)
        assertTrue("Arabic note: ${ar[i]}", arPair != null)
        assertEquals(listOf("120", "150"), enPair!!.groupValues.drop(1))
        assertEquals(enPair.groupValues.drop(1), arPair!!.groupValues.drop(1))
    }
}
