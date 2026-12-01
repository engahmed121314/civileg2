package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.*
import org.junit.Test

/** Callable ACIJoistSlab path: unknown deflection conditions never yield SAFE. */
class ACIJoistSlabTest {
    private fun design(span: Double, support: SlabSupportCondition, loading: DeflectionLoadingApplicability) =
        ACIJoistSlab().designHordiSlab(
            fcu = 30.0, fy = 420.0, ribWidth = 150.0, ribSpacing = 600.0,
            totalThickness = 250.0, toppingThickness = 60.0, span = span,
            designMoment = 5.0, designShear = 15.0, loadCombination = LoadCombination.DEAD_LIVE,
            supportCondition = support, loadingApplicability = loading)

    private val ordinary = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS

    @Test fun `unspecified support is not safe and says not assessed`() {
        val r = design(3000.0, SlabSupportCondition.UNSPECIFIED, ordinary)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.startsWith("Deflection not assessed") })
        assertEquals(false, r.assessedFailure) // missing input, not a failed check
    }

    @Test fun `undeclared loading is not safe and says not assessed`() {
        val r = design(3000.0, SlabSupportCondition.SIMPLY_SUPPORTED, DeflectionLoadingApplicability.UNDECLARED)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.startsWith("Deflection not assessed") })
    }

    @Test fun `declared passing deflection check is still not safe because shear is not assessed`() {
        // span 3000 mm: l/h = 3000/250 = 12 <= 16 (simply supported, fy 420)
        val r = design(3000.0, SlabSupportCondition.SIMPLY_SUPPORTED, ordinary)
        assertTrue(r.warnings.none { it.startsWith("Deflection not assessed") })
        assertTrue(r.warnings.any { it.startsWith("Shear capacity NOT ASSESSED") })
        assertTrue(r.shearCapacity.isNaN())
        assertFalse(r.isSafe)
        assertEquals(false, r.assessedFailure) // missing sourced formula, not a failed check
    }

    @Test fun `declared failing deflection check is not safe with the failure warning`() {
        // span 6000 mm: l/h = 6000/250 = 24 > 16
        val r = design(6000.0, SlabSupportCondition.SIMPLY_SUPPORTED, ordinary)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.contains("Deflection deemed-to-satisfy FAILED") })
        assertEquals(true, r.assessedFailure)
    }
}
