package com.civileg.app.domain.plan2d

import com.civileg.app.domain.calculations.column.ColumnSlendernessInputs
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.*
import org.junit.Test

/**
 * The editor's two halves: the three presets it offers, and the fact that what reaches the engine is the pair of
 * numbers he ends up with rather than the name of a preset. A preset is a shortcut for typing, so a pair that no
 * preset produces has to be assessed on its own numbers.
 */
class Plan2DColumnEditorTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))
    private val bare = ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)

    private fun design(t: ColumnTypeDef) = engine.designColumn(
        width = t.widthMm, depth = t.depthMm, pu = t.puKn,
        fcu = t.fcuMpa, fy = t.fyMpa, code = t.code, clearHeight = 3000.0,
        bracing = t.bracing, alpha1 = t.alpha1, alpha2 = t.alpha2
    )

    @Test fun `the presets are the clause's own three pairs, and nothing else`() {
        assertEquals(1.0 to 1.0, ColumnSlendernessInputs.alphas(ColumnSlendernessInputs.FIXED_FIXED))
        assertEquals(1.0 to 10.0, ColumnSlendernessInputs.alphas(ColumnSlendernessInputs.FIXED_PINNED))
        assertEquals(10.0 to 10.0, ColumnSlendernessInputs.alphas(ColumnSlendernessInputs.PINNED_PINNED))
        assertNull(ColumnSlendernessInputs.alphas(""))
    }

    @Test fun `no bracing condition leaves the column unconfirmed`() {
        // What moves is isSafe, not assessmentComplete: the engine reports the assessment as complete and the
        // slenderness row as NOT assessed, and an unassessed check is not a pass, so confirmedSafe - the flag the
        // plan prints as not confirmed - is false. Measured, not assumed: assessmentComplete is true in this case.
        val missing = design(bare)
        assertTrue(missing.assessmentComplete)
        assertFalse(missing.isSafe)
        assertFalse(missing.confirmedSafe)
        assertFalse(missing.slendernessAssessed)
        assertTrue(missing.slendernessNotAssessedInputs.contains("BRACING"))

        // The two ratios without the bracing condition are still a missing input, and the bracing condition
        // without them is too: both are required before the row is assessed.
        assertFalse(design(bare.copy(alpha1 = 1.0, alpha2 = 1.0)).confirmedSafe)
        assertFalse(design(bare.copy(bracing = ColumnBracing.Braced)).confirmedSafe)
    }

    @Test fun `a pair no preset produces is assessed on its own numbers`() {
        // 3 and 7 are ratios from stiffness, not from a chip: the engine reads the two numbers, assesses the row
        // and reaches a confirmed result.
        val typed = design(bare.copy(bracing = ColumnBracing.Braced, alpha1 = 3.0, alpha2 = 7.0))
        assertTrue(typed.slendernessAssessed)
        assertTrue(typed.confirmedSafe)
    }

    @Test fun `an unbraced column is assessed and its effective length is at least the braced one`() {
        val braced = bare.copy(bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0)
        val unbraced = bare.copy(bracing = ColumnBracing.Unbraced, alpha1 = 1.0, alpha2 = 1.0)
        assertTrue(design(unbraced).slendernessAssessed)
        assertTrue(
            design(unbraced).slendernessEffectiveLengthMm >= design(braced).slendernessEffectiveLengthMm
        )
    }
}
