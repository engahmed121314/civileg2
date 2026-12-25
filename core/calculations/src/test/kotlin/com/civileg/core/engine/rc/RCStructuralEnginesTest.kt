package com.civileg.core.engine.rc

import com.civileg.core.engine.exceptions.OverReinforcedException
import com.civileg.core.engine.exceptions.RebarCongestionException
import com.civileg.core.engine.exceptions.SectionUnsafeShearException
import com.civileg.core.engine.rc.aci.ACI318Engine
import com.civileg.core.engine.rc.ecp.ECP203Engine
import com.civileg.core.engine.rc.sbc.SBC304Engine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * اختبارات التدقيق الهندسي الصارمة للمحركات الخرسانية (Zero-Tolerance Verification Gate).
 * نسبة التفاوت المستهدفة: ≤ ±0.1% مقارنة بالحلول التحليلية المعتمدة.
 */
class RCStructuralEnginesTest {

    private val tolerance = 0.001 // 0.1% tolerance

    // =========================================================================
    // 1. ECP 203 Engine Tests
    // =========================================================================

    @Test
    fun testECP203BeamFlexure_ExactFormulasAndAccuracy() {
        // b 350, not 300: the corrected As below is 1149 mm2 in a 300 mm web, which is six 16 mm bars at 21.6 mm clear -
        // a section the engine refuses for congestion before this case can read a number off it. The corrected formula
        // finds more steel than the old one did, which is the whole point, and the case has to be wide enough to hold it.
        val input = ECP203Engine.BeamFlexureInput(
            muKnM = 200.0,
            fcuMpa = 30.0,
            fyMpa = 400.0,
            widthMm = 350.0,
            depthMm = 550.0,
            coverMm = 40.0,
            barDiameterMm = 16.0,
            stirrupDiameterMm = 8.0
        )

        val result = ECP203Engine.designBeamFlexure(input)

        // K = Mu / (fcu * b * d²) = 200e6 / (30 * 350 * 550²)
        val expectedK = 200e6 / (30.0 * 350.0 * 550.0 * 550.0)
        assertEquals(expectedK, result.ru, expectedK * tolerance)

        // kz = 1 - sqrt(1 - 2 K gamma_c / 0.67);  As = kz * 0.67 fcu b d / (gamma_c (fy / gamma_s)).
        // The line this replaces had gamma_s inside the discriminant and no 0.67 at all, and returned a smaller area
        // for the same section - 629 mm2 against 1220 mm2 on the worked case in the engine's own comment.
        val expectedDiscriminant = 1.0 - (2.0 * expectedK * 1.5 / 0.67)
        val expectedKz = 1.0 - Math.sqrt(expectedDiscriminant)
        val expectedAs = expectedKz * 0.67 * 30.0 * 350.0 * 550.0 / (1.5 * (400.0 / 1.15))
        assertEquals(expectedAs, result.asRequiredMm2, expectedAs * tolerance)
        // muRatio is the steel ratio mu = As fy / (fcu b d), read back off that area.
        assertEquals(expectedAs * 400.0 / (30.0 * 350.0 * 550.0), result.muRatio, result.muRatio * tolerance)

        assertTrue("Beam must be safe", result.isSafe)
        assertTrue("As provided must cover As required", result.asProvidedMm2 >= result.asRequiredMm2)
        assertTrue("Clear spacing must be >= 25mm", result.clearSpacingMm >= 25.0)
    }

    @Test(expected = OverReinforcedException::class)
    fun testECP203BeamFlexure_ThrowsOverReinforcedException() {
        val input = ECP203Engine.BeamFlexureInput(
            muKnM = 900.0, // Extremely high moment for small section
            fcuMpa = 25.0,
            fyMpa = 400.0,
            widthMm = 200.0,
            depthMm = 400.0
        )
        ECP203Engine.designBeamFlexure(input)
    }

    @Test(expected = RebarCongestionException::class)
    fun testECP203BeamFlexure_ThrowsRebarCongestionException() {
        // Mu 200, not 260: at 260 this section is over K,max = 0.126 for fy 400 and the engine refuses it for the
        // moment before the congestion check is reached, which is the corrected limit doing its job. 200 kN.m keeps
        // the section inside the limit and still needs more bars than 200 mm can space.
        val input = ECP203Engine.BeamFlexureInput(
            muKnM = 200.0,
            fcuMpa = 30.0,
            fyMpa = 400.0,
            widthMm = 200.0, // Narrow width cannot accommodate required 16mm bars in single layer
            depthMm = 550.0,
            coverMm = 50.0,
            barDiameterMm = 16.0,
            stirrupDiameterMm = 10.0
        )
        ECP203Engine.designBeamFlexure(input)
    }

