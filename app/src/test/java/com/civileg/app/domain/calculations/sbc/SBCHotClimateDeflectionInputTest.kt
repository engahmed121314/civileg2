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
        type, 30.0, 420.0, 6.0, 4.0, null, LoadCombination.DEAD_LIVE, SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER, factor
    )

    @Test
    fun flatPlateCalculatedDeflectionScalesWithTheInput() {
        val plate = SlabType.FlatPlate(thickness = 250.0, panelLength = 6.0, panelWidth = 6.0, columnSize = 400.0)
        // A flat plate with valid inputs must produce a deflection check; a result without one would mean the
        // design refused, and the refusal belongs in the warnings, not in a silent null here.
        val one = requireNotNull(run(plate, 1.0).deflectionCheck) {
            "a flat plate 250 mm, 6.0 x 6.0 m, 400 mm column was expected to produce a deflection check"
        }
        val hot = requireNotNull(run(plate, SBCAdvancedSlab.DEFAULT_HOT_CLIMATE_DEFLECTION_FACTOR).deflectionCheck) {
            "a flat plate 250 mm, 6.0 x 6.0 m, 400 mm column was expected to produce a deflection check at the hot-climate factor"
        }
        assertTrue(one.calculatedDeflection > 0.0)
        assertEquals(1.15, hot.calculatedDeflection / one.calculatedDeflection, 1e-12)
        assertTrue(run(plate, 1.15).codeNotes.any { it.contains("x1.15") })
        assertTrue(run(plate, 1.0).codeNotes.any { it.contains("x1.00") })
    }

    @Test
    fun hordiMinimumThicknessScalesWithTheInput() {
        // Simply supported, 4.0 m span: l/20 = 200 mm unmultiplied, 230 mm at 1.15.
        val hordi = SlabType.Hordi(300.0, 120.0, 500.0, 380.0, 200.0, 4.0, supports)
        // The hordi plate is the case the hot-climate note is written for: both factors must come back with a
        // check whose message names the factor and the minimum thickness it produced.
        val unmultiplied = requireNotNull(run(hordi, 1.0).deflectionCheck) {
            "a hordi plate 300/120/500/380, 4.0 m span, was expected to produce a deflection check at factor 1.00"
        }
        val hot = requireNotNull(run(hordi, 1.15).deflectionCheck) {
            "a hordi plate 300/120/500/380, 4.0 m span, was expected to produce a deflection check at factor 1.15"
        }
        assertTrue(unmultiplied.message.contains("x1.00") && unmultiplied.message.contains("200 mm"))
        assertTrue(hot.message.contains("x1.15") && hot.message.contains("230 mm"))
    }

    @Test
    fun aCallerThatNamesNoFactorGetsTheDocumentedDefault() {
        // The default must not be a way for a caller to lose the multiplier by silence: a call that names no
        // factor is the same design as a call that names DEFAULT_HOT_CLIMATE_DEFLECTION_FACTOR, and the note
        // prints that number either way.
        val plate = SlabType.FlatPlate(thickness = 250.0, panelLength = 6.0, panelWidth = 6.0, columnSize = 400.0)
        val implicit = engine.designSlab(plate, 30.0, 420.0, 6.0, 4.0, null, LoadCombination.DEAD_LIVE, SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER)
        val named = run(plate, SBCAdvancedSlab.DEFAULT_HOT_CLIMATE_DEFLECTION_FACTOR)
        val namedCheck = requireNotNull(named.deflectionCheck) {
            "the named-factor design of a flat plate 250 mm was expected to produce a deflection check"
        }
        val implicitCheck = requireNotNull(implicit.deflectionCheck) {
            "the no-factor design of a flat plate 250 mm was expected to produce a deflection check"
        }
        assertEquals(namedCheck.calculatedDeflection, implicitCheck.calculatedDeflection, 1e-12)
        assertTrue(implicit.codeNotes.any { it.contains("x1.15") })
    }
}
