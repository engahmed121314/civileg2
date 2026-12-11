package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.*
import com.civileg.app.ui.compose.components.drawings.advancedColumnDrawingSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The confinement design reaches the result and the sheet summary, not just a card.
 *
 * Hand numbers, from the clauses pinned in SBCSeismicConfinementClauseTest: a 300 x 600 column with a 20 mm bar and a
 * 3000 mm clear height has lo = 600 mm (18.7.5.1: the greatest of the depth, clear/6 and 450), a hoop spacing inside the
 * critical region of 75 mm (18.7.5.3(a): a quarter of the 300 mm side) and 120 mm beyond it (18.7.5.5: the lesser of
 * 6 x 20 and 150). The development length is the engine's own and is only asserted to be present, because its clause is
 * not read here.
 */
class AdvancedColumnConfinementReachesTheSheetTest {

    private val engine = SBCAdvancedColumn()

    private fun design(seismic: Boolean) = engine.designAdvancedColumn(
        columnType = ColumnType.Rectangular(300.0, 600.0), fcu = 30.0, fy = 420.0,
        axialLoad = 800.0, momentX = 40.0, momentY = 20.0, unsupportedLength = 3.0,
        endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
        isSeismicZone = seismic
    )

    @Test
    fun `a seismic design carries lo, both hoop spacings and the development length on the result`() {
        val c = design(seismic = true).confinement
        assertNotNull("the confinement design is on the result", c)
        assertEquals(600.0, c!!.hingeZoneLengthMm, 1e-9)
        assertEquals(75.0, c.hoopSpacingInHingeZoneMm, 1e-9)
        assertEquals(120.0, c.hoopSpacingBeyondHingeZoneMm, 1e-9)
        assertTrue("a development length is formed: ${c.developmentLengthMm}", c.developmentLengthMm > 0.0)
        assertTrue("hinge ties are counted: ${c.hingeTieCount}", c.hingeTieCount > 0)
    }

    @Test
    fun `a non-seismic design carries none, and the summary does not invent one`() {
        val r = design(seismic = false)
        assertEquals(null, r.confinement)
        val notes = advancedColumnDrawingSummary(r, designCodeLabel = "SBC 304-CR-18").codeNotes.joinToString("\n")
        assertTrue("no confinement line on a design that has none: $notes", !notes.contains("Confinement ("))
    }

    @Test
    fun `the sheet summary prints the confinement numbers and the ratio row`() {
        val r = design(seismic = true)
        val summary = advancedColumnDrawingSummary(r, designCodeLabel = "SBC 304-CR-18")
        val notes = summary.codeNotes.joinToString("\n")
        assertTrue("lo is printed: $notes", notes.contains("lo = 600 mm"))
        assertTrue("the hinge-zone spacing is printed: $notes", notes.contains("hoop spacing 75 mm"))
        assertTrue("the spacing beyond it is printed: $notes", notes.contains("120 mm beyond it"))
        assertTrue("the development length is printed: $notes", notes.contains("Development length of the longitudinal bar"))
        assertTrue("the ratio row is printed: $notes", notes.contains("Longitudinal steel ratio"))
        assertEquals("SBC 304-CR-18", summary.designCodeLabel)
    }
}
