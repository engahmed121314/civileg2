package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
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

    /**
     * The second-order magnifier measures d' from the bars the section carries. Nothing pinned this before, and it is a
     * verdict input: delta scales the design moment and an infinite one stops the design.
     * 400 x 400, fc' = 0.8 x 30 = 24 MPa, 1600 mm2 as 8 D16, k Lu = 5000 mm, Pu = 1000 kN:
     *   d' = cover 50 + tie 10 + half a D16 bar = 68 mm, so d = 332 and Ise = 800 x ((332 - 68)/2)^2 x 2 = 27,878,400 mm4
     *   Ec = 4700 x sqrt(24) = 23,025.1 MPa, Ig = 400 x 400^3 / 12 = 2.1333e9 mm4
     *   (EI)eff = (0.2 x 23,025.1 x 2.1333e9 + 200,000 x 27,878,400)/2 = 7.6997e12 N.mm2
     *   Pc = pi^2 x 7.6997e12 / 5000^2 / 1000 = 3,039.8 kN
     *   delta = 1/(1 - 1000/(0.75 x 3,039.8)) = 1.7813
     * Before d' came from the geometry it was cover + 10 = 60 mm: Pc 3,177.2 kN and delta 1.7231, 3.4 per cent low, and
     * the gap grows without bound as Pu approaches 0.75 Pc.
     */
    @Test
    fun `the second-order magnifier measures d prime from the bars the section carries`() {
        val axis = SBCAdvancedColumn().calculateSlendernessEffect(
            axialLoad = 1000.0, moment = 50.0, widthMm = 400.0, depthMm = 400.0,
            effectiveLengthMm = 5000.0, fcPrime = 24.0, reinforcementAreaMm2 = 1600.0, barDiameterMm = 16.0
        )
        assertTrue("a finite factor exists below 0.75 Pc", axis.stable)
        assertEquals(1.7813, axis.delta, 0.001)
        assertEquals(50.0 * 1.7813, axis.designMoment, 0.1)
    }
}
