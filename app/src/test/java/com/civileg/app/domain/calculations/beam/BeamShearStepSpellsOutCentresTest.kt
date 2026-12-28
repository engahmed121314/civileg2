package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shear substitution line states its stirrup in words, not in the callout form.
 *
 * The sheet gate reads every text carrying an "@" as a bar callout and requires count, diameter and spacing in it.
 * The beam's shear row is a substitution line: it prints the two shear capacities and the stirrup the design chose,
 * and it carries no count, so a callout form makes the gate report a callout that lost its count. The row is prose,
 * so it says "at ... mm centres" and keeps both numbers.
 *
 * The same shape sat in the slab's top-mesh note (designSlab), which is why the sweep below reads every step a slab
 * design produces rather than the one row that failed.
 */
class BeamShearStepSpellsOutCentresTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    /** Section 300 x 500 mm over 5.00 m, dead 15.00 kN/m, live 9.00 kN/m, ECP. */
    private fun design(support: CalculatorEngine.SupportType) = engine.designBeam(
        width = 300.0, height = 500.0, span = 5.0, fcu = 25.0, fy = 360.0,
        deadLoad = 15.0, liveLoad = 9.0, preferredDiameter = 16, code = DesignCode.ECP,
        supportType = support
    )

    private fun step(r: CalculatorEngine.BeamResult, number: Int) =
        r.calculationSteps.first { it.stepNumber == number }

    @Test
    fun `the shear step spells the stirrup out and carries no callout at-sign`() {
        for (support in listOf(CalculatorEngine.SupportType.HINGED_HINGED, CalculatorEngine.SupportType.FIXED_FIXED)) {
            val shear = step(design(support), 5)
            assertEquals("Shear Reinforcement", shear.title)
            assertFalse(
                "a substitution line is not a callout: ${shear.formulaWithValues}",
                shear.formulaWithValues.contains("@")
            )
            assertTrue(
                "the stirrup still states its diameter and its spacing: ${shear.formulaWithValues}",
                shear.formulaWithValues.contains(" at ") && shear.formulaWithValues.contains("mm centres")
            )
            // The numbers that were in the line before the notation changed are still in it.
            assertTrue(
                "the line lost its diameter: ${shear.formulaWithValues}",
                Regex("""ø\d+ at \d+ mm centres""").containsMatchIn(shear.formulaWithValues)
            )
        }
    }

    /**
     * The sweep: no step text a design produces may carry the callout form unless it is a callout. A slab at 200 mm
     * thick is the case that prints the top-mesh note; a solid slab at 140 mm is the ordinary case, and both are
     * read, so a note that only appears on the thick slab cannot slip past.
     */
    @Test
    fun `no calculation step in a slab design carries a callout at-sign`() {
        for (ts in listOf(140.0, 200.0)) {
            val r = engine.designSlab(
                lxM = 4.0, lyM = 5.0, deadLoad = 2.0, liveLoad = 3.0, fcu = 25.0, fy = 360.0,
                ts = ts, preferredDiameter = 12, code = DesignCode.ECP
            )
            val offenders = r.calculationSteps.flatMap { s ->
                listOf(s.formula, s.formulaWithValues, s.result).filter { it.contains("@") }
            }
            assertTrue("ts=$ts printed a callout form in a step: $offenders", offenders.isEmpty())
        }
    }
}
