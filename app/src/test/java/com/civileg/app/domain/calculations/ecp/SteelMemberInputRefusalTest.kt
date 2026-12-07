package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.*
import io.mockk.mockk
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The member page's demands are refused when the page cannot mean them, and are never
 * clamped into a different number.
 *
 * Before this, CalculatorEngine.calculateSteelMember opened with
 *   Pu/Mu/Vu = coerceAtLeast(0.0),  Lmm/Lbmm = coerceAtLeast(1.0)
 * so a negative axial demand became 0.0 kN - a member that passes at zero utilisation -
 * and Lb = 0 became 1 mm, which turned the engine's documented "continuously braced"
 * input into a lateral-torsional buckling check at a length nobody typed.
 *
 * These tests pin the refusal, not the coercion: each refused case expects the exception.
 */
class SteelMemberInputRefusalTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))
    private val inputs = SteelInputs(
        axialLoad = 300.0, moment = 40.0, shear = 20.0,
        unbracedLength = 3000.0, length = 3000.0, grade = SteelGrade.ST37
    )

    private fun section() = SteelSectionType.ISection(
        h = 300.0, bf = 150.0, tf = 10.7, tw = 7.1,
        grade = SteelGrade.ST37, customName = "refusal test"
    )

    private fun run(i: SteelInputs) =
        engine.calculateSteelMember(section(), SteelMemberType.COLUMN, i, DesignCode.ECP)

    @Test(expected = IllegalArgumentException::class)
    fun `a negative axial demand is refused, not turned into zero load`() {
        run(inputs.copy(axialLoad = -50.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a negative moment is refused, not turned into zero moment`() {
        run(inputs.copy(moment = -10.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a negative shear is refused`() {
        run(inputs.copy(shear = -10.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a zero length is refused, not turned into 1 mm`() {
        run(inputs.copy(length = 0.0))
    }

    @Test
    fun `Lb = 0 is accepted and no lateral-torsional check is run for it`() {
        val r = run(inputs.copy(unbracedLength = 0.0))
        assertNull(r.refusal)
        assertTrue(
            "Lb = 0 means continuously braced, so no Lb line belongs on the sheet: ${r.codeNotes}",
            r.codeNotes.none { it.contains("Lb=") }
        )
    }
}
