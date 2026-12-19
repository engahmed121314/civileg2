package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.TankType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * SBC tank: the engine takes millimetres and converts once, at the top of calculateTank, to the metres its design
 * formulas work in. The quantities block must work in metres too, so the wall and base thicknesses are divided by 1000
 * and nothing else is divided at all.
 * Quantities are m³ products of metre lengths and thickness/1000. What the block used to get wrong was the geometry: walls
 * on the inner perimeter and the base on the inner footprint, one wall thickness short on every face (23.275 m³ for the
 * 50 m³ sample case against the 26.4962 m³ the outer envelope gives).
 *
 * Case: 50 m³ at a 3.5 m wall height, water depth 3.5 - 0.3 = 3.20 m, clear side sqrt(50 / 3.20) = 3.952847 m.
 *   t  = max(H/12, 200)          = 300 mm = 0.300 m
 *   tb = max(min(L,B)/10, 250)   = 400 mm = 0.400 m
 *   outer = 3.952847 + 2(0.300)  = 4.552847 m
 *   walls = (4.552847² - 3.952847²) x 3.5 = 17.8620 m³
 *   base  = 4.552847² x 0.400            =  8.2914 m³
 *   total = 26.1533 m³ ; steel = 26.1533 x 120 kg/m³ = 3138.40 kg
 */
class SBCTankQuantitiesMmContractTest {

    private val heightMm = 3500.0
    private val waterDepthMm = 3200.0
    private val sideMm = sqrt(50.0 / (waterDepthMm / 1000.0)) * 1000.0

    @Test
    fun engineOnMillimetreInputsReportsCubicMetres() {
        val r = SBCTank().calculateTank(
            sideMm, sideMm, heightMm, waterDepthMm, 30.0, 420.0, TankType.RECTANGULAR_GROUND
        )
        assertEquals(300.0, r.wallThickness, 1e-9)
        assertEquals(400.0, r.baseThickness, 1e-9)
        assertEquals(26.1533, r.concreteVolume, 1e-3)
        assertEquals(3138.40, r.steelWeight, 0.05)
    }

    @Test
    fun engineVolumeIsTheOuterEnvelopeNotTheClearSpan() {
        val r = SBCTank().calculateTank(
            sideMm, sideMm, heightMm, waterDepthMm, 30.0, 420.0, TankType.RECTANGULAR_GROUND
        )
        // Walls along the clear span and the base on the inner footprint would be 19.369 + 3.906 x (0.400/0.250)... i.e.
        // 2(L+B)H t + L B tb = 2 x 7.905694 x 3.5 x 0.300 + 15.625 x 0.400 = 16.602 + 6.250 = 22.852 m³.
        val clearSpan = 2.0 * (sideMm / 1000.0 + sideMm / 1000.0) * (heightMm / 1000.0) * 0.300 +
            (sideMm / 1000.0) * (sideMm / 1000.0) * 0.400
        assertEquals(22.852, clearSpan, 0.01)
        assertTrue("outer envelope ${r.concreteVolume} should exceed the clear-span ${clearSpan}", r.concreteVolume > clearSpan)
    }
}