    @Test
    fun testECP203BeamShear_ValidAndMaxLimits() {
        val input = ECP203Engine.BeamShearInput(
            quKn = 120.0,
            fcuMpa = 30.0,
            widthMm = 250.0,
            depthMm = 500.0
        )

        val result = ECP203Engine.checkBeamShear(input)
        val expectedQu = (120.0 * 1000.0) / (250.0 * 500.0) // 0.96 MPa
        assertEquals(expectedQu, result.quMpa, 0.001)

        // Printed values: concrete alone is 0.16 sqrt(fcu/gamma_c) before cracking (Eq [4-29]) and
        // 0.12 sqrt(fcu/gamma_c) after cracking (Eq [4-30]); the web steel carries q_su = qu - q_cu(cracked), Eq [4-33].
        val expectedQcuUncracked = 0.16 * Math.sqrt(30.0 / 1.5) // 0.7155 MPa, was 0.24 -> 1.0733
        assertEquals(expectedQcuUncracked, result.qcuMpa, 0.005)
        val expectedQcuCracked = 0.12 * Math.sqrt(30.0 / 1.5) // 0.5367 MPa
        assertEquals(expectedQcuCracked, result.qcuCrackedMpa, 0.005)
        assertEquals(expectedQu - expectedQcuCracked, result.qsuMpa, 0.005) // 0.4233 MPa
        assertFalse("0.96 MPa exceeds the printed 0.7155 MPa concrete-alone resistance", result.isConcreteSafeAlone)
        assertTrue("Shear must be safe", result.isSafe)
    }

    @Test(expected = SectionUnsafeShearException::class)
    fun testECP203BeamShear_ThrowsSectionUnsafeShearException() {
        val input = ECP203Engine.BeamShearInput(
            quKn = 600.0, // Extreme shear exceeding qu_max
            fcuMpa = 25.0,
            widthMm = 200.0,
            depthMm = 400.0
        )
        ECP203Engine.checkBeamShear(input)
    }

    @Test
    fun testECP203BeamShear_ConcreteAloneCaseTheWithdrawnCoefficientPassed() {
        // fcu 30, b 250, d 500, Qu 112.5 kN -> qu = 0.90 MPa.
        // The withdrawn 0.24 sqrt(fcu/gamma_c) gave 1.0733 MPa and credited the concrete with the whole
        // 0.90 MPa, so no web steel was called for. The printed 0.16 sqrt(fcu/gamma_c) is 0.7155 MPa.
        val input = ECP203Engine.BeamShearInput(
            quKn = 112.5,
            fcuMpa = 30.0,
            widthMm = 250.0,
            depthMm = 500.0
        )

        val result = ECP203Engine.checkBeamShear(input)

        assertEquals(0.90, result.quMpa, 0.001)
        assertEquals(0.7155, result.qcuMpa, 0.001)
        assertEquals(0.5367, result.qcuCrackedMpa, 0.001)
        assertFalse("Concrete alone must not be credited at 0.90 MPa", result.isConcreteSafeAlone)
        assertEquals(0.3633, result.qsuMpa, 0.001) // web steel now carries 0.3633 MPa
    }

    @Test
    fun testECP203BeamShear_MaxShearCeilingIsThePrinted4Point4() {
        // fcu 60, b 300, d 600, Qu 756 kN -> qu = 4.20 MPa.
        // The printed ceiling is 4.4 N/mm2, so this passes; the withdrawn 4.0 cap threw on it.
        val input = ECP203Engine.BeamShearInput(
            quKn = 756.0,
            fcuMpa = 60.0,
            widthMm = 300.0,
            depthMm = 600.0
        )

        val result = ECP203Engine.checkBeamShear(input)

        assertEquals(4.20, result.quMpa, 0.001)
        assertEquals(4.4, result.quMaxMpa, 0.001)
        assertEquals(3.4411, result.qsuMpa, 0.001)
        assertTrue("4.20 MPa is below the printed 4.4 MPa ceiling", result.isSafe)
    }

    @Test
    fun testECP203ShortColumnCapacity_ExactBenchmark() {
        val input = ECP203Engine.ShortColumnInput(
            acMm2 = 180_000.0, // 300x600 mm
            astMm2 = 1_608.5,  // 8Ø16
            fcuMpa = 30.0,
            fyMpa = 400.0
        )

        val capacityKn = ECP203Engine.calculateShortColumnCapacityKn(input)
        // Pu,max = 0.35 * 30 * (180000 - 1608.5) + 0.67 * 400 * 1608.5 = 1,873,110.75 + 431,078 = 2,304.188 kN
        val expectedPuKn = (0.35 * 30.0 * (180_000.0 - 1608.5) + 0.67 * 400.0 * 1608.5) / 1000.0
        assertEquals(expectedPuKn, capacityKn, expectedPuKn * tolerance)
    }

    @Test
    fun testECP203SlenderColumn_AdditionalMomentCalculation() {
        val input = ECP203Engine.SlenderColumnInput(
            puKn = 1000.0,
            muKnM = 50.0,
            bMm = 250.0,
            clearHeightMm = 4500.0,
            effectiveLengthFactorK = 1.0,
            isBraced = true
        )

        val result = ECP203Engine.analyzeSlenderColumn(input)
        // lambda = 4500 / 250 = 18.0 > 15 -> isSlender = true
        assertEquals(18.0, result.slendernessRatioLambda, 0.01)
        assertTrue(result.isSlender)

        // delta = 18² * 250 / 2000 = 40.5 mm
        assertEquals(40.5, result.deflectionMm, 0.01)

        // Madd = Pu * delta = 1000 * 0.0405 = 40.5 kN.m
        assertEquals(40.5, result.additionalMomentKnM, 0.01)

        // Mtotal = 50 + 40.5 = 90.5 kN.m
        assertEquals(90.5, result.totalDesignMomentKnM, 0.01)
    }

