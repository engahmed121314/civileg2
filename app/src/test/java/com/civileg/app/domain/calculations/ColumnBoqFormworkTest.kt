package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos

/**
 * The column BOQ's formwork is the member's surface, on the member the design was made for.
 *
 * Concrete and steel come from the result, which the engine computes over the member length. Formwork was computed over
 * the storey height and as four faces of a rectangle whatever the section was, so an inclined column priced a shorter
 * member than it designed and a circular one priced a square.
 */
class ColumnBoqFormworkTest {

    private fun design(
        circular: Boolean = false,
        inclinationDeg: Double = 0.0,
        pu: Double = 1500.0
    ) = testCalculatorEngine().designColumn(
        width = 400.0, depth = 400.0, pu = pu, mx = 0.0, my = 0.0,
        fcu = 30.0, fy = 360.0, code = DesignCode.ECP, isCircular = circular,
        clearHeight = 3000.0, bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0,
        inclinationDeg = inclinationDeg
    )

    private fun formwork(result: com.civileg.app.domain.calculations.utils.CalculatorEngine.ColumnResult): Double =
        BoqEstimator.columnRows(result, 3.0, "C1").first { it.unit == "m2" }.quantity

    @Test
    fun `an inclined column's formwork is on the member length, not the storey height`() {
        // 600 kN: the inclination puts pu sin(30) = 300 kN of shear on the section, which a 400 x 400 carries without the
        // shear clause refusing it. The formwork row is geometry and does not depend on the load.
        val r = design(inclinationDeg = 30.0, pu = 600.0)
        // Designable, in the column result's own vocabulary: it came back safe and carrying steel. The column engine
        // has no refusal path to assert against.
        assertTrue(
            "a 30 degree column on a 3 m clear height is designable: safe ${r.isSafe}, steel ${r.reinforcementArea} mm2",
            r.isSafe && r.reinforcementArea > 0.0
        )
        val memberLengthM = 3000.0 / cos(Math.toRadians(30.0)) / 1000.0
        assertEquals("the axis length the result reports", 3000.0 / cos(Math.toRadians(30.0)), r.axisLengthMm, 1e-6)
        // 2 (b + h) L with L the member's own length: 5.543 m2, against the 4.800 m2 the storey height gave.
        assertEquals(2 * 0.8 * memberLengthM, formwork(r), 1e-6)
        assertTrue("the storey height is the shorter member", formwork(r) > 4.8)
    }

    @Test
    fun `a circular column's formwork is its circumference, not four faces`() {
        val r = design(circular = true)
        assertEquals("CIRCULAR", r.columnType)
        // pi D L = pi x 0.4 x 3.0 = 3.770 m2, against the 4.800 m2 the rectangle's four faces gave: 27.3 per cent over.
        assertEquals(Math.PI * 0.4 * 3.0, formwork(r), 1e-6)
        assertTrue("the rectangle's formula is the larger number", formwork(r) < 4.8)
        assertTrue(
            "the row says which face it priced",
            BoqEstimator.columnRows(r, 3.0, "C1").any { it.description.contains("the curved face") }
        )
    }

    @Test
    fun `a vertical rectangular column is unchanged`() {
        val r = design()
        assertEquals(2 * 0.8 * 3.0, formwork(r), 1e-6)
    }
}
