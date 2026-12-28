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
        // The circle is designed now, so it prices like any other member: concrete, steel and its own circumference of
        // formwork, three rows and no refusal among them.
        val rows = BoqEstimator.columnRows(r, 3.0, "C1")
        assertEquals("three rows for a circle that is designed: concrete, steel and formwork", 3, rows.size)
        assertTrue("no row calls it refused: ${rows.map { it.description }}", rows.none { it.description.contains("the design was refused") })
    }

    @Test
    fun `a refused design is one labelled geometry row, never a formwork figure beside two zeros`() {
        // The circle designs now, so the case this test needs is one that is still refused: a 250 mm circle under
        // 5000 kN, above the largest axial load its own diagram reaches, so no moment capacity can be formed at that
        // load and the result is refused with the model's sentence.
        val r = testCalculatorEngine().designColumn(
            width = 250.0, depth = 250.0, pu = 5000.0, mx = 0.0, my = 0.0,
            fcu = 30.0, fy = 360.0, code = DesignCode.ECP, isCircular = true,
            clearHeight = 3000.0, bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0
        )
        // The engine zeroes the design on a refusal: pi D L of formwork beside 0.000 m3 of concrete and 0 kg of steel
        // reads as a measured takeoff of a member that was never designed.
        assertEquals("no concrete behind a refusal", 0.0, r.concreteVolume, 0.0)
        assertEquals("no steel behind a refusal", 0.0, r.steelWeight, 0.0)
        assertTrue("and the result carries the reason", !r.refusalReason.isNullOrBlank())
        val rows = BoqEstimator.columnRows(r, 3.0, "C1")
        assertEquals("one row", 1, rows.size)
        assertEquals("it is the formwork", "m2", rows[0].unit)
        assertEquals("and it is the circumference: pi x 0.25 x 3.0", Math.PI * 0.25 * 3.0, rows[0].quantity, 1e-6)
        assertTrue(
            "the label says geometry, refusal and why: ${rows[0].description}",
            rows[0].description.contains("geometry only") &&
                rows[0].description.contains("the design was refused")
        )
    }

    @Test
    fun `a designed column still takes off concrete, steel and formwork`() {
        val rows = BoqEstimator.columnRows(design(), 3.0, "C1")
        assertEquals("three rows for a design that was formed", 3, rows.size)
        assertTrue("and no refusal reason", design().refusalReason == null)
    }

    @Test
    fun `a vertical rectangular column is unchanged`() {
        val r = design()
        assertEquals(2 * 0.8 * 3.0, formwork(r), 1e-6)
    }
}