    // =========================================================================
    // 2. ACI 318M-19 Engine Tests
    // =========================================================================

    @Test
    fun testACI318WhitneyBeta1_Steps() {
        assertEquals(0.85, ACI318Engine.calculateBeta1(25.0), 0.001)
        assertEquals(0.85, ACI318Engine.calculateBeta1(28.0), 0.001)
        // fc' = 35 -> 0.85 - 0.05*(7/7) = 0.80
        assertEquals(0.80, ACI318Engine.calculateBeta1(35.0), 0.001)
        // fc' = 42 -> 0.75
        assertEquals(0.75, ACI318Engine.calculateBeta1(42.0), 0.001)
        // fc' = 60 -> min 0.65
        assertEquals(0.65, ACI318Engine.calculateBeta1(60.0), 0.001)
    }

    @Test
    fun testACI318PhiFlexure_Transitions() {
        val fy = 420.0
        val ey = fy / 200_000.0 // 0.0021

        assertEquals(0.65, ACI318Engine.calculatePhiFlexure(0.0015, fy), 0.001)
        assertEquals(0.90, ACI318Engine.calculatePhiFlexure(0.0055, fy), 0.001)

        // Transition at midpoint between 0.0021 and 0.0050: et = 0.00355
        val expectedMidPhi = 0.65 + 0.25 * ((0.00355 - ey) / (0.005 - ey))
        assertEquals(expectedMidPhi, ACI318Engine.calculatePhiFlexure(0.00355, fy), 0.001)
    }

    @Test
    fun testACI318BeamFlexure_TensionControlled() {
        val input = ACI318Engine.ACIBeamFlexureInput(
            muKnM = 150.0,
            fcPrimeMpa = 28.0,
            fyMpa = 420.0,
            widthMm = 300.0,
            depthMm = 500.0,
            coverMm = 40.0,
            barDiameterMm = 16.0
        )

        val result = ACI318Engine.designBeamFlexure(input)
        assertTrue("Beam must be safe", result.isSafe)
        assertTrue("Design moment φMn >= Mu", result.designMomentPhiMnKnM >= 150.0)
        assertTrue("Must be tension controlled (εt >= 0.005)", result.isTensionControlled)
        assertEquals(0.90, result.phiFactor, 0.01)
    }

    @Test
    fun testACI318BeamShear_SizeEffectFactor() {
        // d = 750 mm -> lambda_s = sqrt(2 / (1 + 0.004 * 750)) = sqrt(2 / 4) = 0.7071
        val input = ACI318Engine.ACIBeamShearInput(
            vuKn = 100.0,
            fcPrimeMpa = 28.0,
            widthMm = 300.0,
            depthMm = 750.0
        )

        val result = ACI318Engine.checkBeamShear(input)
        val expectedLambdaS = Math.sqrt(2.0 / (1.0 + 0.004 * 750.0))
        assertEquals(expectedLambdaS, result.sizeEffectFactorLambdaS, 0.001)

        // Vc = 0.17 * 1.0 * lambdaS * sqrt(28) * 300 * 750 / 1000
        val expectedVcKn = (0.17 * 1.0 * expectedLambdaS * Math.sqrt(28.0) * 300.0 * 750.0) / 1000.0
        assertEquals(expectedVcKn, result.concreteShearVcKn, expectedVcKn * tolerance)
        assertTrue(result.isSafe)
    }

    // =========================================================================
    // 3. SBC 304 Engine Tests
    // =========================================================================

    @Test
    fun testSBC304FactoredLoads() {
        // SBC 304-CR-2018 Table 5.3.1: (5.3.1a) U = 1.4D, (5.3.1b) U = 1.4D + 1.7L + 0.5(Lr or R), and this call
        // has no Lr or R. The reduced 1.2D and 1.6L are footnote [1] to (5.3.1b), allowed only with a special
        // inspection professional approved by the authority having jurisdiction, which the app cannot record.
        // The old comment here cited "SBC 301 Cl. 2.3" and a max(1.4D, 1.2D + 1.6L) that the table does not print.
        val load1 = SBC304Engine.factoredLoad(deadLoad = 10.0, liveLoad = 5.0)
        // 1.4*10 + 1.7*5 = 14 + 8.5 = 22.5
        assertEquals(22.5, load1, 0.001)

        val load2 = SBC304Engine.factoredLoad(deadLoad = 50.0, liveLoad = 2.0)
        // 1.4*50 + 1.7*2 = 70 + 3.4 = 73.4
        assertEquals(73.4, load2, 0.001)
    }
}
