package com.civileg.app.domain.calculations.soilstructure

import com.civileg.app.domain.calculations.base.SoilStructureInteraction
import com.civileg.app.domain.calculations.soilstructure.ACISOilStructure
import com.civileg.app.domain.calculations.soilstructure.ECPSoilStructure
import com.civileg.app.domain.calculations.soilstructure.SBCSoilStructure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * اختبار شامل لتفاعل المنشأ مع التربة (Soil-Structure Interaction Test).
 * يغطي: ECP/ACI/SBC، توزيع الضغوط، الهبوط، الاستقرار (الانقلاب، الانزلاق، التحمل)، InputGuard.
 */
class SoilStructureTest {

    private val baseInputs = SoilStructureInteraction.Inputs(
        foundationLengthMm = 5000.0,
        foundationWidthMm = 4000.0,
        foundationThicknessMm = 400.0,
        columnLoadKN = 500.0,
        momentKNm = 100.0,
        soilBearingCapacityKpa = 150.0,
        soilUnitWeightKnm3 = 18.0,
        frictionAngleDeg = 30.0,
        fcu = 25.0,
        fy = 360.0,
        embedmentDepthMm = 500.0
    )

    @Test
    fun allCodesProduceSafeResultsForNormalInputs() {
        val engines = listOf(ECPSoilStructure(), ACISOilStructure(), SBCSoilStructure())
        engines.forEach { engine ->
            val res = engine.design(baseInputs)
            assertTrue(" bearing checks must pass", res.bearingChecksPass)
            assertFalse(" never an unqualified safe", res.isSafe)
            assertTrue("max pressure > 0", res.maxSoilPressureKpa > 0.0)
            assertTrue("average pressure > 0", res.bearing.averagePressureKpa > 0.0)
            assertTrue("overturning FS > 0", res.stability.factorOfSafetyOverturning > 0.0)
            assertTrue("bearing FS > 0", res.stability.factorOfSafetyBearing > 0.0)
            assertTrue("calculation steps not empty", res.calculationSteps.isNotEmpty())
            assertTrue("code notes not empty", res.codeNotes.isNotEmpty())
        }
    }

    @Test
    fun verticalEquilibriumAveragePressure() {
        val res = ECPSoilStructure().design(baseInputs)
        val area = (baseInputs.foundationLengthMm / 1000.0) * (baseInputs.foundationWidthMm / 1000.0)
        // N = column 500 + footing 25 x 20 x 0.4 = 200 + soil over it 18 x 20 x 0.1 = 36 -> 736 kN over 20 m2.
        val expectedAvg = (baseInputs.columnLoadKN + 200.0 + 36.0) / area
        assertEquals("average pressure must equal N/A", expectedAvg, res.bearing.averagePressureKpa, 0.01)
    }

    @Test
    fun maxPressureGreaterThanAverageWhenMomentPositive() {
        val res = ECPSoilStructure().design(baseInputs)
        assertTrue("max pressure >= average pressure", res.maxSoilPressureKpa >= res.bearing.averagePressureKpa)
    }

    @Test
    fun minPressureLessThanAverageWhenMomentPositive() {
        val res = ECPSoilStructure().design(baseInputs)
        assertTrue("min pressure <= average pressure", res.minSoilPressureKpa <= res.bearing.averagePressureKpa)
    }

    @Test
    fun zeroMomentGivesUniformPressure() {
        val uniformInputs = baseInputs.copy(momentKNm = 0.0)
        val res = ECPSoilStructure().design(uniformInputs)
        assertEquals("max == min when M=0", res.maxSoilPressureKpa, res.minSoilPressureKpa, 0.01)
        assertEquals("max == average when M=0", res.maxSoilPressureKpa, res.bearing.averagePressureKpa, 0.01)
    }

    @Test
    fun largerFootingReducesPressure() {
        val smallFooting = baseInputs.copy(foundationLengthMm = 1000.0, foundationWidthMm = 1000.0)
        val largeFooting = baseInputs.copy(foundationLengthMm = 3000.0, foundationWidthMm = 3000.0)
        val smallRes = ECPSoilStructure().design(smallFooting)
        val largeRes = ECPSoilStructure().design(largeFooting)
        assertTrue("Larger footing reduces max pressure",
            largeRes.maxSoilPressureKpa < smallRes.maxSoilPressureKpa)
    }

    @Test
    fun higherLoadIncreasesPressure() {
        val lowLoad = baseInputs.copy(columnLoadKN = 200.0)
        val highLoad = baseInputs.copy(columnLoadKN = 800.0)
        val lowRes = ECPSoilStructure().design(lowLoad)
        val highRes = ECPSoilStructure().design(highLoad)
        assertTrue("Higher load increases max pressure",
            highRes.maxSoilPressureKpa > lowRes.maxSoilPressureKpa)
    }

