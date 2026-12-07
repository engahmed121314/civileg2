package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The two-way kind on the SBC advanced page must use its own inputs. It used to return a 5.0 x 5.0 m flat plate with a 400 mm column. */
class SBCTwoWaySlabTest {
    private val engine = SBCAdvancedSlab()

    private fun sc(e: EdgeCondition) = SlabSupportConditions(e, e, e, e)

    private fun run(
        h: Double = 150.0, lx: Double = 4.0, ly: Double = 5.0, edge: EdgeCondition = EdgeCondition.SIMPLY_SUPPORTED,
        dead: Double = 4.0, live: Double = 2.0, fc: Double = 25.0, fy: Double = 420.0,
        drop: Boolean = false, cap: Boolean = false, combo: LoadCombination = LoadCombination.DEAD_LIVE
    ) = engine.designSlab(SlabType.TwoWay(h, lx, ly, sc(edge), drop, cap), fc, fy, dead, live, null, combo, false, 1.15)

    /** Mu printed in the note of the strip with this label: the strips are designed on their own moments, As,min can hide them in As. */
    private fun mu(r: AdvancedSlabResult, label: String): Double {
        val note = r.codeNotes.first { it.startsWith("$label: Mu = ") }
        return note.substringAfter("Mu = ").substringBefore(" kN.m/m").toDouble()
    }

    @Test
    fun simplySupported_goldenVector() {
        // wu = 1.4*4 + 1.7*2 = 9.0 (SBC 304 Table 5.3.1 Eq 5.3.1b), Mx = 9*4^2/8 = 18.0 kN.m/m, d = 125 mm: Rn = 1.280, rho = 0.003145, As = 393 mm2/m (> As,min 270).
        val r = run()
        assertEquals(393.2, r.flexureResult.requiredReinforcement, 3.0)
        // long direction: As,min = 0.0018*1000*150 = 270 mm2/m (Table 8.6.1.1), as on the solid slab page
        assertEquals(270.0, r.flexureResult.secondaryReinforcement, 0.0)
        assertTrue(r.flexureResult.codeNotes.any { it.contains("Mu = 18.00") })
        // Vu = wu lx/2 = 18 kN/m
        assertEquals(18.0, r.shearCheck.appliedShear, 1e-9)
        assertEquals(4.0 * 5.0 * 0.150, r.concreteVolume, 1e-9)
        assertTrue(r.punchingShearCheck == null)
        assertTrue(r.flexureResult.isSafe)
        assertEquals(false, r.flexureResult.serviceabilityAssessed)
    }

    @Test
    fun spanSensitivity_bothSimpleAndContinuous() {
        val a = run(h = 250.0, lx = 4.0, ly = 5.0, dead = 8.0, live = 5.0)
        val b = run(h = 250.0, lx = 5.0, ly = 5.0, dead = 8.0, live = 5.0)
        assertEquals((1.4 * 8.0 + 1.7 * 5.0) * 16.0 / 8.0, mu(a, "Short strip (positive)"), 1e-6)
        assertTrue(mu(b, "Short strip (positive)") > mu(a, "Short strip (positive)"))
        val c = run(h = 250.0, lx = 4.0, ly = 5.0, edge = EdgeCondition.CONTINUOUS, dead = 8.0, live = 5.0)
        val d = run(h = 250.0, lx = 5.0, ly = 5.0, edge = EdgeCondition.CONTINUOUS, dead = 8.0, live = 5.0)
        assertTrue(mu(d, "Short column strip (support)") > mu(c, "Short column strip (support)"))
        // each direction is designed on its own span: the long strips respond to ly, the short strips do not
        val e = run(h = 250.0, lx = 4.0, ly = 6.0, edge = EdgeCondition.CONTINUOUS, dead = 8.0, live = 5.0)
        assertTrue(mu(e, "Long column strip (support)") > mu(c, "Long column strip (support)"))
        // HAND CHECK, not a second engine: wu = 1.4*8 + 1.7*5 = 19.7, Mo,short = wu*ly*lx^2/8 = 197.0 kN.m,
        // strip width 0.5*lx = 2.0 m, and the engine's own shares for a continuous edge (0.65 Mo to the support,
        // 75% of that to the column strip, SBCTwoWaySlab lines 97 and 94) give 0.75*0.65*197/2.0 = 48.02 kN.m/m.
        // The engine must reproduce this number; the 18.00 above is a different strip (the simply supported
        // short strip of the golden vector), not this one.
        assertEquals(48.02, mu(c, "Short column strip (support)"), 0.01)
    }

