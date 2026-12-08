package com.civileg.app.domain.calculations.soilstructure

import com.civileg.app.domain.calculations.base.SoilStructureInteraction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The base carries the total load: column, the footing's own weight, and the soil over it.
 *
 * The page's own note prints F = N/A ± 6M/(B L^2). Until this change N was the column load alone: foundationThicknessMm,
 * embedmentDepthMm and soilUnitWeightKnm3 were collected and never read, so every pressure and both factors of safety
 * were formed on the column load by itself.
 *
 * Unit weight of reinforced concrete: 25 kN/m3, the application's own value (the beam engine's self-weight line). The
 * print that tabulates it is not held, so the step says "as quoted, not verified".
 */
class SoilStructureSelfWeightTest {

    private fun inputs(
        thicknessMm: Double,
        embedmentMm: Double,
        horizontalKn: Double = 50.0
    ) = SoilStructureInteraction.Inputs(
        foundationLengthMm = 2000.0,
        foundationWidthMm = 1500.0,
        foundationThicknessMm = thicknessMm,
        columnLoadKN = 500.0,
        momentKNm = 100.0,
        soilBearingCapacityKpa = 150.0,
        soilUnitWeightKnm3 = 18.0,
        frictionAngleDeg = 30.0,
        fcu = 25.0,
        fy = 360.0,
        embedmentDepthMm = embedmentMm,
        horizontalForceKN = horizontalKn
    )

    /**
     * 2.0 x 1.5 x 0.5 m, embedment 0.5 m: the footing's top is at grade, so the overburden is zero and the step says so.
     * Footing 25 x 3.0 x 0.5 = 37.5 kN, N = 537.5 kN, A = 3.0 m2, Z = 1.5 x 2^2/6 = 1.0 m3.
     * pMax = 537.5/3.0 + 100/1.0 = 279.17, pMin = 79.17, FS overturning = 537.5 x 1.0 / 100 = 5.375,
     * FS sliding = 537.5 x tan30 / 50 = 6.207.
     */
    @Test
    fun thePinnedCaseCarriesTheFootingWeight() {
        val r = SBCSoilStructure().design(inputs(500.0, 500.0))
        assertEquals(179.17, r.bearing.averagePressureKpa, 0.01)
        assertEquals(279.17, r.bearing.maxPressureKpa, 0.01)
        assertEquals(79.17, r.bearing.minPressureKpa, 0.01)
        assertEquals(5.375, r.stability.factorOfSafetyOverturning, 0.001)
        assertEquals(6.207, r.stability.factorOfSafetySliding, 0.001)
        assertTrue(r.calculationSteps.any { it.contains("37.50") })
        assertTrue("the zero overburden step still prints", r.calculationSteps.any { it.contains("= 0.00") })
        assertTrue(r.calculationSteps.any { it.contains("537.50") })
    }

    /**
     * 2.0 x 1.5 x 0.6 m embedded 1.5 m: the overburden is real. Footing 25 x 3.0 x 0.6 = 45 kN, soil 18 x 3.0 x 0.9 =
     * 48.6 kN, N = 593.6 kN. pMax = 593.6/3.0 + 100 = 297.87, FS overturning = 5.936, FS sliding = 6.855.
     */
    @Test
    fun aThickerFootingCarriesTheSoilOverIt() {
        val r = SBCSoilStructure().design(inputs(600.0, 1500.0))
        assertTrue(r.calculationSteps.any { it.contains("45.00") })
        assertTrue(r.calculationSteps.any { it.contains("48.60") })
        assertEquals(197.87, r.bearing.averagePressureKpa, 0.01)
        assertEquals(297.87, r.bearing.maxPressureKpa, 0.01)
        assertEquals(5.936, r.stability.factorOfSafetyOverturning, 0.001)
        assertEquals(6.855, r.stability.factorOfSafetySliding, 0.001)
        assertTrue(r.calculationSteps.any { it.contains("593.60") })
    }

    @Test
    fun everyLaneUsesTheSameTotal() {
        listOf(ECPSoilStructure(), ACISOilStructure(), SBCSoilStructure()).forEach { engine ->
            val r = engine.design(inputs(500.0, 500.0))
            assertEquals(279.17, r.bearing.maxPressureKpa, 0.01)
        }
    }
}