    @Test(expected = IllegalArgumentException::class)
    fun ecpRejectsZeroFoundationLength() {
        ECPSoilStructure().design(baseInputs.copy(foundationLengthMm = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun aciRejectsNegativeColumnLoad() {
        ACISOilStructure().design(baseInputs.copy(columnLoadKN = -100.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun sbcRejectsZeroSoilBearing() {
        SBCSoilStructure().design(baseInputs.copy(soilBearingCapacityKpa = 0.0))
    }

    @Test
    fun signedMomentProducesSymmetricPressureEnvelope() {
        val positive = ECPSoilStructure().design(baseInputs.copy(momentKNm = 50.0))
        val negative = ECPSoilStructure().design(baseInputs.copy(momentKNm = -50.0))

        assertEquals(positive.maxSoilPressureKpa, negative.maxSoilPressureKpa, 0.001)
        assertEquals(positive.minSoilPressureKpa, negative.minSoilPressureKpa, 0.001)
    }

    @Test
    fun codeSelectionDoesNotChangeResultsAndPageSaysSo() {
        val ecp = ECPSoilStructure().design(baseInputs)
        val sbc = SBCSoilStructure().design(baseInputs)
        val aci = ACISOilStructure().design(baseInputs)
        assertEquals(ecp.maxSoilPressureKpa, sbc.maxSoilPressureKpa, 0.0)
        assertEquals(ecp.maxSoilPressureKpa, aci.maxSoilPressureKpa, 0.0)
        listOf(ecp, sbc, aci).forEach { r ->
            assertTrue("notes must say the code does not change results", r.codeNotes.any { it.contains("لا يغيّر") })
        }
    }

    @Test
    fun calculationStepsContainKeyInfo() {
        val res = ECPSoilStructure().design(baseInputs)
        val stepsText = res.calculationSteps.joinToString(" ")
        assertTrue("steps must mention area", stepsText.contains("مساحة") || stepsText.contains("area"))
        assertTrue("steps must mention pressure", stepsText.contains("ضغط") || stepsText.contains("pressure"))
    }

    @Test
    fun bearingFSMustBeCalculated() {
        val res = ECPSoilStructure().design(baseInputs)
        val expectedFS = baseInputs.soilBearingCapacityKpa / res.maxSoilPressureKpa
        assertEquals("bearing factor of safety", expectedFS, res.stability.factorOfSafetyBearing, 0.01)
    }

    @Test
    fun handCheckSmallEccentricity() {
        // N=736 (column 500 + footing 200 + soil over 36), A=20, pavg=36.8, Z=4*25/6=16.667, dP=6 -> 42.8 / 30.8
        // FS_ot = 736*2.5/100 = 18.4
        val res = ECPSoilStructure().design(baseInputs)
        assertEquals(42.8, res.maxSoilPressureKpa, 0.01)
        assertEquals(30.8, res.minSoilPressureKpa, 0.01)
        assertEquals(18.4, res.stability.factorOfSafetyOverturning, 0.001)
    }

    @Test
    fun handCheckPartialContact() {
        // L=3,B=2,P=600,M=420. Footing 25 x 6 x 0.4 = 60, soil over 18 x 6 x 0.1 = 10.8, N = 670.8.
        // e = 420/670.8 = 0.626 > L/6 = 0.5 ; contact = 3*(1.5-0.626) = 2.622 ; qmax = 2*670.8/(2*2.622) = 255.9
        val res = ECPSoilStructure().design(baseInputs.copy(
            foundationLengthMm = 3000.0, foundationWidthMm = 2000.0,
            columnLoadKN = 600.0, momentKNm = 420.0, soilBearingCapacityKpa = 300.0))
        assertEquals(255.87, res.maxSoilPressureKpa, 0.01)
        assertEquals(0.0, res.minSoilPressureKpa, 0.0001)
        assertFalse("outside kern must not pass", res.bearing.isSafe)
    }

    @Test
    fun slidingOnlyWhenHorizontalForceGiven() {
        val none = ECPSoilStructure().design(baseInputs)
        assertTrue(none.stability.factorOfSafetySliding.isInfinite())
        // N tan30 / H = 736*0.57735/100 = 4.249
        val withH = ECPSoilStructure().design(baseInputs.copy(horizontalForceKN = 100.0))
        assertEquals(4.249, withH.stability.factorOfSafetySliding, 0.001)
    }

    @Test
    fun fsValuesDoNotAffectVerdict() {
        // H=1000 -> sliding FS = 736*0.57735/1000 = 0.425 (info only), bearing+kern pass -> still safe
        val res = ECPSoilStructure().design(baseInputs.copy(horizontalForceKN = 1000.0))
        assertEquals(0.425, res.stability.factorOfSafetySliding, 0.001)
        assertTrue(res.bearingChecksPass)
        assertFalse("must not be an unqualified safe", res.isSafe)
        assertTrue(res.verdict.contains("غير مكتمل"))
        assertTrue(res.codeNotes.any { it.contains("غير مصدّرة") })
    }

    @Test
    fun verdictIsBearingAndNoTensionOnly() {
        val over = ECPSoilStructure().design(baseInputs.copy(soilBearingCapacityKpa = 20.0))
        assertFalse(over.isSafe)
        assertFalse(over.bearingChecksPass) // qmax 42.8 > 20
        assertTrue("failure outranks incomplete", over.verdict.startsWith("غير آمن") && !over.verdict.contains("غير مكتمل"))
    }
}