    @Test
    fun inputChange_everyInputMovesTheResult() {
        val base = run(h = 200.0, dead = 6.0, live = 4.0, edge = EdgeCondition.CONTINUOUS)
        val m0 = mu(base, "Short column strip (support)")
        assertTrue(mu(run(h = 200.0, dead = 9.0, live = 4.0, edge = EdgeCondition.CONTINUOUS), "Short column strip (support)") > m0)
        assertTrue(mu(run(h = 200.0, dead = 6.0, live = 8.0, edge = EdgeCondition.CONTINUOUS), "Short column strip (support)") > m0)
        assertTrue(run(h = 250.0, dead = 6.0, live = 4.0, edge = EdgeCondition.CONTINUOUS).concreteVolume > base.concreteVolume)
        assertTrue(base.reinforcementLayout.topBars.numberOfBars > 0)
        assertEquals(0, run(h = 200.0, dead = 6.0, live = 4.0).reinforcementLayout.topBars.numberOfBars)
        assertTrue(run(h = 200.0, dead = 6.0, live = 4.0, edge = EdgeCondition.FIXED).reinforcementLayout.topBars.numberOfBars > 0)
        // a heavier load must never need less steel in the loaded strip
        val light = run(h = 150.0, dead = 4.0, live = 2.0)
        val heavy = run(h = 150.0, dead = 8.0, live = 6.0)
        assertTrue(heavy.flexureResult.requiredReinforcement > light.flexureResult.requiredReinforcement)
    }

    @Test
    fun continuous_hasColumnAndMiddleStripsWithNamedNotes() {
        val r = run(h = 200.0, dead = 6.0, live = 4.0, edge = EdgeCondition.CONTINUOUS)
        assertTrue(r.flexureResult.codeNotes.any { it.contains("Short column strip (support)") })
        assertTrue(r.flexureResult.codeNotes.any { it.contains("Long middle strip (positive)") })
        assertTrue(r.reinforcementLayout.additionalBars.isNotEmpty())
        assertTrue(r.flexureResult.codeNotes.any { it.contains("8.10.4.2") })
    }

    @Test
    fun longRatioAbove2_isDesignedOneWay() {
        val r = run(h = 200.0, lx = 3.0, ly = 7.0, dead = 6.0, live = 4.0)
        assertTrue(r.warningsEn.orEmpty().any { it.contains("one-way") })
        assertTrue(r.slabType is SlabType.TwoWay)
    }

    @Test
    fun overloaded_failsWithNamedReason() {
        val r = run(h = 100.0, lx = 6.0, ly = 6.0, dead = 20.0, live = 20.0)
        assertFalse(r.flexureResult.isSafe)
        assertTrue(r.flexureResult.failedCheckReasons!!.isNotEmpty())
    }

    @Test
    fun refusals() {
        assertTrue(runCatching { run(drop = true) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { run(cap = true) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { run(edge = EdgeCondition.FREE) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { run(combo = LoadCombination.DEAD_EARTHQUAKE) }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun headlineIsTheGoverningStrip_notTheShortSpanPositiveStrip() {
        val supports = SlabSupportConditions(EdgeCondition.CONTINUOUS, EdgeCondition.CONTINUOUS, EdgeCondition.CONTINUOUS, EdgeCondition.CONTINUOUS)
        val r = engine.designSlab(SlabType.TwoWay(250.0, 5.0, 7.0, supports), 30.0, 420.0, 7.0, 4.0, null, LoadCombination.DEAD_LIVE, false, 1.15)
        val table = r.codeNotes.filter { it.contains("Mu = ") && it.contains("As,req") && !it.startsWith("Governing strip") }
        val maxAs = table.mapNotNull { Regex("As,req ([0-9.]+) mm2/m").find(it)?.groupValues?.get(1)?.toDoubleOrNull() }.maxOrNull()!!
        assertEquals(maxAs, r.flexureResult.requiredReinforcement, 0.5)
        // The strength-basis notice is prepended to every SBC slab result, so the headline is the second note. Both
        // positions are pinned: the notice is the prepend the engine relies on, and the governing strip is the
        // headline this test is named for, so a later reorder of the notes fails here instead of quietly passing.
        assertTrue(
            "first note is the strength-basis notice",
            r.codeNotes.first().contains("Concrete strength: the entered number is read as the cylinder strength")
        )
        assertTrue(
            "second note is the governing-strip headline",
            r.codeNotes.drop(1).first().startsWith("Governing strip:")
        )
        assertTrue(table.size >= 4)
    }
}
