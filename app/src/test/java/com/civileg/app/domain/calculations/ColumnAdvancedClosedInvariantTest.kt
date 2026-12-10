package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.columnSelfWeightKn
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The column page now prints the column's own weight and offers one advanced option on the dead-load
 * field: "this figure already includes the column's own weight". The option is the engine's existing
 * autoIncludeSelfWeight parameter with its sign flipped, so the promise is that the default has not
 * moved: a caller that does not touch the switch gets exactly the design it got before the page changed.
 *
 * designColumn is a pure function of its arguments, so the promise is checkable rather than asserted:
 * the call shape from before the change and the call with the parameter named explicitly at its old
 * value must return equal results, field by field, across the three codes and the branches designColumn
 * actually takes - circular section, capital, slab type, bracing, end ratios, seismic, inclination,
 * horizontal force and biaxial moments.
 */
class ColumnAdvancedClosedInvariantTest {
    private val engine = testCalculatorEngine()

    private data class Case(
        val label: String,
        val width: Double = 300.0, val depth: Double = 400.0, val pu: Double = 800.0,
        val mx: Double = 60.0, val my: Double = 40.0,
        val isCircular: Boolean = false, val connectedSlab: String = "SOLID",
        val hasCap: Boolean = false, val clearHeight: Double = 3000.0,
        val isSeismic: Boolean = false, val bracing: ColumnBracing? = null,
        val alpha1: Double? = null, val alpha2: Double? = null,
        val inclinationDeg: Double = 0.0, val leanAgainstH: Boolean = false,
        val horizontalKn: Double = 0.0, val autoOptimize: Boolean = true,
        val manualNumBars: Int? = null, val bar: Int = 16
    )

    private val cases = listOf(
        Case("plain vertical"),
        Case("circular", isCircular = true, width = 400.0),
        Case("capital", hasCap = true),
        Case("flat slab", connectedSlab = "FLAT"),
        Case("seismic", isSeismic = true),
        Case("braced with end ratios", bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 2.0),
        Case("unbraced", bracing = ColumnBracing.Unbraced),
        Case("inclined 10 degrees", inclinationDeg = 10.0, clearHeight = 3600.0),
        Case("inclined leaning with horizontal force", inclinationDeg = 15.0, leanAgainstH = true, horizontalKn = 25.0),
        Case("biaxial", mx = 120.0, my = 90.0),
        Case("custom bars", autoOptimize = false, manualNumBars = 8, bar = 20),
        Case("short and wide", width = 200.0, depth = 200.0, pu = 200.0, mx = 5.0, my = 5.0)
    )

    @Test fun theDefaultStillAddsTheColumnsOwnWeight() {
        for (code in DesignCode.entries) {
            for (c in cases) {
                // Before the change: the parameter was never named by the page.
                val before = runCatching { engine.designColumn(
                    width = c.width, depth = c.depth, pu = c.pu, mx = c.mx, my = c.my,
                    fcu = 30.0, fy = 400.0, code = code, isCircular = c.isCircular,
                    connectedSlab = c.connectedSlab, hasCap = c.hasCap, clearHeight = c.clearHeight,
                    preferredDiameter = c.bar, autoOptimize = c.autoOptimize, manualNumBars = c.manualNumBars,
                    isSeismic = c.isSeismic, bracing = c.bracing, alpha1 = c.alpha1, alpha2 = c.alpha2,
                    inclinationDeg = c.inclinationDeg, leanAgainstH = c.leanAgainstH, horizontalKn = c.horizontalKn
                ) }
                // After the change, the advanced option closed: the same value named explicitly.
                val after = runCatching { engine.designColumn(
                    width = c.width, depth = c.depth, pu = c.pu, mx = c.mx, my = c.my,
                    fcu = 30.0, fy = 400.0, code = code, isCircular = c.isCircular,
                    connectedSlab = c.connectedSlab, hasCap = c.hasCap, clearHeight = c.clearHeight,
                    preferredDiameter = c.bar, autoOptimize = c.autoOptimize, manualNumBars = c.manualNumBars,
                    autoIncludeSelfWeight = true, isSeismic = c.isSeismic, bracing = c.bracing,
                    alpha1 = c.alpha1, alpha2 = c.alpha2, inclinationDeg = c.inclinationDeg,
                    leanAgainstH = c.leanAgainstH, horizontalKn = c.horizontalKn
                ) }
                if (before.isSuccess && after.isSuccess) {
                    assertEquals("$code/${c.label}", before.getOrThrow(), after.getOrThrow())
                } else {
                    // A case the engine refuses must be refused the same way on both sides.
                    assertEquals("$code/${c.label} refused differently", before.exceptionOrNull()?.message, after.exceptionOrNull()?.message)
                }
            }
        }
    }

    @Test fun thePrintedWeightIsTheEnginesOwnExpression() {
        // The line the page prints and the number the engine adds are one function, and this is the
        // expression the engine used before the page changed.
        assertEquals(25.0 * (300.0 * 400.0) * 3000.0 / 1e9, columnSelfWeightKn(300.0, 400.0, 3000.0), 0.0)
        assertEquals(
            25.0 * (Math.PI * 400.0 * 400.0 / 4.0) * 3000.0 / 1e9,
            columnSelfWeightKn(400.0, 400.0, 3000.0, isCircular = true),
            0.0
        )
    }

    @Test fun theSwitchMovesTheDesignAxialByExactlyTheFactoredWeight() {
        val c = cases[0]
        val selfWeight = columnSelfWeightKn(c.width, c.depth, c.clearHeight)
        for (code in DesignCode.entries) {
            val added = engine.designColumn(
                width = c.width, depth = c.depth, pu = c.pu, mx = c.mx, my = c.my,
                fcu = 30.0, fy = 400.0, code = code, clearHeight = c.clearHeight, preferredDiameter = c.bar,
                autoIncludeSelfWeight = true
            )
            val notAdded = engine.designColumn(
                width = c.width, depth = c.depth, pu = c.pu, mx = c.mx, my = c.my,
                fcu = 30.0, fy = 400.0, code = code, clearHeight = c.clearHeight, preferredDiameter = c.bar,
                autoIncludeSelfWeight = false
            )
            // The engine adds the weight as a dead action, so it enters factored by the code's own dead factor.
            assertEquals(
                "$code: the switch is the factored self-weight and nothing else",
                code.getDeadLoadFactor() * selfWeight,
                added.appliedAxial - notAdded.appliedAxial,
                1e-9
            )
            assertTrue("$code: adding the weight cannot lower the design axial", added.appliedAxial >= notAdded.appliedAxial)
        }
    }
}
