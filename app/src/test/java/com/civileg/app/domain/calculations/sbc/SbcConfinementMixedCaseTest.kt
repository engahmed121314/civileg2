package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.ColumnType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304 Table 18.7.5.4's mixed case: exactly one of its two conditions holds.
 *
 * The table joins its Conditions column with "and" and prints two rows - "Greater of (a) and (b)" where neither
 * condition holds, "Greatest of (a), (b) and (c)" where both do. The mixed case is not printed, and it is not exotic:
 * Pu above 0.3 Ag fc' with fc' at or under 70 MPa is an ordinary heavily loaded column in normal-strength concrete.
 * The code used to take the two-expression branch there, because it tested `trigger && highStrength`, so a column in
 * the commonest heavily loaded case got less confinement than the conservative reading of the table asks for.
 *
 * The cases below are the same column with the axial load as the only difference: 400 x 400, Dia 20 bars, fcu 40 so
 * fc' = 0.8 x 40 = 32 MPa, fyt = 420, cover 50 so bc = 300 and Ach = 90 000 mm2 against Ag = 160 000 mm2.
 *   (a) = 0.3 (Ag/Ach - 1) fc'/fyt = 0.3 x 0.7778 x 32/420 = 0.01778
 *   (b) = 0.09 fc'/fyt           = 0.09 x 32/420            = 0.00686
 *   (c) = 0.2 kf kn Pu/(fyt Ach), kf = max(1, 32/175 + 0.6) = 1.0, kn = 8/(8-2) = 1.3333
 * The trigger is Pu > 0.3 Ag fc' = 0.3 x 160 000 x 32 / 1000 = 1536 kN, and fc' = 32 is not above 70, so a load above
 * 1536 kN is the mixed case and a load below it is the row the table prints without (c).
 */
class SbcConfinementMixedCaseTest {

    private val engine = SBCAdvancedColumn()

    private fun design(axialKn: Double) = engine.designSeismicConfinement(
        columnType = ColumnType.Rectangular(400.0, 400.0),
        mainBarDiameter = 20.0,
        numberOfBars = 8,
        isSpiral = false,
        fy = 420.0,
        fcu = 40.0,
        clearHeightMm = 3000.0,
        axialLoadKn = axialKn
    )

    /** The hoop area the note reports, `Ash at s = ... mm: N mm2 across bc = ...`. */
    private fun ashMm2(notes: List<String>): Double {
        val note = notes.first { it.contains("Ash at s =") }
        val m = Regex("""Ash at s = \d+ mm: (\d+) mm2""").find(note)
            ?: throw AssertionError("the note does not print the hoop area: $note")
        return m.groupValues[1].toDouble()
    }

    /**
     * 4000 kN on the column above: the trigger holds (4000 > 1536) and fc' = 32 is not above 70, so exactly one
     * condition holds. (c) = 0.2 x 1.0 x 1.3333 x 4 000 000 / (420 x 90 000) = 0.02822 against (a) = 0.01778, so (c)
     * governs and the hoop area at s = 100 mm rises from 533 mm2 to 847 mm2 - 59 per cent more confinement steel on a
     * column that used to get the two-expression branch.
     */
    @Test
    fun `the mixed case takes the three-expression branch`() {
        val r = design(axialKn = 4000.0)
        val note = r.codeNotes.first { it.contains("Table 18.7.5.4") && it.contains("rectilinear") }
        assertTrue("(c) is the term the mixed case used to drop: $note", note.contains("(c) 0.2 kf kn Pu/(fyt Ach)"))
        assertTrue("and the note says the table does not print this combination: $note",
            note.contains("the table prints no row for this combination"))
        assertTrue("the hoop area is the (c) one, not (a)'s: $note", ashMm2(r.codeNotes) > 700.0)
    }

    /** The row the table does print without (c): 1000 kN is below the 1536 kN trigger and fc' is not above 70. */
    @Test
    fun `neither condition keeps the two-expression branch`() {
        val r = design(axialKn = 1000.0)
        val note = r.codeNotes.first { it.contains("Table 18.7.5.4") && it.contains("rectilinear") }
        assertFalse("(c) must not appear where the table does not ask for it: $note",
            note.contains("(c) 0.2 kf kn Pu/(fyt Ach)"))
        assertTrue("and the note says neither condition holds: $note",
            note.contains("and neither does here"))
    }

    /**
     * The same column, the only difference the load: the mixed case asks for more hoop steel than the row below the
     * trigger. That is the whole point - before this change both loads produced the same note and the same steel.
     */
    @Test
    fun `the mixed case asks for more hoop steel than the row below the trigger`() {
        val mixed = ashMm2(design(axialKn = 4000.0).codeNotes)
        val below = ashMm2(design(axialKn = 1000.0).codeNotes)
        assertTrue(
            "the mixed case must not fall back to (a)'s area: 4000 kN gives $mixed mm2, 1000 kN gives $below mm2",
            mixed > below
        )
    }
}
