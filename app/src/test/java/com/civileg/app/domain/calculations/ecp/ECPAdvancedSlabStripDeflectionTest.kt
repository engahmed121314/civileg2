package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.slab.EcpStripServiceability
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The simply supported one-way strip is computed from ECP 203-2025 Eqs 4-70 to 4-80; every other shape, and a strip
 * that cannot be computed, has no deflection row at all. The numeric proof of the strip calculation itself is the hand check in
 * EcpStripServiceabilityTest (a separate Python calculation). These tests prove the routing: that the strip refuses
 * when the user has declared nothing, that it computes when the declarations are there, and that the old estimate's
 * number no longer appears for the routed member.
 */
class ECPAdvancedSlabStripDeflectionTest {
    private val engine = ECPAdvancedSlab()

    private fun oneWay(declarations: EcpStripServiceability.Declarations?) = engine.designSlab(
        SlabType.OneWay(200.0, 6.0, 1.0), 30.0, 420.0, 4.0, 2.0, null, LoadCombination.DEAD_LIVE, declarations
    )

    private val declarations = EcpStripServiceability.Declarations(
        sustainedLiveFraction = 0.5,
        compressionSteelMm2 = 0.0,
        horizon = EcpStripServiceability.Duration.FIVE_YEARS_OR_MORE,
        attachedElements = EcpStripServiceability.AttachedElements.NONE
    )

    /** The old estimate's number for this member: 5 x 5 x 6000^4 / (384 Ec Icr) x 3 with the fixed 5 kN/m2 live load. */
    private val legacyNumber = 31.509607356476174

    @Test
    fun withoutDeclarationsThereIsNoDeflectionRowAndNoVerdict() {
        val r = oneWay(null)
        assertNull(r.deflectionCheck)
        assertTrue((r.flexureResult.missingInputWarnings ?: emptyList()).none { it.contains("eflection") })
        assertTrue(r.warnings.none { it.contains("eflection") })
    }

    @Test
    fun withDeclarationsTheStripComputesFromTheDesignedSteel() {
        val r = oneWay(declarations)
        val d = r.deflectionCheck!!
        assertTrue("the strip must produce a deflection", d.calculatedDeflection > 0.0)
        assertTrue(d.message, d.message.contains("Eqs 4-70 to 4-80"))
        assertTrue(d.message, d.message.contains("As = "))
        assertEquals(24.0, d.allowableDeflection, 1e-9)
        assertEquals(d.calculatedDeflection / d.allowableDeflection, d.ratio, 1e-12)
        // The old estimate is gone for this member: it ran on a fixed 5 kN/m2 live load and rho 0.005.
        assertFalse(d.calculatedDeflection == legacyNumber)
        // The missing-input list only exists when something is refused, so null here means nothing was: reading it with
        // !! crashed the success case instead of asserting it.
        assertTrue((r.flexureResult.missingInputWarnings ?: emptyList()).none { it.contains("NOT ASSESSED") })
    }

    @Test
    fun aMissingSingleDeclarationGivesNoRow() {
        val partial = declarations.copy(attachedElements = EcpStripServiceability.AttachedElements.SENSITIVE)
        assertNull(oneWay(partial).deflectionCheck)
    }

    private fun supports() = SlabSupportConditions(
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
    )

    @Test
    fun aSolidSlabHasNoDeflectionRowAndNoDeflectionWording() {
        val r = engine.designSlab(SlabType.Solid(200.0, 6.0, 6.0, supports()), 30.0, 420.0, 6.0, 3.0, null, LoadCombination.DEAD_LIVE)
        assertNull(r.deflectionCheck)
        assertTrue(r.warnings.none { it.contains("eflection") })
        assertTrue((r.flexureResult.missingInputWarnings ?: emptyList()).none { it.contains("eflection") })
    }

    @Test
    fun aContinuousOneWaySlabHasNoDeflectionRow() {
        val r = engine.designSlab(SlabType.OneWay(200.0, 6.0, 1.0, EdgeCondition.CONTINUOUS), 30.0, 420.0, 4.0, 2.0, null, LoadCombination.DEAD_LIVE, declarations)
        assertNull(r.deflectionCheck)
    }

    @Test
    fun aTwoWaySlabHasNoDeflectionRowAndNoPassVerdict() {
        val r = engine.designSlab(SlabType.TwoWay(200.0, 5.0, 6.0, supports()), 25.0, 420.0, 4.0, 2.0, null, LoadCombination.DEAD_LIVE)
        assertNull(r.deflectionCheck)
        assertTrue(r.warnings.none { it.contains("eflection") })
    }
}
