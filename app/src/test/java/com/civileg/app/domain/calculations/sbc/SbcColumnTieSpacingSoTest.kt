package com.civileg.app.domain.calculations.sbc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 18.7.5.3: the tie spacing shall not exceed the least of (a) a quarter of the minimum column dimension,
 * (b) six times the smallest longitudinal bar, and (c) so = 100 + (350 - hx)/3, which shall not exceed 150 mm and need
 * not be taken less than 100 mm.
 *
 * The selection capped itself at min(dim/4, 6db, 150) - the third term taken at so's 150 mm upper bound - while the
 * note under it printed the same clause with so at its 100 mm floor, so a 600 x 600 column with Dia 20 ties was
 * detailed at 120 mm and described as 100 mm. These cases hold the selected spacing to the clause's own least-of, and
 * hold it to so at both ends of its range: 100 mm with hx unknown, and 120 mm once hx is entered at 200 mm, where so is
 * 150 and the bar term governs again.
 */
class SbcColumnTieSpacingSoTest {

    private val column = SBCColumn()

    /**
     * 600 x 600, Dia 20, Vu above phiVc (203 kN here) so ties are required and the clause's own line is printed, but
     * low enough that the shear demand asks for a wider spacing than the limit: what is asserted is the limit, not the
     * demand. The selection falls back to the smallest tie at the limit.
     */
    private fun design(hxMm: Double?) = column.calculateShearDesign(
        Vu = 250.0, width = 600.0, depth = 600.0, fcu = 30.0, fy = 420.0, cover = 40.0,
        longitudinalBarDia = 20.0, tieDiaMm = 10.0, hxMm = hxMm
    )

    @Test
    fun `with hx unknown the spacing respects so at its 100 mm floor, and the note says the same number`() {
        val r = design(hxMm = null)
        assertTrue("ties are required at this Vu, so the clause's line is printed", r.needsStirrups)
        assertEquals("the selected spacing is the clause's least-of, so 100 governs here", 100.0, r.stirrupSpacing, 1e-9)
        assertEquals("the returned limit is the same number the selection used", 100.0, r.maxSpacing, 1e-9)
        val note = r.codeNotes.joinToString("\n")
        assertTrue("the note must print the terms it applied: $note", note.contains("= 100 mm"))
        assertTrue("and it must say where so came from: $note", note.contains("hx not entered"))
    }

    @Test
    fun `with hx entered at 200 the bar term governs again, so the cap follows so rather than a blanket 100`() {
        // so = 100 + (350 - 200)/3 = 150 mm, so the least-of is min(150, 120, 150) = 120 mm.
        val r = design(hxMm = 200.0)
        assertEquals("6 x Dia 20 governs once so is 150", 120.0, r.stirrupSpacing, 1e-9)
        assertEquals(120.0, r.maxSpacing, 1e-9)
        val note = r.codeNotes.joinToString("\n")
        assertTrue("the note must name the hx it used: $note", note.contains("hx = 200 mm"))
        assertTrue("and the so that follows from it: $note", note.contains("150"))
    }

    @Test
    fun `with hx at the top of its range so returns to 100 and the spacing follows it down`() {
        // so = 100 + (350 - 350)/3 = 100, coerced to the floor.
        val r = design(hxMm = 350.0)
        assertEquals("so is back at its floor, so the spacing is 100", 100.0, r.stirrupSpacing, 1e-9)
        assertEquals(100.0, r.maxSpacing, 1e-9)
    }
    /**
     * The spacing the clause chose is printed on the branch where the concrete alone carries the shear, with the clause
     * that chose it.
     *
     * maxSpacing is 18.7.5.3's least-of in both branches, and when no stirrups are required the selected spacing is
     * maxSpacing, so the ties this design returns are the clause's own. Both lines used to sit inside the stirrups
     * branch, so an ordinary column - Vu 10 kN against phiVc 45.3 kN on a 300 x 300 - printed "Concrete alone
     * sufficient" and named neither the 75 mm spacing it returns nor the rule that set it.
     */
    @Test
    fun `a column the concrete alone carries still names the clause that set its tie spacing`() {
        // This test carries no bar data of its own: it asserted a tie spacing on a column whose longitudinal bar and
        // tie it never supplied, so it passed on the engine's defaults. Those defaults are gone - the effective depth
        // is formed on both diameters, so a caller must state them. Dia 16 bars in Dia 10 ties is the pair the
        // defaults stood for: d = 300 - 40 - 10 - 8 = 242 mm, which is the depth this test's phiVc was written against,
        // and 18.7.5.3's least-of is 75 mm (300/4) for any bar from Dia 12.5 up, so the spacing it pins is unchanged.
        val r = column.calculateShearDesign(
            Vu = 10.0, width = 300.0, depth = 300.0, fcu = 30.0, fy = 420.0,
            longitudinalBarDia = 16.0, tieDiaMm = 10.0
        )
        assertFalse("the concrete-alone branch is the one under test", r.needsStirrups)
        val ties = r.codeNotes.firstOrNull { it.contains("ties @") }
        assertNotNull("the spacing is printed: ${r.codeNotes}", ties)
        assertTrue("and it is the cap's value, 75 mm on a 300 square: $ties", ties!!.contains("ties @ 75mm c/c"))
        val clause = r.codeNotes.firstOrNull { it.contains("18.7.5.3") }
        assertNotNull("the clause that set it is printed: ${r.codeNotes}", clause)
        assertTrue("with the three terms and the result: $clause", clause!!.contains("least of 75") && clause.contains("= 75 mm"))
        assertTrue("and the concrete-alone line is still there", r.codeNotes.any { it.contains("Concrete alone sufficient") })
    }

}
