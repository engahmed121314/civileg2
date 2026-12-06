package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType as EngTankType
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.sqrt

/**
 * The tank engine takes millimetres (length, width, height, waterDepth) and converts once, at the top of
 * calculateTank, to the metres its design formulas work in. The quantities block must therefore work in
 * metres too: it multiplies the metre lengths by the wall and base thicknesses, so those two are divided
 * by 1000 and nothing else is.
 * Quantities are m³ products of metre lengths and thickness/1000. What the block used to get wrong was the geometry: walls
 * on the inner perimeter and the base on the inner footprint, one wall thickness short on every face (23.275 m³ for the
 * 50 m³ sample case against the 26.4962 m³ the outer envelope gives).
 *
 * Geometry of the sample case: 50 m³ at a 3.5 m wall height, water depth = 3.5 - 0.3 freeboard = 3.20 m,
 * so the plan is 50 / 3.20 = 15.625 m² and the clear side is sqrt(15.625) = 3.952847 m.
 *   t  = max(H/10, 250)  = 350 mm = 0.350 m
 *   tb = max(min(L,B)/16, 250) = 250 mm = 0.250 m
 *   outer = 3.952847 + 2(0.350) = 4.652847 m
 *   walls = (4.652847² - 3.952847²) x 3.5 = 21.0840 m³
 *   base  = 4.652847² x 0.250            =  5.4122 m³
 *   total = 26.4962 m³ ; steel = 26.4962 x 120 kg/m³ = 3179.54 kg
 * (The rounded hand check 4.65/3.95 gives 26.48 m³ and 3178 kg; the figures below are the exact ones.)
 */
class TankQuantitiesMmContractTest {

    private val capacity = 50.0
    private val heightMm = 3500.0
    private val waterDepthMm = 3200.0
    private val sideMm = sqrt(capacity / (waterDepthMm / 1000.0)) * 1000.0

    @Test
    fun engineOnMillimetreInputsReportsCubicMetres() {
        val r = ECPTank().calculateTank(
            sideMm, sideMm, heightMm, waterDepthMm, 30.0, 400.0,
            TankType.RECTANGULAR_GROUND, floorSupportConfirmed = false
        )
        assertEquals(350.0, r.wallThickness, 1e-9)
        assertEquals(250.0, r.baseThickness, 1e-9)
        assertEquals(26.4962, r.concreteVolume, 1e-3)
        assertEquals(3179.54, r.steelWeight, 0.05)
    }

    @Test
    fun engineVolumeGrowsWithTheOuterEnvelopeNotTheClearSpan() {
        val r = ECPTank().calculateTank(
            sideMm, sideMm, heightMm, waterDepthMm, 30.0, 400.0,
            TankType.RECTANGULAR_GROUND, floorSupportConfirmed = false
        )
        // Walls measured along the clear span and the base on the inner footprint would be 19.369 + 3.906 = 23.275 m³,
        // which is what the previous formula reported.
        val clearSpanWalls = 2.0 * (sideMm / 1000.0 + sideMm / 1000.0) * (heightMm / 1000.0) * 0.350
        val innerBase = (sideMm / 1000.0) * (sideMm / 1000.0) * 0.250
        assertEquals(23.275, clearSpanWalls + innerBase, 0.01)
        assertEquals(true, r.concreteVolume > clearSpanWalls + innerBase)
    }

    @Test
    fun sixtyCubicMetreCaseMatchesTheSampleExpectation() {
        val side60 = sqrt(60.0 / 3.2) * 1000.0
        val r = ECPTank().calculateTank(
            side60, side60, heightMm, waterDepthMm, 30.0, 400.0,
            TankType.RECTANGULAR_GROUND, floorSupportConfirmed = false
        )
        assertEquals(29.8907, r.concreteVolume, 1e-3)
    }

    @Test
    fun designTankCallSiteConvertsOnceAndKeepsTheEngineContract() {
        val viaEngine = CalculatorEngine(io.mockk.mockk(relaxed = true)).designTank(
            EngTankType.RECTANGULAR_GROUND, capacity = capacity, heightM = 3.5, fcu = 30.0, fy = 400.0
        )
        assertEquals(26.4962, viaEngine.concreteVolume, 1e-3)
        assertEquals(3179.54, viaEngine.steelWeight, 0.05)
        assertEquals(3.952847, viaEngine.length, 1e-5)
        assertEquals(3.5, viaEngine.height, 1e-9)
    }
}
