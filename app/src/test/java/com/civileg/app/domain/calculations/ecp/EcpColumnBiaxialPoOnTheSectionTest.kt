package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.ColumnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

/**
 * The biaxial exponent's Po is formed on the section's own gross area, not on the square around a circle.
 *
 * Eq 6-47's exponent is alpha_n(Pu / Po), and Po is the axial capacity of the same section and steel - Eq 4-12-a on
 * the concrete area. The check destructures a section into (b, h) to run the two axes, and for a circular section both
 * are the diameter, so forming the area as b * h gave the square: on a 600 mm circle, 360 000 mm2 where the section is
 * 282 743, the area 27.3 per cent larger. Eq 4-12-a on it is 4 433.61 kN against 3 622.42, so Po came out 22.4
 * per cent high - the steel term does not scale with the area - and the exponent was read off a low ratio.
 *
 * Direction, and why the verdict does not move the same way: below a ratio of 1 a smaller exponent gives a LARGER
 * interaction sum, so the high Po made the check conservative. Nothing unsafe was printed - a wrong number was, and Po
 * is a number a reader takes away from the card.
 *
 * The exponent is not a field on the result; it is printed inside the check's formula sentence, so that is what these
 * cases read. The expected value is formed here from the same rule the engine applies, on the circle, and the pair
 * below is chosen so the circle and the square land in different table rows of Table 6-12-c: a test that only asserted
 * the verdict would pass on the old code as well, which is how this defect survived.
 */
class EcpColumnBiaxialPoOnTheSectionTest {

    private val engine = ECPColumn(40.0)
    private val fcu = 30.0
    private val fy = 420.0
    private val d = 600.0
    private val steel = 2412.74 // twelve 16 mm bars

    private fun poKn(grossAreaMm2: Double): Double =
        EcpColumnRules.eq412aAxialCapacity(fcu, fy, grossAreaMm2, steel) / 1000.0

    private fun check(puKn: Double) = engine.checkBiaxialAtActualSteel(
        type = ColumnType.Circular(d),
        Pu = puKn,
        Mx = 120.0,
        My = 60.0,
        fcu = fcu,
        fy = fy,
        astProvided = steel
    )

    @Test
    fun `Po for a 600 circle is formed on the circle, and the exponent follows it`() {
        val circle = PI * (d / 2.0) * (d / 2.0)
        val square = d * d
        // Hand: Eq 4-12-a on 282 743.34 mm2 of concrete and 2 412.74 mm2 of steel is 3 622.42 kN; on 360 000 mm2 it is
        // 4 433.61 kN. At 2 200 kN the ratio is 0.607 on the circle and 0.496 on the square, and Table 6-12-c puts
        // those in different rows - alpha 1.25 and 1.20.
        assertEquals("Eq 4-12-a on the circle", 3622.42, poKn(circle), 0.5)
        assertEquals("Eq 4-12-a on the square around it", 4433.61, poKn(square), 0.5)
        val alphaOnCircle = EcpColumnRules.alphaN(2200.0 / poKn(circle))
        val alphaOnSquare = EcpColumnRules.alphaN(2200.0 / poKn(square))
        assertNotEquals("the two areas land in different Table 6-12-c rows, which is what makes this a witness",
            alphaOnSquare, alphaOnCircle, 1e-9)
        assertEquals("alpha from the circle's Po", 1.25, alphaOnCircle, 1e-9)

        val r = check(2200.0)
        assertTrue("the check is formed: ${r.formula}", r.formed)
        assertTrue(
            "the printed exponent is the circle's: ${r.formula}",
            r.formula.contains("alpha=%.2f".format(alphaOnCircle))
        )
        assertTrue(
            "and not the square's: ${r.formula}",
            !r.formula.contains("alpha=%.2f".format(alphaOnSquare))
        )
    }

    @Test
    fun `a rectangular section's exponent is unchanged by the fix`() {
        // For a rectangle getGrossArea is width x depth, which is what b * h already was, so the number cannot move.
        val rect = engine.checkBiaxialAtActualSteel(
            type = ColumnType.Rectangular(600.0, 600.0),
            Pu = 2200.0, Mx = 120.0, My = 60.0, fcu = fcu, fy = fy, astProvided = steel
        )
        val po = poKn(600.0 * 600.0)
        assertTrue("the rectangle's exponent is alpha_n(Pu/Po) on width x depth: ${rect.formula}",
            rect.formula.contains("alpha=%.2f".format(EcpColumnRules.alphaN(2200.0 / po))))
    }
}
