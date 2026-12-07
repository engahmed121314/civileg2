package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.slab.EcpStripServiceability
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The simply supported one-way strip is computed from ECP 203-2025 Eqs 4-70 to 4-80; every other shape keeps the
 * old 5wL4/(384EI) estimate, unchanged. The numeric proof of the strip calculation itself is the hand check in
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
    fun withoutDeclarationsTheStripRefusesAndSaysWhatIsMissing() {
        val r = oneWay(null)
        val d = r.deflectionCheck
        assertEquals(0.0, d.calculatedDeflection, 0.0)
        assertEquals(24.0, d.allowableDeflection, 1e-9)   // L/250 still reported, the span is real
        assertFalse(d.isSafe)
        assertTrue(d.message, d.message.contains("Deflection was not checked"))
        assertTrue(d.message, d.message.contains("sustained live fraction"))
        assertTrue(d.message, d.message.contains("compression steel"))
        assertTrue(d.message, d.message.contains("load duration"))
        assertTrue(d.message, d.message.contains("attached elements"))
        // The refusal travels in the structured field the verdict readers use, not only in prose.
        assertTrue(r.flexureResult.missingInputWarnings!!.any { it.contains("Deflection was not checked") })
        assertTrue(r.warnings.any { it.contains("Deflection was not checked") })
        assertFalse(r.warnings.any { it.contains("Deflection limit exceeded") })
    }

    @Test
    fun withDeclarationsTheStripComputesFromTheDesignedSteel() {
        val r = oneWay(declarations)
        val d = r.deflectionCheck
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
    fun aMissingSingleDeclarationRefusesAndNamesOnlyThatOne() {
        val partial = declarations.copy(attachedElements = EcpStripServiceability.AttachedElements.SENSITIVE)
        val d = oneWay(partial).deflectionCheck
        assertEquals(0.0, d.calculatedDeflection, 0.0)
        assertTrue(d.message, d.message.contains("finishes installation time"))
        assertFalse(d.message, d.message.contains("sustained live fraction"))
    }

    @Test
    fun otherShapesKeepTheOldEstimateUnchanged() {
        val r = engine.designSlab(SlabType.Solid(200.0, 6.0, 6.0, SlabSupportConditions(
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED)), 30.0, 420.0, 6.0, 3.0, null, LoadCombination.DEAD_LIVE)
        assertEquals(legacyNumber, r.deflectionCheck.calculatedDeflection, 1e-6)
    }
}
