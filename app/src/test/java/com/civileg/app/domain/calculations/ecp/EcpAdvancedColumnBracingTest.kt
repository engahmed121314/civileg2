package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP Tables 6-7 and 6-8 are indexed by the bracing condition, and the advanced column engine used to answer that
 * question itself with a literal `braced = true` - so every column on that page was given the braced row, 15 and 30
 * rectangular against 10 and 23 unbraced, whatever the building was. A braced column is allowed a slimmer section than
 * the same column unbraced, which makes the literal the favourable answer on the one input that decides whether a
 * second-order effect exists at all.
 *
 * The condition is an input now. These tests hold the same column twice and change nothing but that input, so the
 * difference they assert is the input working and not a change in the section. Since the advanced page took 6-4-5-1
 * the input moves He as well as the limit row - Eq 6-33 braced and Eq 6-34 unbraced are two lengths - so the
 * assertion is on the section and the demand staying put while the clause's own He and the limit do the moving.
 */
class EcpAdvancedColumnBracingTest {

    private val engine = ECPAdvancedColumn()

    /**
     * 300 x 600, fixed ends, both alphas at the 10 default. He comes from 6-4-5-1, so at alpha 10 the braced form
     * (Eq 6-33) gives He = H0 and the unbraced one (Eq 6-34) gives 4 H0, the smaller of its two brackets, and
     * lambda_t = He/300 mm:
     *     braced   4.0 m   He  4 000 mm   lambda 13.33   below the braced 15, short
     *     unbraced 4.0 m   He 16 000 mm   lambda 53.33   above the unbraced 10, slender
     *     braced   5.0 m   He  5 000 mm   lambda 16.67   above the braced 15, slender - the Madd case
     *     braced   7.0 m   He  7 000 mm   lambda 23.33   inside the braced 30, which is the case that needs the 6-9 note
     * The old end-condition k gave 0.65 H0 in both conditions, so 5.0 m was the braced-short case at 10.83; the
     * clause's He is longer, so the braced-short case is 4.0 m now.
     */
    private fun design(braced: Boolean, lengthM: Double = 5.0) = engine.designAdvancedColumn(
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
        columnType = ColumnType.Rectangular(300.0, 600.0),
        fcu = 30.0, fy = 400.0, axialLoad = 900.0, momentX = 80.0, momentY = 40.0,
        unsupportedLength = lengthM,
        endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE, braced = braced
    )

    @Test
    fun `the same column is short braced and slender unbraced, and only the bracing condition moves He`() {
        val braced = design(braced = true, lengthM = 4.0)
        val unbraced = design(braced = false, lengthM = 4.0)
        // The section and the demand are the same in both: the two lambdas divide by the same 300 mm.
        assertEquals("the section is the same in both", 300.0, braced.effectiveLength / braced.slendernessRatio, 1e-9)
        assertEquals("the section is the same in both", 300.0, unbraced.effectiveLength / unbraced.slendernessRatio, 1e-9)
        // What the bracing condition moves, and it moves both: the length (Eq 6-33 against 6-34) and the limit row.
        assertEquals("Eq 6-33 at alpha 10 gives He = H0", 4000.0, braced.effectiveLength, 1e-6)
        // Eq 6-34 offers two brackets and the smaller governs: H0 (1 + 0.15 * 20) = 4 H0 against H0 (2 + 0.3 * 10) = 5 H0.
        assertEquals("Eq 6-34 at alpha 10 gives He = 4 H0", 16000.0, unbraced.effectiveLength, 1e-6)
        assertFalse("lambda 13.33 is below the braced limit of 15", braced.isSlender)
        assertTrue("lambda 53.33 is above the unbraced limit of 10", unbraced.isSlender)
    }

    @Test
    fun `the unbraced column reports the unbraced row and the second-order moment that follows from it`() {
        val unbraced = design(braced = false)
        val notes = unbraced.codeNotes.joinToString("\n")
        assertTrue("the note must name the row it applied: $notes", notes.contains("unbraced building"))
        // The leading comma matters: "unbraced building)" contains "braced building)", so a bare contains() would pass
        // on the very note it is meant to exclude. The phrase as printed is "(rectangular section, lambda_t / lambda_b,
        // unbraced building)".
        assertFalse("a braced note must not appear on an unbraced column", notes.contains(", braced building)"))
        assertTrue("the Table 6-7 limit applied must be the unbraced 10: $notes", notes.contains("> 10.0"))
        assertTrue("the second-order moment must exist once the column is slender", notes.contains("Madd"))
    }

