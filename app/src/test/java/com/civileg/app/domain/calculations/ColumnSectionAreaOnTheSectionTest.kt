package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.column.ColumnSectionGeometry
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.StepStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Everything the page prints from the section's gross area is taken on the section, not on the box drawn around it.
 *
 * A T or an L reaches the page (ColumnShape.TEE / ELL), the page builds its ColumnSectionGeometry and hands it to the
 * design, and the engine sizes the steel and the capacity on that section. The page's own gross area was
 * `if (isCircular) pi D squared / 4 else width * depth`, which never looked at the section, so on a T the steel
 * percentage, the minimum steel, the self-weight and the printed Ag were all the bounding box's while the capacity and
 * the steel beside them were the section's.
 *
 * The circle is the mirror case and its sheet states neither an area nor a ratio for the design steps: this engine has no
 * circular P-M interaction, so the design steps are not run and the sheet says why. The circle test keeps that refusal
 * fixed, because a ratio printed beside a refusal would be a number no check produced.
 *
 * The assertions read the sheet's own strings, because the defect is two printed numbers disagreeing: the area the
 * axial step states and the area the reinforcement step divided by.
 */
class ColumnSectionAreaOnTheSectionTest {

    private fun design(
        width: Double, depth: Double, circular: Boolean = false,
        section: ColumnSectionGeometry? = null
    ) = testCalculatorEngine().designColumn(
        width = width, depth = depth, pu = 1500.0, mx = 0.0, my = 0.0,
        fcu = 30.0, fy = 420.0, code = DesignCode.ECP, isCircular = circular,
        clearHeight = 3000.0, bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0,
        section = section
    )

    private fun stepText(r: CalculatorEngine.ColumnResult, n: Int): String =
        r.calculationSteps.first { it.stepNumber == n }.formulaWithValues

    private fun number(text: String, pattern: String): Double {
        val m = Regex(pattern).find(text)
        assertTrue("the sheet states $pattern, and it printed: $text", m != null)
        return m!!.groupValues[1].toDouble()
    }

    /** The gross area the axial step states. */
    private fun printedArea(r: CalculatorEngine.ColumnResult): Double =
        number(stepText(r, 4), """Ag = ([0-9.]+) mm""")

    /** The provided steel the axial step states beside it. */
    private fun printedProvidedSteel(r: CalculatorEngine.ColumnResult): Double =
        number(stepText(r, 4), """As = ([0-9.]+) mm""")

    /** The percentage the reinforcement step states. */
    private fun printedPercent(r: CalculatorEngine.ColumnResult): Double =
        number(stepText(r, 3), """ρ = ([0-9.]+)%""")

    @Test
    fun `a rectangle prints the area it always printed, and its ratio on that area`() {
        val r = design(400.0, 400.0)
        assertEquals(160000.0, printedArea(r), 0.5)
        assertEquals(
            "the ratio is the provided steel over the area the same sheet states",
            printedProvidedSteel(r) / printedArea(r) * 100.0, printedPercent(r), 0.01
        )
    }

    @Test
    fun `a T prints its own area, not the box around it`() {
        val tee = ColumnSectionGeometry.tee(700.0, 250.0, 350.0, 400.0)
        // The page's own two numbers for a T are its bounding box: flange width across, flange plus web down.
        val r = design(700.0, 650.0, section = tee)
        assertEquals("the T's area is 315,000 mm2", 315000.0, printedArea(r), 0.5)
        assertFalse("and the 455,000 mm2 box is not printed as Ag", kotlin.math.abs(printedArea(r) - 455000.0) < 1.0)
        assertEquals(
            "the ratio is the provided steel over the section's own area",
            printedProvidedSteel(r) / printedArea(r) * 100.0, printedPercent(r), 0.01
        )
    }

    @Test
    fun `a circle's sheet states the refusal and no ratio`() {
        val d = 400.0
        val r = design(d, d, circular = true)
        // This engine has no circular P-M interaction, so the reinforcement step is not run on a circular section and
        // the step says why (CalculatorEngine's refusal for a circular section). The sheet's real behaviour is the
        // refusal; a percentage beside it would be a number no check produced.
        val step = r.calculationSteps.first { it.stepNumber == 3 }
        assertEquals("the reinforcement step is not run on a circular section", StepStatus.NOT_RUN, step.status)
        assertTrue(
            "the step states the refusal, and it printed: ${step.formulaWithValues}",
            step.formulaWithValues.contains("the section is circular and this engine has no circular P-M interaction")
        )
        assertFalse(
            "and no ratio is printed beside it: ${step.formulaWithValues}",
            step.formulaWithValues.contains("ρ =")
        )
    }
}
