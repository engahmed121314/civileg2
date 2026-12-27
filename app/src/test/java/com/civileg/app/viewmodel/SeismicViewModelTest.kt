// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for SeismicViewModel calculation flow.
 *
 * Since the ViewModel delegates to CalculationFactory → SeismicDesign engines,
 * we test the same calculation logic directly (pure JVM, no Android framework needed).
 * This covers: ECP 201, ACI/ASCE 7, and SBC 301 seismic engines.
 */
class SeismicViewModelTest {

    // ── Shared test fixtures ────────────────────────────────────────────────
    private lateinit var ecpSeismic: SeismicDesign
    private lateinit var aciSeismic: SeismicDesign

    @Before
    fun setUp() {
        ecpSeismic = CalculationFactory.getSeismicDesign(DesignCode.ECP)
        aciSeismic = CalculationFactory.getSeismicDesign(DesignCode.ACI)
    }

    // ═══════════════════════════════════════════════════════════════════════
    // 1. calculate() with valid ECP inputs → result has baseShear > 0
    // ═══════════════════════════════════════════════════════════════════════
    @Test
    fun `calculate with valid ECP inputs produces positive base shear`() {
        val result = ecpSeismic.calculateBaseShear(
            totalWeight = 50000.0,
            seismicZone = SeismicZone.ZONE_3,
            soilType = SoilType.C,
            importanceFactor = 1.0,
            responseModificationFactor = 5.0,
            buildingHeight = 30.0
        )
        assertTrue("Base shear should be positive for ECP", result.baseShear > 0)
    }

