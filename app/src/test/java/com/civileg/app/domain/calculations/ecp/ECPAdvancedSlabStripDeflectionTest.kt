package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.slab.EcpStripServiceability
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpExposureClass

/**
 * ECP 203-2025 Table 4-13, exposure class 1 with the very-dry carbonation row of Table 2-21: 20 mm of cover at fcu
 * above 25 N/mm2. That is the case the old hard-coded 20 mm was silently assuming, so it is named here once and
 * every number in this file is stated on it. A test about another class states its own.
 */
private val EXPOSURE_CLASS = EcpExposureClass.FIRST
private val DURABILITY_ROW = EcpDurabilityRow.CARBONATION_VERY_DRY


/**
 * Deflection is optional. With nothing declared it does not run: no row, no verdict, nothing in the missing-input
 * list and nothing in the notes. With the declarations in, a simply supported one-way strip is computed from
 * ECP 203-2025 Eqs 4-70 to 4-80; the arithmetic is hand-checked in EcpStripServiceabilityTest. Every other member
 * reports no number at all: the estimate that used to be printed for them (5wL4/(384EI) on a fixed 5 kN/m2 live
 * load and a fixed steel ratio of 0.005) is gone.
 */
class ECPAdvancedSlabStripDeflectionTest {
    private val engine = ECPAdvancedSlab()

    private fun oneWay(declarations: EcpStripServiceability.Declarations?) = engine.designSlab(
        SlabType.OneWay(200.0, 6.0, 1.0), 30.0, 420.0, 4.0, 2.0, null, LoadCombination.DEAD_LIVE, serviceability = declarations,
        exposureClass = EXPOSURE_CLASS,
        durability = DURABILITY_ROW
    )

    private fun supports() = SlabSupportConditions(
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
    )

    private val declarations = EcpStripServiceability.Declarations(
        sustainedLiveFraction = 0.5,
        compressionSteelMm2 = 0.0,
        horizon = EcpStripServiceability.Duration.FIVE_YEARS_OR_MORE,
        attachedElements = EcpStripServiceability.AttachedElements.NONE
    )

    @Test
    fun withNothingDeclaredTheCheckDoesNotRunAndSaysNothing() {
        val r = oneWay(null)
        // Nothing else in this test proves the slab was designed, so an engine that returned nothing would satisfy
        // all four absences below. The strip's own required steel is that proof; the number itself is pinned in
        // EcpStripServiceabilityTest, so only its presence is claimed here.
        assertTrue("the strip must have been designed for the absences to mean anything", r.flexureResult.requiredReinforcement > 0)
        assertNull(r.deflectionCheck)
        assertTrue(r.warnings.none { it.contains("eflection") })
        assertTrue((r.flexureResult.missingInputWarnings ?: emptyList()).none { it.contains("eflection") })
        assertTrue(r.codeNotes.none { it.contains("eflection") })
    }

    @Test
    fun withDeclarationsTheStripComputesFromTheDesignedSteel() {
        val r = oneWay(declarations)
        val d = r.deflectionCheck!!
        assertTrue("the strip must produce a deflection", d.calculatedDeflection > 0.0)
        assertTrue(d.message, d.message.contains("Eqs 4-70 to 4-80"))
        assertTrue(d.message, d.message.contains("As = "))
        assertEquals(24.0, d.allowableDeflection, 1e-9)   // L/250 of 6000 mm
        assertEquals(d.calculatedDeflection / d.allowableDeflection, d.ratio, 1e-12)
        assertTrue((r.flexureResult.missingInputWarnings ?: emptyList()).none { it.contains("eflection") })
    }

    @Test
    fun aMissingSingleDeclarationIsNamedInTheNotesAndNoNumberIsReported() {
        val partial = declarations.copy(attachedElements = EcpStripServiceability.AttachedElements.SENSITIVE)
        val r = oneWay(partial)
        assertNull(r.deflectionCheck)
        assertTrue(r.codeNotes.any { it.contains("finishes installation time") })
        assertFalse(r.codeNotes.any { it.contains("sustained live fraction") })
        // The check is optional, so an incomplete declaration is not a missing input that holds the page back.
        assertTrue((r.flexureResult.missingInputWarnings ?: emptyList()).none { it.contains("eflection") })
        assertTrue(r.warnings.none { it.contains("eflection") })
    }

    @Test
    fun aSolidSlabReportsNoDeflectionNumber() {
        val r = engine.designSlab(SlabType.Solid(200.0, 6.0, 6.0, supports()), 30.0, 420.0, 6.0, 3.0, null, LoadCombination.DEAD_LIVE, serviceability = declarations,
        exposureClass = EXPOSURE_CLASS,
        durability = DURABILITY_ROW
    )
        assertNull(r.deflectionCheck)
        assertTrue(r.codeNotes.any { it.contains("Deflection is not computed for Solid Slab") })
    }

    @Test
    fun aTwoWaySlabReportsNoDeflectionNumber() {
        val r = engine.designSlab(SlabType.TwoWay(200.0, 5.0, 6.0, supports()), 25.0, 420.0, 4.0, 2.0, null, LoadCombination.DEAD_LIVE, serviceability = declarations,
        exposureClass = EXPOSURE_CLASS,
        durability = DURABILITY_ROW
    )
        assertNull(r.deflectionCheck)
        assertTrue(r.warnings.none { it.contains("eflection") })
    }

    @Test
    fun aTwoWaySlabWithTheSwitchOffStillSaysWhyThereIsNoNumber() {
        val r = engine.designSlab(SlabType.TwoWay(200.0, 5.0, 6.0, supports()), 25.0, 420.0, 4.0, 2.0, null, LoadCombination.DEAD_LIVE,
        exposureClass = EXPOSURE_CLASS,
        durability = DURABILITY_ROW
    )
        assertNull(r.deflectionCheck)
        assertTrue(r.codeNotes.any { it.contains("Deflection is not computed for Two-Way") })
    }

    @Test
    fun aContinuousOneWaySlabReportsNoDeflectionNumber() {
        val r = engine.designSlab(SlabType.OneWay(200.0, 6.0, 1.0, EdgeCondition.CONTINUOUS), 30.0, 420.0, 4.0, 2.0, null, LoadCombination.DEAD_LIVE, serviceability = declarations,
        exposureClass = EXPOSURE_CLASS,
        durability = DURABILITY_ROW
    )
        assertNull(r.deflectionCheck)
    }
}
