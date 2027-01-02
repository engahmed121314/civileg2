package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.StepStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

/**
 * The column sheet prints one gross area, and it is the area its own steel ratio was taken on.
 *
 * The sheet formed the area twice: once for the ratio the reinforcement step prints, pi D squared / 4 when the section
 * is circular, and once inside the axial step, as width x depth. On a circle those are different numbers - 49,087 against
 * 62,500 on a 250 mm circle - so the same sheet stated one and divided by the other. The ratio was the right one: it is
 * the area the engine sized the steel against. What was wrong was the printed area, and the fix moves the printed area
 * onto the ratio's expression rather than the other way round.
 *
 * A circular section is refused by this engine, so its sheet prints no worked area at all now: the two steps that work
 * out a design carry the refusal instead of a number. The rectangular case is the one that still prints an area, and it
 * prints exactly what it printed before.
 */
class ColumnSheetStatesTheSectionsOwnAreaTest {

    private fun design(circular: Boolean, size: Double) = testCalculatorEngine().designColumn(
        width = size, depth = size, pu = 400.0, mx = 20.0, my = 10.0,
        fcu = 30.0, fy = 420.0, code = DesignCode.ECP, isCircular = circular,
        clearHeight = 3000.0, bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0
    )

    @Test
    fun `a rectangular sheet states width times depth, as it always did`() {
        val r = design(circular = false, size = 400.0)
        val step = r.calculationSteps.first { it.stepNumber == 4 }
        assertTrue(
            "the axial step states the section's own area: ${step.formulaWithValues}",
            step.formulaWithValues.contains("160000")
        )
        assertFalse("a rectangle is not a refusal", step.status == StepStatus.NOT_RUN)
    }

    @Test
    fun `a circular sheet never states the square around the circle`() {
        val r = design(circular = true, size = 400.0)
        val step = r.calculationSteps.first { it.stepNumber == 4 }
        assertFalse(
            "the square around the circle may not appear as Ag: ${step.formulaWithValues}",
            step.formulaWithValues.contains("160000")
        )
        // 400 mm circle: pi D squared / 4 = 125,663.7 mm2. It is not printed either, because the section is refused
        // and a worked area under a refusal is a design the page says it did not make.
        assertFalse(
            "and the circle's area is not printed on a refused sheet: ${step.formulaWithValues}",
            step.formulaWithValues.contains("125663")
        )
        assertTrue("the refusal is named in the row", step.formulaWithValues.contains("Not formed"))
    }

    @Test
    fun `a refused section's sheet carries no worked design in the two steps that make one`() {
        val r = design(circular = true, size = 400.0)
        for (n in listOf(3, 4)) {
            val step = r.calculationSteps.first { it.stepNumber == n }
            assertEquals("step $n is not run on a refused section", StepStatus.NOT_RUN, step.status)
            assertFalse("and it prints no area: ${step.formulaWithValues}", step.formulaWithValues.contains("mm²"))
        }
        // What was assessed keeps its numbers: the refusal is about the design, not about the loads.
        val loadStep = r.calculationSteps.first { it.stepNumber == 1 }
        assertTrue("the load row still prints its number", loadStep.formulaWithValues.isNotEmpty())
        assertTrue("and it is not marked as unrun", loadStep.status != StepStatus.NOT_RUN)
    }

    @Test
    fun `the circle and the square are different areas, which is why this test exists`() {
        assertEquals(125663.7, PI * 400.0 * 400.0 / 4.0, 0.1)
        assertEquals(160000.0, 400.0 * 400.0, 0.0)
    }
}
