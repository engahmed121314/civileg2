package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertTrue
import org.junit.Test

/** The SBC column page prints which slenderness criterion it applied, in both languages, whether or not it is slender. */
class SBCAdvancedColumnSlendernessNoteTest {

    private fun notes(isSpiral: Boolean): List<String> = SBCAdvancedColumn().designAdvancedColumn(
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
        columnType = if (isSpiral) ColumnType.Circular(500.0) else ColumnType.Rectangular(300.0, 600.0),
        fcu = 30.0,
        fy = 420.0,
        axialLoad = 1400.0,
        momentX = 85.0,
        momentY = 40.0,
        unsupportedLength = 3.5,
        endConditions = ColumnEndConditions(topCondition = EndCondition.FIXED, bottomCondition = EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.SOLID,
        hasCap = false,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        isSpiral = isSpiral,
        isSeismicZone = false
    ).codeNotes

    @Test
    fun thePageStatesTheCriterionItApplied() {
        val en = notes(false).first { it.startsWith("Slenderness limit applied here") }
        assertTrue(en, en.contains("22"))
        assertTrue(en, en.contains("SBC 304-CR-18 6.2.5(a)"))
        assertTrue(en, en.contains("34 + 12(M1/M2)"))
        assertTrue(notes(false).any { it.startsWith("حد النحافة المطبَّق هنا") })
    }

    @Test
    fun theSpiralPageStatesItsValueAsQuoted() {
        val en = notes(true).first { it.startsWith("Slenderness limit applied here") }
        assertTrue(en, en.contains("28"))
        assertTrue(en, en.contains("as quoted and not verified"))
    }
}
