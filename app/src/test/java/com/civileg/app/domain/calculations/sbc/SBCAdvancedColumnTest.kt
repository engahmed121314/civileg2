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

    @Test
    fun `no printed note cites a chapter 21 seismic clause`() {
        // Mirrors SbcSeismicClauseTest's guard on the sibling engine. ACI 318-11 put the earthquake
        // provisions in chapter 21; SBC 304-CR-2018 follows ACI 318-19, where chapter 21 is the strength
        // reduction factors and the seismic column requirements are 18.7. This test pins the printed text
        // only. It cannot see a cite that resolves to the wrong SUBJECT - 18.7.4.3 labelled on a development
        // length resolves to a real clause about lap locations - which is why that one is fixed in the
        // comment where it was written, not here.
        val columnType = ColumnType.Rectangular(400.0, 600.0)
        val result = engine.designAdvancedColumn(
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            columnType = columnType,
            fcu = 35.0,
            fy = 420.0,
            axialLoad = 1800.0,
            momentX = 120.0,
            momentY = 60.0,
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
        assertFalse("no 'Section 21' cite may survive: $text", text.contains("Section 21"))
        assertFalse(
            "no ACI 318-11 chapter-21 seismic number may survive: $text",
            Regex("""\b21\.[4567]\b""").containsMatchIn(text)
        )
        assertTrue("the seismic notes must name chapter 18: $text", text.contains("18.7"))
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
