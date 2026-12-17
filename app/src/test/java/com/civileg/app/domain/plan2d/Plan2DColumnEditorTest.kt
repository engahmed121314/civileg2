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
        assertFalse(design(bare).assessmentComplete)
        assertFalse(design(bare.copy(alpha1 = 1.0, alpha2 = 1.0)).assessmentComplete)
    }

    @Test fun `a pair no preset produces is assessed on its own numbers`() {
        // 3 and 7 are ratios from stiffness, not from a chip: the engine reads the two numbers and completes.
        assertTrue(design(bare.copy(bracing = ColumnBracing.Braced, alpha1 = 3.0, alpha2 = 7.0)).assessmentComplete)
    }

    @Test fun `an unbraced column is assessed and its effective length is at least the braced one`() {
        val braced = bare.copy(bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0)
        val unbraced = bare.copy(bracing = ColumnBracing.Unbraced, alpha1 = 1.0, alpha2 = 1.0)
        assertTrue(design(unbraced).assessmentComplete)
        assertTrue(
            design(unbraced).slendernessEffectiveLengthMm >= design(braced).slendernessEffectiveLengthMm
        )
    }
}
