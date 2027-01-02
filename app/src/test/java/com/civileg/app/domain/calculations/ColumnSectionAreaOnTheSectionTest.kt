package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.column.ColumnSectionGeometry
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

/**
 * Everything the page prints from the section's gross area is taken on the section, not on the box drawn around it.
 *
 * A T or an L reaches the page (ColumnShape.TEE / ELL), the page builds its ColumnSectionGeometry and hands it to the
 * design, and the engine sizes the steel and the capacity on that section. The page's own gross area was
 * `if (isCircular) pi D squared / 4 else width * depth`, which never looked at the section, so on a T the steel
 * percentage, the minimum steel, the self-weight and the printed Ag were all the bounding box's while the capacity and
 * the steel beside them were the section's.
 *
 * The circle is the same defect with the halves swapped, and this test keeps its half fixed: there the ratio was already
 * taken on the circle, so the ratio must not move when this area becomes section-aware.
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
    fun `a circle's ratio was already on the circle and does not move`() {
        val d = 400.0
        val r = design(d, d, circular = true)
        // The ratio is the one number on this sheet this change must not touch. The provided steel comes off the
        // result rather than off the axial step, because a circular section's axial row is what the other patch in this
        // pair turns into a refusal - this assertion has to hold whichever of the two lands first.
        val circle = PI * d * d / 4.0
        assertEquals(
            "the circle's ratio is the provided steel over pi D squared / 4",
            r.reinforcement.area / circle * 100.0, printedPercent(r), 0.05
        )
    }
}
