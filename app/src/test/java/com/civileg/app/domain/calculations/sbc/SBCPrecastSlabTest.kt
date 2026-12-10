package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The precast kind must compute the entered plank, and no kind may ever return the old 5.0 x 5.0 m flat plate again. */
class SBCPrecastSlabTest {
    private val engine = SBCAdvancedSlab()

    private fun slab(h: Double = 200.0, width: Double = 1.2, length: Double = 6.0, topping: Double = 0.0, type: PrestressType = PrestressType.PRETENSIONED) =
        SlabType.Precast(h, width, length, topping, type)

    private fun design(s: SlabType.Precast = slab(), fc: Double = 35.0, dead: Double = 6.0, live: Double = 3.0, combo: LoadCombination = LoadCombination.DEAD_LIVE) =
        engine.designSlab(s, fc, 420.0, dead, live, null, combo, SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER, 1.15)

    @Test
    fun computesTheEnteredPlank_andIsNotTheFlatPlateFallback() {
        val r = design(slab(width = 1.2, length = 6.0))
        assertEquals(6.0 * 1.2, r.formworkArea, 1e-9)
        assertTrue(r.codeNotes.any { it.contains("6.00 m") })
        assertFalse(r.flexureResult.isSafe && r.flexureResult.failedCheckReasons.orEmpty().isNotEmpty())
    }

    @Test
    fun spanSensitivity_longerPlankNeedsMoreSteelOrFails() {
        val short = design(slab(length = 4.0))
        val long = design(slab(length = 8.0))
        assertTrue(long.flexureResult.requiredReinforcement >= short.flexureResult.requiredReinforcement)
        assertTrue(long.shearCheck.appliedShear > short.shearCheck.appliedShear)
    }

    @Test
    fun inputChange_thicknessMovesTheSection() {
        val thin = design(slab(h = 150.0))
        val thick = design(slab(h = 250.0))
        assertTrue(thin.flexureResult.utilizationRatio != thick.flexureResult.utilizationRatio)
    }

    @Test
    fun topping_isNotCreditedAndSaysWhy() {
        val r = design(slab(topping = 50.0))
        assertTrue(r.flexureResult.warningsEn.orEmpty().any { it.contains("horizontal shear") })
        assertTrue(r.flexureResult.warningsEn.orEmpty().any { it.contains("treated as superimposed load only") })
    }

    @Test
    fun prestressIsNotCredited_andHandlingIsNotAssessed() {
        val r = design(slab(type = PrestressType.POSTTENSIONED))
        assertTrue(r.flexureResult.warningsEn.orEmpty().any { it.contains("Prestress is not credited") })
        assertTrue(r.flexureResult.warningsEn.orEmpty().any { it.contains("Lifting and handling") })
        assertTrue(r.flexureResult.warningsEn.orEmpty().any { it.contains("25.4.8.1") })
    }

    @Test
    fun deflection_isNeverAcceptedAsExempt() {
        val r = design(slab(h = 150.0, length = 8.0))
        val check = r.deflectionCheck ?: throw AssertionError("deflectionCheck was null: the not-calculated row must exist so its reason can be read")
        assertFalse("calculated was ${check.calculated}", check.calculated)
        assertFalse("isSafe was ${check.isSafe} on a row whose message reads: ${check.message}", check.isSafe)
        assertTrue("message was: ${check.message}", check.message.contains("not calculated"))
        assertTrue("message was: ${check.message}", check.message.contains("7.3.1.1"))
        assertFalse(r.flexureResult.serviceabilityAssessed)
    }

    @Test
    fun overloadedPlank_failsWithNamedReason() {
        val r = design(slab(h = 100.0, length = 9.0))
        assertTrue(r.flexureResult.failedCheckReasons.orEmpty().isNotEmpty())
        assertFalse(r.flexureResult.isSafe)
    }

    @Test
    fun noKindReturnsTheFabricatedFlatPlate() {
        val supports = SlabSupportConditions(EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED)
        val kinds: List<SlabType> = listOf(
            SlabType.OneWay(200.0, 4.0, 1.0),
            SlabType.TwoWay(200.0, 4.0, 7.0, supports),
            SlabType.PostTensioned(200.0, 4.0, 7.0, TendonType.BONDED, 800.0, 50.0, supports),
            SlabType.Precast(200.0, 1.2, 6.0, 0.0, PrestressType.PRETENSIONED)
        )
        for (kind in kinds) {
            val r = engine.designSlab(kind, 35.0, 420.0, 6.0, 3.0, null, LoadCombination.DEAD_LIVE, SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER, 1.15)
            assertTrue("${kind.displayName} still returns the 5x5 plate", Math.abs(r.formworkArea - 25.0) > 1e-9)
            assertTrue("${kind.displayName} has no code notes", r.codeNotes.isNotEmpty())
        }
    }
}
