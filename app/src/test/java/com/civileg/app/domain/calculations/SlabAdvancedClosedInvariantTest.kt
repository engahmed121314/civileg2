package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.slabSelfWeightKnM2
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The slab page prints the slab's own weight and offers one advanced option on the dead-load field: "this figure
 * already includes the slab's own weight". That is today's contract, so the option defaults to true and a caller
 * that does not touch it must get exactly the design it got before the page changed.
 *
 * designSlab is a pure function of its arguments, so the promise is checkable rather than asserted: the call shape
 * from before the change and the call with the parameter named at its old value must return equal results, field
 * by field, across the three codes and the branches designSlab takes - one-way solid, two-way solid, hordi and
 * waffle.
 */
class SlabAdvancedClosedInvariantTest {
    private val engine = testCalculatorEngine()

    private data class Case(
        val label: String,
        val type: CalculatorEngine.SlabType = CalculatorEngine.SlabType.SOLID,
        val lx: Double = 4.0, val ly: Double = 5.0, val ts: Double = 150.0,
        val dead: Double = 6.0, val live: Double = 3.0
    )

    private val cases = listOf(
        Case("two-way solid"),
        Case("one-way solid", lx = 2.5, ly = 7.0),
        Case("thick two-way solid", ts = 250.0, lx = 6.0, ly = 7.5, dead = 8.0),
        Case("hordi", type = CalculatorEngine.SlabType.HOLLOW_BLOCK, ts = 250.0, lx = 6.0, ly = 7.0),
        // A waffle panel's own weight is the full depth: 300 mm is 7.5 kN/m2. Its typed total therefore has to
        // sit above that, which 6.0 does not - that input is impossible and is tested on its own below.
        Case("waffle", type = CalculatorEngine.SlabType.WAFFLE, ts = 300.0, lx = 7.0, ly = 8.0, dead = 9.0)
    )

    private fun call(code: DesignCode, c: Case, deadIncludesSelfWeight: Boolean?) = runCatching {
        engine.designSlab(
            lx = c.lx, ly = c.ly, deadLoad = c.dead, liveLoad = c.live,
            fcu = 30.0, fy = 400.0, ts = c.ts, preferredDiameter = 12, code = code, type = c.type,
            ribWidth = 100.0, ribSpacing = 500.0, columnSize = 400.0,
            deadIncludesSelfWeight = deadIncludesSelfWeight ?: true
        )
    }

    private fun before(code: DesignCode, c: Case) = runCatching {
        engine.designSlab(
            lx = c.lx, ly = c.ly, deadLoad = c.dead, liveLoad = c.live,
            fcu = 30.0, fy = 400.0, ts = c.ts, preferredDiameter = 12, code = code, type = c.type,
            ribWidth = 100.0, ribSpacing = 500.0, columnSize = 400.0
        )
    }

    @Test fun theDefaultStillTakesTheTypedFigureAsTheTotal() {
        for (code in DesignCode.entries) {
            for (c in cases) {
                val before = before(code, c)
                val after = call(code, c, true)
                if (before.isSuccess && after.isSuccess) {
                    assertEquals("$code/${c.label}", before.getOrThrow(), after.getOrThrow())
                } else {
                    assertEquals(
                        "$code/${c.label} refused differently",
                        before.exceptionOrNull()?.message, after.exceptionOrNull()?.message
                    )
                }
            }
        }
    }

    /** A total below the panel's own weight cannot be designed, and the refusal still reports what it was given. */
    @Test fun aTotalBelowThePanelsOwnWeightIsRefusedAndStillReportsTheFigure() {
        val c = Case("waffle below its own weight", type = CalculatorEngine.SlabType.WAFFLE, ts = 300.0, dead = 6.0)
        val r = call(DesignCode.ECP, c, true).getOrThrow()
        assertTrue("a total below the panel's own weight must not design", !r.isSafe)
        assertEquals("the refusal reports the total it was given, not zero", 6.0, r.deadLoadUsedKnM2, 1e-9)
        assertEquals("and the panel's own weight it was compared with", 7.5, r.slabSelfWeightKnM2, 1e-9)
        assertTrue(
            "the refusal has to name the comparison that failed",
            r.suggestions.any { it.contains("below this panel's own weight") }
        )
    }

    @Test fun theSwitchAddsTheSlabsOwnWeightAndNothingElse() {
        for (code in DesignCode.entries) {
            for (c in cases) {
                val included = call(code, c, true).getOrNull() ?: continue
                val excluded = call(code, c, false).getOrNull() ?: continue
                val own = slabSelfWeightKnM2(c.ts)
                assertEquals("$code/${c.label}: default runs on the typed figure as typed", c.dead, included.deadLoadUsedKnM2, 1e-9)
                assertEquals("$code/${c.label}: the switch adds the slab's own weight", c.dead + own, excluded.deadLoadUsedKnM2, 1e-9)
                assertEquals("$code/${c.label}: the printed own weight is t x 25", own, excluded.slabSelfWeightKnM2, 0.0)
                if (c.type == CalculatorEngine.SlabType.SOLID) {
                    // The solid branch reports the factored load it designed on, so the switch has to show up there
                    // as the code's dead factor times the weight, exactly.
                    assertEquals(
                        "$code/${c.label}: the factored load moves by the factored weight",
                        code.getDeadLoadFactor() * own,
                        excluded.totalLoad - included.totalLoad,
                        1e-9
                    )
                }
                assertTrue("$code/${c.label}: a total that leaves the slab out cannot lower the load", excluded.totalLoad >= included.totalLoad)
            }
        }
    }
}