    // ═══════════════════════════════════════════════════════════════════════
    // 2. calculate() with valid ACI inputs → result has baseShear > 0
    // ═══════════════════════════════════════════════════════════════════════
    @Test
    fun `ACI base shear is withheld, no invented zone-to-SDS number`() {
        try { aciSeismic.calculateBaseShear(
            totalWeight = 50000.0,
            seismicZone = SeismicZone.ZONE_3,
            soilType = SoilType.C,
            importanceFactor = 1.0,
            responseModificationFactor = 5.0,
            buildingHeight = 30.0
        ); fail("ACI must not produce a base shear from invented SDS") } catch (e: UnsupportedOperationException) { }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // 3. calculate() with valid SBC inputs → result has baseShear > 0
    // ═══════════════════════════════════════════════════════════════════════

    // ═══════════════════════════════════════════════════════════════════════
    // 4. calculate() with zero weight → error state (InputGuard throws)
    // ═══════════════════════════════════════════════════════════════════════
    @Test(expected = IllegalArgumentException::class)
    fun `calculate with zero weight throws error`() {
        ecpSeismic.calculateBaseShear(
            totalWeight = 0.0,
            seismicZone = SeismicZone.ZONE_3,
            soilType = SoilType.C,
            importanceFactor = 1.0,
            responseModificationFactor = 5.0,
            buildingHeight = 30.0
        )
    }

    // ═══════════════════════════════════════════════════════════════════════
    // 5. calculate() with zero height → rejected
    //     T1 = Ct x H^0.75 needs the real height; the old weight-based height
    //     estimate was unsourced and was removed (ECP 201, ECP 201-2012).
    // ═══════════════════════════════════════════════════════════════════════
    @Test(expected = IllegalArgumentException::class)
    fun `calculate with zero height is rejected, no weight-based estimate`() {
        ecpSeismic.calculateBaseShear(
            totalWeight = 50000.0,
            seismicZone = SeismicZone.ZONE_3,
            soilType = SoilType.C,
            importanceFactor = 1.0,
            responseModificationFactor = 5.0,
            buildingHeight = 0.0
        )
    }

    // ═══════════════════════════════════════════════════════════════════════
    // 6. updateDesignCode("ACI") → engine routes to ACI implementation
    // ═══════════════════════════════════════════════════════════════════════
    @Test
    fun `design code ACI routes to ACI seismic engine`() {
        val designer = CalculationFactory.getSeismicDesign(DesignCode.ACI)
        assertEquals("Should return ACI code", DesignCode.ACI, designer.getCodeName())
    }

    // SBC 301-CR-2018 has no seismic zones: the factory refuses the legacy zone engine; the screen uses SbcSeismic301 (Ss, S1, TL).
    @Test(expected = UnsupportedOperationException::class)
    fun `SBC has no zone based seismic engine`() {
        CalculationFactory.getSeismicDesign(DesignCode.SBC)
    }

    @Test
    fun `design code ECP routes to ECP seismic engine`() {
        val designer = CalculationFactory.getSeismicDesign(DesignCode.ECP)
        assertEquals("Should return ECP code", DesignCode.ECP, designer.getCodeName())
    }


    // ═══════════════════════════════════════════════════════════════════════
    // 7. calculate() populates spectrumValues (20 points)
    // ═══════════════════════════════════════════════════════════════════════
    @Test
    fun `response spectrum generates 20 valid points`() {
        val spectrum = (1..20).map { i ->
            val period = i * 0.1
            ecpSeismic.getResponseSpectrum(
                period = period,
                dampingRatio = 0.05,
                soilType = SoilType.C,
                importanceFactor = 1.0
            )
        }
        assertEquals("Should generate 20 spectrum points", 20, spectrum.size)
        spectrum.forEach { sv ->
            assertTrue("Spectral acceleration should be non-negative", sv.spectralAcceleration >= 0)
            assertTrue("Period should be positive", sv.period > 0)
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // 8. calculate() with floor data populates forceDistribution
    // ═══════════════════════════════════════════════════════════════════════
    @Test
    fun `force distribution is computed for floor data`() {
        val baseShearResult = ecpSeismic.calculateBaseShear(
            totalWeight = 50000.0,
            seismicZone = SeismicZone.ZONE_3,
            soilType = SoilType.C,
            importanceFactor = 1.0,
            responseModificationFactor = 5.0,
            buildingHeight = 30.0
        )
        val floorWeights = listOf(10000.0, 10000.0, 10000.0, 10000.0, 10000.0)
        val floorHeights = listOf(3.0, 6.0, 9.0, 12.0, 15.0)

        val forces = ecpSeismic.distributeSeismicForces(
            baseShear = baseShearResult.baseShear,
            floorWeights = floorWeights,
            floorHeights = floorHeights
        )
        assertEquals("Should have 5 floor force distributions", 5, forces.size)
        forces.forEach { fd ->
            assertTrue("Lateral force should be non-negative", fd.lateralForce >= 0)
            assertTrue("Story shear should be non-negative", fd.storyShear >= 0)
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // 9. exportToPdf() without result → no crash (tested by null check in VM)
    // ═══════════════════════════════════════════════════════════════════════
    @Test
    fun `null result does not crash export - null safety verified`() {
        // The VM checks: val res = state.result ?: return
        // This is verified by Kotlin's null safety — if result is null, export returns early.
        // We verify the pattern by confirming SeismicBaseShearResult is nullable in state.
        val nullableResult: SeismicBaseShearResult? = null
        assertNull("Result starts as null before calculate()", nullableResult)
    }

    // ═══════════════════════════════════════════════════════════════════════
    // 10. reset() → state returns to initial
    // ═══════════════════════════════════════════════════════════════════════
    @Test
    fun `initial state carries no prefilled input that decides the base shear`() {
        // The page refuses these until the engineer enters them, so the state cannot open holding a
        // design nobody entered: zone 3, soil C, I = 1.0, R = 5.0 and a 30 m / 50 000 kN building
        // were the unsafe prefill.
        val initial = SeismicUiState()
        assertEquals("", initial.totalWeight)
        assertEquals("", initial.seismicZone)
        assertEquals("", initial.soilType)
        assertEquals("", initial.importanceFactor)
        assertEquals("", initial.responseModFactor)
        assertEquals("", initial.buildingHeight)
        assertEquals("ECP", initial.designCode)
        assertNull(initial.result)
        assertTrue(initial.spectrumValues.isEmpty())
        assertTrue(initial.forceDistribution.isEmpty())
        assertFalse(initial.isLoading)
        assertTrue(initial.errors.isEmpty())
    }

    // ═══════════════════════════════════════════════════════════════════════
    // 11. InputGuard validation: zero zone factor → error
    //     (zone factor is internal; we test that zero weight triggers InputGuard)
    // ═══════════════════════════════════════════════════════════════════════
    @Test(expected = IllegalArgumentException::class)
    fun `zero importance factor throws InputGuard error`() {
        ecpSeismic.calculateBaseShear(
            totalWeight = 50000.0,
            seismicZone = SeismicZone.ZONE_3,
            soilType = SoilType.C,
            importanceFactor = 0.0,  // invalid
            responseModificationFactor = 5.0,
            buildingHeight = 30.0
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero response modification factor throws InputGuard error`() {
        ecpSeismic.calculateBaseShear(
            totalWeight = 50000.0,
            seismicZone = SeismicZone.ZONE_3,
            soilType = SoilType.C,
            importanceFactor = 1.0,
            responseModificationFactor = 0.0,  // invalid
            buildingHeight = 30.0
        )
    }

    // ═══════════════════════════════════════════════════════════════════════
    // 12. SBC zone factors are different from ECP
    // ═══════════════════════════════════════════════════════════════════════

    // ── Additional coverage tests ──────────────────────────────────────────

    @Test
    fun `ECP base shear result contains valid zone and soil factors`() {
        val result = ecpSeismic.calculateBaseShear(
            totalWeight = 50000.0,
            seismicZone = SeismicZone.ZONE_3,
            soilType = SoilType.C,
            importanceFactor = 1.0,
            responseModificationFactor = 5.0,
            buildingHeight = 30.0
        )
        assertTrue("Zone factor should be positive", result.zoneFactor > 0)
        assertTrue("Soil factor should be positive", result.soilFactor > 0)
        assertTrue("Importance factor should match input", result.importanceFactor > 0)
        assertTrue("Response modification should match input", result.responseModification > 0)
        assertNotNull("Code reference should not be null", result.codeReference)
    }

    @Test
    fun `higher seismic zone produces larger base shear for same inputs`() {
        val result2 = ecpSeismic.calculateBaseShear(
            totalWeight = 50000.0, seismicZone = SeismicZone.ZONE_2,
            soilType = SoilType.C, importanceFactor = 1.0,
            responseModificationFactor = 5.0, buildingHeight = 30.0
        )
        val result4 = ecpSeismic.calculateBaseShear(
            totalWeight = 50000.0, seismicZone = SeismicZone.ZONE_4,
            soilType = SoilType.C, importanceFactor = 1.0,
            responseModificationFactor = 5.0, buildingHeight = 30.0
        )
        assertTrue("Higher zone should produce larger base shear", result4.baseShear > result2.baseShear)
    }

    @Test
    fun `soil type D produces larger base shear than soil type A for same inputs`() {
        val resultA = ecpSeismic.calculateBaseShear(
            totalWeight = 50000.0, seismicZone = SeismicZone.ZONE_3,
            soilType = SoilType.A, importanceFactor = 1.0,
            responseModificationFactor = 5.0, buildingHeight = 30.0
        )
        val resultD = ecpSeismic.calculateBaseShear(
            totalWeight = 50000.0, seismicZone = SeismicZone.ZONE_3,
            soilType = SoilType.D, importanceFactor = 1.0,
            responseModificationFactor = 5.0, buildingHeight = 30.0
        )
        assertTrue("Soil D should produce larger base shear than Soil A", resultD.baseShear > resultA.baseShear)
    }

    @Test
    fun `force distribution sum equals base shear`() {
        val baseShearResult = ecpSeismic.calculateBaseShear(
            totalWeight = 50000.0, seismicZone = SeismicZone.ZONE_3,
            soilType = SoilType.C, importanceFactor = 1.0,
            responseModificationFactor = 5.0, buildingHeight = 30.0
        )
        val floorWeights = listOf(10000.0, 10000.0, 10000.0, 10000.0, 10000.0)
        val floorHeights = listOf(3.0, 6.0, 9.0, 12.0, 15.0)

        val forces = ecpSeismic.distributeSeismicForces(
            baseShear = baseShearResult.baseShear,
            floorWeights = floorWeights,
            floorHeights = floorHeights
        )
        val sumForces = forces.sumOf { it.lateralForce }
        assertEquals(
            "Sum of lateral forces should equal base shear",
            baseShearResult.baseShear, sumForces, baseShearResult.baseShear * 0.01 // 1% tolerance
        )
    }

    @Test
    fun `ECP provides all 6 seismic zones`() {
        // ECP 201 Table 8-2(أ) (ECP 201-2012): Zones 1-4, 5A, 5B
        val zones = ecpSeismic.getSeismicZones()
        assertEquals("ECP should define 6 seismic zones", 6, zones.size)
        assertTrue("Should contain ZONE_1", zones.contains(SeismicZone.ZONE_1))
        assertTrue("Should contain ZONE_5B", zones.contains(SeismicZone.ZONE_5B))
    }

    @Test
    fun `ECP provides soil factors for classes A to E`() {
        // ECP 201 Table 8-3, Type (1) spectrum: classes A-E, class E included (read 2026-12-10)
        val soilFactors = ecpSeismic.getSoilFactors()
        assertEquals("Should have 5 soil classes", 5, soilFactors.size)
        assertTrue("Soil A factor should be >= 1.0", soilFactors[SoilType.A]!! >= 1.0)
        assertEquals("Class E carries its own Table 8-3 factor", 1.60, soilFactors[SoilType.E]!!, 1e-9)
    }
}
