package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A design whose steel requirement is above the maximum the section may hold is refused, on every shape and every code.
 *
 * The requirement and the steel the section may hold are two numbers, and only the second is a design input. Nothing
 * enforced that between the steel design and the capacity. ECP reports an Eq 4-12-a requirement above the maximum as
 * itself rather than clamping it - the comment there says the intent is "so the page can state required X exceeds the
 * maximum Y" - and the American branch clamped it to the maximum, so on no code did the page ever print that sentence,
 * and on ECP the capacity was then formed on the requirement: a 250 mm circle at 5000 kN asked for 19,439 mm2, 39.6 per
 * cent of its gross area, was given 40 T25, a capacity was formed on those bars, a crossing existed, and it came back
 * DESIGNED with its concrete and steel behind it.
 *
 * The case is not a corner case: 250 mm at 5000 kN is 101.9 N/mm2 of gross axial stress, 3.4 times fcu, on a section
 * whose pure-compression axial at the code maximum steel is 1272 kN.
 */
class ColumnSteelCeilingTest {

    private fun design(
        width: Double,
        depth: Double,
        pu: Double,
        code: DesignCode,
        circular: Boolean
    ) = testCalculatorEngine().designColumn(
        width = width, depth = depth, pu = pu, mx = 0.0, my = 0.0,
        fcu = 30.0, fy = 360.0, code = code, isCircular = circular,
        clearHeight = 3000.0, bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0
    )

    private fun assertRefusedOnSteel(label: String, r: com.civileg.app.domain.calculations.utils.CalculatorEngine.ColumnResult) {
        assertTrue("$label: a refusal reason is on the result", !r.refusalReason.isNullOrBlank())
        assertTrue(
            "$label: and it names the requirement against the maximum: ${r.refusalReason}",
            r.refusalReason!!.contains("exceeds the most the section may hold")
        )
        // Nothing behind a refusal: no quantities, no provided steel area, and no bar arrangement for a schedule.
        assertEquals("$label: no concrete", 0.0, r.concreteVolume, 0.0)
        assertEquals("$label: no steel weight", 0.0, r.steelWeight, 0.0)
        assertEquals("$label: no cost", 0.0, r.cost, 0.0)
        assertEquals("$label: no provided steel area", 0.0, r.reinforcementArea, 0.0)
        // The count the schedule prints, through ReinforcementBar.barString, and the area a quantity would total:
        // both zero, so there is no bar callout and no weight behind the refusal. The result carries the count
        // (ReinforcementBar.numBars); this test first read a field the result does not have.
        assertEquals("$label: no bars to schedule", 0, r.reinforcement.numBars)
        assertEquals("$label: no bar area to total", 0.0, r.reinforcement.area, 0.0)
        // The requirement itself is kept, so the page can print what the design asked for.
        assertTrue("$label: the requirement is reported, got ${r.astRequiredMm2}", r.astRequiredMm2 > 0.0)
    }

    @Test
    fun `a circular column whose steel exceeds the maximum is refused, not designed on it`() {
        assertRefusedOnSteel("ECP 250 circle at 5000 kN", design(250.0, 250.0, 5000.0, DesignCode.ECP, true))
    }

    @Test
    fun `a rectangular column whose steel exceeds the maximum is refused the same way`() {
        assertRefusedOnSteel("ECP 250 square at 5000 kN", design(250.0, 250.0, 5000.0, DesignCode.ECP, false))
    }

    @Test
    fun `the American codes refuse it too, instead of clamping the requirement to the maximum`() {
        assertRefusedOnSteel("ACI 250 circle at 5000 kN", design(250.0, 250.0, 5000.0, DesignCode.ACI, true))
        assertRefusedOnSteel("SBC 250 circle at 5000 kN", design(250.0, 250.0, 5000.0, DesignCode.SBC, true))
    }

    @Test
    fun `a design inside the maximum is untouched`() {
        val circle = design(600.0, 600.0, 1500.0, DesignCode.ECP, true)
        assertTrue("a legal circle is not refused: ${circle.refusalReason}", circle.refusalReason == null)
        assertTrue("and it carries its concrete", circle.concreteVolume > 0.0)
        assertTrue("and its steel", circle.reinforcementArea > 0.0)
        val rectangle = design(400.0, 400.0, 1500.0, DesignCode.ECP, false)
        assertTrue("a legal rectangle is not refused: ${rectangle.refusalReason}", rectangle.refusalReason == null)
        assertTrue("and it carries its concrete", rectangle.concreteVolume > 0.0)
    }
}
