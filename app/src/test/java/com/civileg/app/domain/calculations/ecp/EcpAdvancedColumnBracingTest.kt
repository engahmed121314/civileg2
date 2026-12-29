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
 * difference they assert is the input working and not a change in the section.
 */
class EcpAdvancedColumnBracingTest {

    private val engine = ECPAdvancedColumn()

    /**
     * 300 x 600, fixed ends. At 5.0 m lambda_t / lambda_b is 10.83, between the unbraced 10 and the braced 15; at
     * 7.0 m it is 18.7, above the braced 15 and inside the braced 30, which is the case that needs the ceiling note.
     */
    private fun design(braced: Boolean, lengthM: Double = 5.0) = engine.designAdvancedColumn(
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
        columnType = ColumnType.Rectangular(300.0, 600.0),
        fcu = 30.0, fy = 400.0, axialLoad = 1200.0, momentX = 80.0, momentY = 40.0,
        unsupportedLength = lengthM,
        endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE, braced = braced
    )

    @Test
    fun `the same column is slender unbraced and short braced, and nothing but the bracing condition differs`() {
        val braced = design(braced = true)
        val unbraced = design(braced = false)
        assertEquals("the geometry and the demand are the same in both", braced.slendernessRatio, unbraced.slendernessRatio, 1e-9)
        assertFalse("lambda 10.83 is below the braced limit of 15", braced.isSlender)
        assertTrue("lambda 10.83 is above the unbraced limit of 10", unbraced.isSlender)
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
        // The table's 0.50 is the row's threshold. The note now prints the design's own ratio beside it, so a reader
        // is not left taking the row's ratio for the column's.
        assertTrue("the note prints the design's ratio beside the row's threshold: $unbraced",
            unbraced.contains("(the design's ratio is "))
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
     * name, so the note must say that and print no limit: the sentence used to fetch the top row with a hardcoded
     * loadRatio = 0.0, which told a column carrying more than half its capacity "Table 6-9: 25 at a ratio of 0.50".
     *
     * The fixture is derived, not typed. The ratio is Pu,applied/Pu and the note prints it, so one design gives the
     * ratio this section carries at 1200 kN; scaling the load and both moments by (0.55 / that ratio) keeps e/t where it
     * was - the e/t gate of the clause is untouched - and asks for a ratio of 0.55 by construction. The assertion is
     * on the printed ratio being above the table's 0.50 rather than on 0.55 exactly, because the steel designed for
     * the heavier load changes the capacity the ratio is formed on.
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
        val printed = Regex("""has no row at the design's ratio of ([0-9]+\.[0-9]{2})""").find(notes)
        assertTrue("the note must say the table has no row at this ratio: $notes", printed != null)
        assertTrue("the printed ratio must be above the table's 0.50: $notes", printed!!.groupValues[1].toDouble() > 0.50)
        assertFalse("no Table 6-9 limit may be named where the table has no row: $notes", notes.contains("Table 6-9: "))
        assertFalse("the relaxation sentence must not carry a Table 6-9 limit either: $notes",
            notes.contains("relaxation to a limit of"))
    }

    @Test
    fun `the braced column takes the braced limit and reports no second-order moment`() {
        val braced = design(braced = true)
        val notes = braced.codeNotes.joinToString("\n")
        assertFalse("lambda 10.83 is inside the braced 15, so no slenderness note belongs here: $notes", notes.contains("> 15.0"))
        assertFalse("a short column has no second-order moment to report", notes.contains("Madd"))
    }
}
