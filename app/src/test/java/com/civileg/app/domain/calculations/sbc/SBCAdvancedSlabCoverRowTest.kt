package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 Table 20.6.1.3.1: the cover the engine uses is the row the caller names, and the
 * only numbers in the code are the ones the table prints.
 *
 * The table was read from the SBC 304-CR-18 print in our files, for the rows and for 20.6.1.4.1.
 * There is no coastal row and no 65 mm anywhere in the table.
 */
class SBCAdvancedSlabCoverRowTest {

    private val engine = SBCAdvancedSlab()

    /** The six printed rows, in the order the table prints them, with the millimetres as literals. */
    @Test
    fun `every row carries the printed millimetres and nothing else`() {
        val printed = listOf(
            SBCAdvancedSlab.SbcCoverRow.CAST_AGAINST_GROUND to 75.0,
            SBCAdvancedSlab.SbcCoverRow.EXPOSED_DIA_18_TO_50 to 50.0,
            SBCAdvancedSlab.SbcCoverRow.EXPOSED_DIA_16_AND_SMALLER to 40.0,
            SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_40_50 to 40.0,
            SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER to 20.0,
            SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_BEAM_COLUMN to 40.0
        )
        printed.forEach { (row, mm) ->
            assertEquals("Table 20.6.1.3.1 row ${row.name}", mm, row.coverMm, 0.0)
        }
        // The row count is the table's: adding a row means adding a printed line.
        assertEquals(6, SBCAdvancedSlab.SbcCoverRow.entries.size)
    }

    /** A sheet has to be checkable without the app: table, condition, bars and millimetres. */
    @Test
    fun `the printed note names the table the condition the bars and the millimetres`() {
        val note = SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER.noteEn
        assertEquals(
            "Concrete cover 20 mm — SBC 304-CR-18 Table 20.6.1.3.1: " +
                "Not exposed to weather or in contact with ground; Slabs, joists, and walls; " +
                "Dia 36 bar and smaller",
            note
        )
        assertTrue(note, note.contains("SBC 304-CR-18 Table 20.6.1.3.1"))
        assertTrue(note, note.contains("20 mm"))
        assertTrue(note, note.contains("Not exposed to weather or in contact with ground"))
        assertTrue(note, note.contains("Dia 36 bar and smaller"))
    }

    /**
     * The engine picks nothing. A caller that names no row gets a refusal that names the table and
     * 20.6.1.4.1, not a default cover.
     */
    @Test
    fun `a design with no row is refused and the refusal names the table and the corrosive clause`() {
        val ex = assertThrows(IllegalArgumentException::class.java) {
            engine.designSlab(
                slabType = SlabType.FlatPlate(thickness = 200.0, panelLength = 6.0, panelWidth = 5.0, columnSize = 400.0),
                fcu = 30.0, fy = 420.0, deadLoad = 4.0, liveLoad = 2.5,
                inventory = null, loadCombination = LoadCombination.DEAD_LIVE,
                coverRow = null, hotClimateDeflectionFactor = 1.0
            )
        }
        val message = ex.message ?: ""
        assertTrue(message, message.contains("Table 20.6.1.3.1"))
        assertTrue(message, message.contains("cover by exposure condition and bar size"))
        assertTrue(message, message.contains("20.6.1.4.1"))
        assertTrue(message, message.contains("19.3"))
    }

    /** The cantilever entry point refuses the same way: no row, no design. */
    @Test
    fun `the cantilever kind refuses a design with no row`() {
        assertThrows(IllegalArgumentException::class.java) {
            engine.designCantileverKind(
                thickness = 200.0, cantileverLength = 1.5, backSpan = 4.0, width = 1000.0,
                fcu = 30.0, fy = 420.0, deadLoad = 4.0, liveLoad = 2.5,
                loadCombination = LoadCombination.DEAD_LIVE, coverRow = null
            )
        }
    }

    /**
     * The row reaches the effective depth: on a 200 mm slab the interior row gives d = 200 - 20 - 8 = 172 mm,
     * and the cast-against-ground row gives 200 - 75 - 8 = 117 mm. Two printed rows, two designs.
     */
    @Test
    fun `the chosen row sets the effective depth the printed row gives`() {
        fun dFor(row: SBCAdvancedSlab.SbcCoverRow): String {
            val r = engine.designSlab(
                slabType = SlabType.FlatPlate(thickness = 200.0, panelLength = 6.0, panelWidth = 5.0, columnSize = 400.0),
                fcu = 30.0, fy = 420.0, deadLoad = 4.0, liveLoad = 2.5,
                inventory = null, loadCombination = LoadCombination.DEAD_LIVE,
                coverRow = row, hotClimateDeflectionFactor = 1.0
            )
            return r.codeNotes.first { it.startsWith("Cover=") }
        }
        val interior = dFor(SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER)
        assertTrue(interior, interior.contains("Cover=20 mm, d=172 mm"))
        val ground = dFor(SBCAdvancedSlab.SbcCoverRow.CAST_AGAINST_GROUND)
        assertTrue(ground, ground.contains("Cover=75 mm, d=117 mm"))
        val exposed = dFor(SBCAdvancedSlab.SbcCoverRow.EXPOSED_DIA_18_TO_50)
        assertTrue(exposed, exposed.contains("Cover=50 mm, d=142 mm"))
    }

    /** Every kind prints the row it was designed with, so the sheet states its own basis. */
    @Test
    fun `the result carries the printed row in its notes`() {
        val r = engine.designSlab(
            slabType = SlabType.FlatPlate(thickness = 200.0, panelLength = 6.0, panelWidth = 5.0, columnSize = 400.0),
            fcu = 30.0, fy = 420.0, deadLoad = 4.0, liveLoad = 2.5,
            inventory = null, loadCombination = LoadCombination.DEAD_LIVE,
            coverRow = SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER,
            hotClimateDeflectionFactor = 1.0
        )
        assertTrue(
            "notes must carry the row: ${r.codeNotes}",
            r.codeNotes.any { it.contains("SBC 304-CR-18 Table 20.6.1.3.1:") && it.contains("20 mm") }
        )
    }
}