    /**
     * The Table 6-9 row is indexed by the same condition as Table 6-8, and the note beside the ceiling printed the
     * braced pair - "Table 6-9: 35 and 28 at a ratio of 0.50" - on every column, so an unbraced column was told it had
     * been read against 35 while the engine held it to 25. The print is 6-9-a (folio 6-43): مقيد 35 at 0.50,
     * غير مقيد 25 at 0.50. These two hold the row the sheet names to the row the engine selected.
     */
    @Test
    fun `the Table 6-9 row printed beside the ceiling is the one the bracing condition selects`() {
        val unbraced = design(braced = false).codeNotes.joinToString("\n")
        assertTrue("the unbraced row of 6-9-a is 25 at 0.50: $unbraced", unbraced.contains("Table 6-9: 25 at a ratio of 0.50"))
        assertFalse("the braced 35 must not be printed on an unbraced column: $unbraced", unbraced.contains("Table 6-9: 35"))
        assertTrue("Table 6-8's unbraced ceiling for a rectangular section is 23: $unbraced",
            unbraced.contains("Table 6-8: 23 for a rectangular section"))
        assertFalse("the page takes the condition as an input now, so no note may say it does not: $unbraced",
            unbraced.contains("takes no braced/unbraced input"))

        val braced = design(braced = true, lengthM = 7.0).codeNotes.joinToString("\n")
        assertTrue("lambda 18.7 is above the braced 15, so the ceiling note belongs here: $braced",
            braced.contains("Table 6-9: 35 at a ratio of 0.50"))
        assertFalse("the unbraced 25 must not be printed on a braced column: $braced", braced.contains("Table 6-9: 25"))
        assertTrue("Table 6-8's braced ceiling for a rectangular section is 30: $braced",
            braced.contains("Table 6-8: 30 for a rectangular section"))
    }

    /**
     * 6-4-5-ب offers Table 6-9 only while Pu,applied/Pu is within a tabulated row. Above every row there is no row to
     * name, and the sentence must say that rather than print a row the table does not give this column. This witnesses
     * the branch commit bbd38e196 added - it does not change behaviour, it holds it.
     *
     * The fixture is derived rather than typed. The ratio is Pu,applied/Pu and the note prints it, so one design gives
     * the ratio this section carries at the helper's load; scaling the load and both moments by (0.55 / that ratio)
     * leaves e/t where it was, so the e/t gate of the clause is untouched and the only thing that moves is the ratio.
     * The assertion is on the printed ratio being above the table's 0.50 rather than on 0.55 exactly, because the
     * heavier load designs more steel and the capacity the ratio is formed on moves with it.
     */
    @Test
    fun `a design ratio above every Table 6-9 row prints no row and names no limit`() {
        val firstNotes = design(braced = false, lengthM = 7.0).codeNotes.joinToString("\n")
        val firstRatio = Regex("""([0-9]+\.[0-9]{2}) on [0-9]+ mm2 of steel""").find(firstNotes)!!.groupValues[1].toDouble()
        assertTrue("the fixture must start inside the table, not above it: $firstNotes", firstRatio > 0.0 && firstRatio <= 0.50)
        val scale = 0.55 / firstRatio
        val overHalf = engine.designAdvancedColumn(
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            columnType = ColumnType.Rectangular(300.0, 600.0),
            fcu = 30.0, fy = 400.0, axialLoad = 1200.0 * scale, momentX = 80.0 * scale, momentY = 40.0 * scale,
            unsupportedLength = 7.0,
            endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
            connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE, braced = false
        )
        val notes = overHalf.codeNotes.joinToString("\n")
        val printed = Regex("""has no row at this column's load ratio of ([0-9]+\.[0-9]{2})""").find(notes)
        assertTrue("the note must say the table has no row at this ratio: $notes", printed != null)
        assertTrue("the printed ratio must be above the table's 0.50: $notes", printed!!.groupValues[1].toDouble() > 0.50)
        assertFalse("no Table 6-9 limit may be named where the table has no row: $notes", notes.contains("Table 6-9: "))
    }

    @Test
    fun `the braced column takes the braced limit, and the second-order moment appears only where the clause puts it`() {
        val short = design(braced = true, lengthM = 4.0)
        val shortNotes = short.codeNotes.joinToString("\n")
        assertFalse("lambda 13.33 is inside the braced 15, so no slenderness note belongs here: $shortNotes",
            shortNotes.contains("> 15.0"))
        assertFalse("a short column has no second-order moment to report", shortNotes.contains("Madd"))

        // 6-4-5-1 gives a fixed-ended column He = H0 at alpha 10, so at 5.0 m this braced column is slender at 16.67.
        // The end-condition k it used to take gave 0.65 H0, lambda 10.83 and a short column - the unsafe direction:
        // a column reported short carries no Madd at all.
        val slender = design(braced = true, lengthM = 5.0)
        val notes = slender.codeNotes.joinToString("\n")
        assertTrue("lambda 16.67 is above the braced 15: $notes", notes.contains("> 15.0"))
        assertTrue("a slender column carries the additional moment of 6-4-5-2: $notes", notes.contains("Madd"))
    }
}
