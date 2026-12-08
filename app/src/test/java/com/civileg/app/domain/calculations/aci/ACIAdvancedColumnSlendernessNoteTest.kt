package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertTrue
import org.junit.Test

/** The ACI column page prints which slenderness criterion it applied, in both languages. */
class ACIAdvancedColumnSlendernessNoteTest {

    private fun notes(): List<String> = ACIAdvancedColumn().designAdvancedColumn(
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
        columnType = ColumnType.Rectangular(300.0, 600.0),
        fcu = 30.0,
        fy = 420.0,
        axialLoad = 1500.0,
        momentX = 90.0,
        momentY = 45.0,
        unsupportedLength = 3.5,
        endConditions = ColumnEndConditions(topCondition = EndCondition.FIXED, bottomCondition = EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.SOLID,
        hasCap = false,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE
    ).codeNotes

    @Test
    fun thePageStatesTheCriterionItApplied() {
        val en = notes().first { it.startsWith("Slenderness limit applied here") }
        assertTrue(en, en.contains("22"))
        assertTrue(en, en.contains("ACI 318 22.4.2.1"))
        assertTrue(en, en.contains("does not mean the column is unbraced"))
        assertTrue(notes().any { it.startsWith("حد النحافة المطبَّق هنا") })
    }
}
