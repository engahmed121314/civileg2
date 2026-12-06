package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The hot-climate deflection multiplier is an input: the design reads the value passed in, at both ends. */
class SBCHotClimateDeflectionInputTest {
    private val engine = SBCAdvancedSlab()
    private val supports = SlabSupportConditions(
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
    )

    private fun run(type: SlabType, factor: Double) = engine.designSlab(
        type, 30.0, 420.0, 6.0, 4.0, null, LoadCombination.DEAD_LIVE, false, factor
    )

    @Test
    fun flatPlateCalculatedDeflectionScalesWithTheInput() {
        val plate = SlabType.FlatPlate(thickness = 250.0, panelLength = 6.0, panelWidth = 6.0, columnSize = 400.0)
        val one = run(plate, 1.0).deflectionCheck
        val hot = run(plate, SBCAdvancedSlab.DEFAULT_HOT_CLIMATE_DEFLECTION_FACTOR).deflectionCheck
        assertTrue(one.calculatedDeflection > 0.0)
        assertEquals(1.15, hot.calculatedDeflection / one.calculatedDeflection, 1e-12)
        assertTrue(run(plate, 1.15).codeNotes.any { it.contains("x1.15") })
        assertTrue(run(plate, 1.0).codeNotes.any { it.contains("x1.00") })
    }

    @Test
    fun hordiMinimumThicknessScalesWithTheInput() {
        // Simply supported, 4.0 m span: l/20 = 200 mm unmultiplied, 230 mm at 1.15.
        val hordi = SlabType.Hordi(300.0, 120.0, 500.0, 380.0, 200.0, 4.0, supports)
        assertTrue(run(hordi, 1.0).deflectionCheck.message.contains("x1.00") && run(hordi, 1.0).deflectionCheck.message.contains("200 mm"))
        assertTrue(run(hordi, 1.15).deflectionCheck.message.contains("x1.15") && run(hordi, 1.15).deflectionCheck.message.contains("230 mm"))
    }

    @Test
    fun aCallerThatNamesNoFactorGetsTheDocumentedDefault() {
        // The default must not be a way for a caller to lose the multiplier by silence: a call that names no
        // factor is the same design as a call that names DEFAULT_HOT_CLIMATE_DEFLECTION_FACTOR, and the note
        // prints that number either way.
        val plate = SlabType.FlatPlate(thickness = 250.0, panelLength = 6.0, panelWidth = 6.0, columnSize = 400.0)
        val implicit = engine.designSlab(plate, 30.0, 420.0, 6.0, 4.0, null, LoadCombination.DEAD_LIVE, false)
        val named = run(plate, SBCAdvancedSlab.DEFAULT_HOT_CLIMATE_DEFLECTION_FACTOR)
        assertEquals(named.deflectionCheck.calculatedDeflection, implicit.deflectionCheck.calculatedDeflection, 1e-12)
        assertTrue(implicit.codeNotes.any { it.contains("x1.15") })
    }
}
