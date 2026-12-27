// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SBCAdvancedColumnTest {

    private lateinit var engine: SBCAdvancedColumn
    private val endConditions = ColumnEndConditions(
        topCondition = EndCondition.FIXED,
        bottomCondition = EndCondition.FIXED
    )

    @Before
    fun setUp() {
        engine = SBCAdvancedColumn()
    }

    @Test
    fun testRectangularColumn_goldenVector() {
        val columnType = ColumnType.Rectangular(300.0, 600.0)
        val result = engine.designAdvancedColumn(
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            columnType = columnType,
            fcu = 30.0,
            fy = 420.0,
            axialLoad = 1400.0, // kN
            momentX = 85.0,     // kN.m
            momentY = 40.0,     // kN.m
            unsupportedLength = 3.5, // m
            endConditions = endConditions,
            connectedSlab = ConnectedSlabType.SOLID,
            hasCap = false,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
            isSpiral = false,
            isSeismicZone = false
        )

        assertNotNull(result)
        assertTrue(result.axialCapacity > 0.0)
        assertTrue(result.reinforcementResult.astRequired > 0.0)
        assertTrue(result.reinforcementResult.astProvided >= result.reinforcementResult.astRequired)
    }

    @Test
    fun testSeismicZoneColumn_sbcRequirementsApplied() {
        val columnType = ColumnType.Rectangular(350.0, 600.0)
        val result = engine.designAdvancedColumn(
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            columnType = columnType,
            fcu = 35.0,
            fy = 420.0,
            axialLoad = 1600.0,
            momentX = 100.0,
            momentY = 50.0,
            unsupportedLength = 3.2,
            endConditions = endConditions,
            connectedSlab = ConnectedSlabType.FLAT,
            hasCap = false,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
            isSpiral = false,
            isSeismicZone = true
        )

        assertNotNull(result)
        assertTrue(result.axialCapacity > 0.0)
    }

    /**
     * The chapter a seismic column is cited from, pinned so it cannot drift back.
     *
     * This path once carried "Section 21", 21.4.1, 21.4.3, 21.9.4, 21.6.4 and a "SBC 21.7.5" development-length
     * cite. Those are ACI 318-11 numbers: SBC 304-CR-18 Chapter 21 is strength reduction factors, and the homes for
     * everything this engine checks are in Chapter 18 - 18.7.2.1(a) for the 300 mm dimension, 18.7.2.1(b) for the
     * 0.4 aspect ratio, 18.7.4.1 for the 1 to 6 percent steel band, 18.7.4.3 for laps confined to the centre half,
     * 18.7.5.2(f) and Table 18.7.5.4 for the axial detailing trigger and the transverse reinforcement.
     *
     * The sibling engine has had this guard since its cites were corrected (SbcSeismicClauseTest); this path did
     * not, so the same regression could have come back here unnoticed.
     */
    @Test
    fun testSeismicNotes_citeChapter18AndNeverChapter21() {
        val result = engine.designAdvancedColumn(
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            columnType = ColumnType.Rectangular(350.0, 600.0),
            fcu = 35.0,
            fy = 420.0,
            axialLoad = 1600.0,
            momentX = 100.0,
            momentY = 50.0,
            unsupportedLength = 3.2,
            endConditions = endConditions,
            connectedSlab = ConnectedSlabType.FLAT,
            hasCap = false,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
            isSpiral = false,
            isSeismicZone = true
        )
        val text = (result.codeNotes + result.warnings).joinToString(" | ")
        assertTrue("a seismic column must say something about its chapter-18 checks: $text", text.isNotEmpty())
        assertFalse("no 'Section 21' cite may survive: $text", text.contains("Section 21"))
        // Worded as "chapter 21" or the Arabic for it rather than any "21" after the code's name: a
        // computed value printed beside a clause would match the loose form, and a guard that fires on a number is a
        // guard that gets turned off.
        assertFalse("no chapter-21 cite may survive: $text", Regex("(?i)chapter\\s*21").containsMatchIn(text))
        assertFalse("no Arabic chapter-21 cite may survive: $text", Regex("\u0627\u0644\u0628\u0627\u0628\\s*21").containsMatchIn(text))
        for (stale in listOf("21.4.1", "21.4.3", "21.9.4", "21.6.4", "21.7.5")) {
            assertFalse("the ACI 318-11 number $stale may not survive: $text", text.contains(stale))
        }
        assertTrue("the minimum-dimension check must name 18.7.2.1(a): $text", text.contains("18.7.2.1(a)"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun testZeroUnsupportedLength_rejectedByInputGuard() {
        val columnType = ColumnType.Rectangular(300.0, 600.0)
        engine.designAdvancedColumn(
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            columnType = columnType,
            fcu = 30.0,
            fy = 420.0,
            axialLoad = 1000.0,
            momentX = 50.0,
            momentY = 0.0,
            unsupportedLength = 0.0,
            endConditions = endConditions,
            connectedSlab = ConnectedSlabType.SOLID,
            hasCap = false,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
        )
    }
}
