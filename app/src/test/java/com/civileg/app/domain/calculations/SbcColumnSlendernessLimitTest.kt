package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.ColumnDesignResult
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 6.2.5 and 6.6.4.5 on the columns page.
 *
 * 6.2.5a gives 22 for a column not braced against sidesway. 6.2.5b gives 34 + 12(M1/M2) for a braced one, with
 * 6.2.5c capping it at 40. This page carries no sign for its end moments, so it takes M1/M2 = -1, single curvature,
 * the end of the rule that permits least: 22.
 *
 * The code does not refuse a column above 22. 6.2.6 requires second-order effects, and a nonsway member gets them
 * from the 6.6.4.5 moment magnifier, which this page now performs (shared with the frames page). A sway member's
 * second-order effect is a story magnifier under 6.6.4.6.2; this page has no story, so it refuses that one and says
 * why.
 */
class SbcColumnSlendernessLimitTest {

    private fun design(
        b: Double, t: Double, H: Double, beamDepth: Double,
        isBraced: Boolean, code: DesignCode, pu: Double = 1200.0,
        topCond: Int = 1, botCond: Int = 1
    ) = ColumnDesignEngine.designColumn(
        b = b, t = t, H = H,
        beamDepthIn = beamDepth, beamDepthOut = beamDepth,
        cover = 40.0,
        Pu = pu, MextIn = 40.0, MextOut = 0.0,
        fcu = 30.0, fy = 420.0,
        isBraced = isBraced,
        topCond = topCond, botCond = botCond,
        preferredDia = 16,
        code = code
    )

    private fun step(result: ColumnDesignResult, title: String) =
        result.calculationSteps.first { it.title == title }

    private fun classificationStep(result: ColumnDesignResult) = step(result, "Slenderness Classification")

    private fun magnifierStep(result: ColumnDesignResult) = step(result, "Second-Order Moment (Nonsway Magnifier, 6.6.4.5)")

    @Test
    fun sbcBraced_klOverRAbove22_isDesignedWithTheNonswayMagnifier() {
        // 400 x 400, k = 0.75, clear height 3700, r = 400/root12: lambda = 0.75 * 3700 / 115.47 = 24.0
        // Re-baselined: this used to assert Unsafe_Slender. The 22 was the page's own stand-in while the page had no
        // 6.6.4.5 magnifier; with the magnifier present the code does not refuse a nonsway column above 22, so the
        // old pin was wrong and the column is designed.
        val result = design(400.0, 400.0, 4200.0, 500.0, isBraced = true, code = DesignCode.SBC)
        assertEquals("Long", result.columnClassification)
        assertTrue(result.MdesIn > result.MextIn)
        assertTrue(magnifierStep(result).formulaWithValues.contains("6.6.4.5"))
        assertTrue(magnifierStep(result).formulaWithValues.contains("6.6.4.5.4"))
    }

    @Test
    fun sbcBraced_klOverRAbove44_isDesignedWithTheNonswayMagnifier() {
        // lambda = 0.75 * 7700 / 115.47 = 50.0. Re-baselined: this used to assert Unsafe_Slender for the same reason.
        val result = design(400.0, 400.0, 8200.0, 500.0, isBraced = true, code = DesignCode.SBC)
        assertEquals("Long", result.columnClassification)
        assertTrue(result.MdesIn > result.MextIn)
        assertTrue(result.warnings.none { it.contains("not designed here") })
    }

    @Test
    fun sbcBraced_magnifierHasNoFiniteValue_isRefused() {
        // Same slender column, Pu = 2000 kN is not below 0.75 Pc, so 6.6.4.5.2 gives no finite delta: no
        // second-order moment can be formed and the member is not designed here.
        val result = design(400.0, 400.0, 8200.0, 500.0, isBraced = true, code = DesignCode.SBC, pu = 2000.0)
        assertTrue(result.warnings.any { it.contains("6.6.4.5.2") })
        assertTrue(result.warnings.any { it.contains("not designed here") })
        assertFalse(result.isSafe)
    }

    @Test
    fun sbcUnbraced_klOverRAbove22_isRefusedForTheStoryReason() {
        // k = 1.20 unbraced, lambda = 1.20 * 3849 / 115.47 = 40.0
        val result = design(400.0, 400.0, 4349.0, 500.0, isBraced = false, code = DesignCode.SBC)
        assertEquals("Unsafe_Slender", result.columnClassification)
        assertTrue(classificationStep(result).formulaWithValues.contains("6.2.5a"))
        assertTrue(result.warnings.any { it.contains("6.6.4.6.2") })
    }

    @Test
    fun sbcBraced_klOverRBelow22_isShortAndSaysNoMagnifierRan() {
        // lambda = 0.75 * 2500 / 115.47 = 16.2
        val result = design(400.0, 400.0, 3000.0, 500.0, isBraced = true, code = DesignCode.SBC)
        assertEquals("Short", result.columnClassification)
        assertEquals(result.MextIn, result.MdesIn, 1e-9)
        val row = step(result, "Additional Moment (Short Column)")
        assertTrue(row.result.contains("No magnifier applied"))
    }

    @Test
    fun sbcMagnifierRow_declaresBothConservativeInputs() {
        val result = design(400.0, 400.0, 8200.0, 500.0, isBraced = true, code = DesignCode.SBC)
        val text = magnifierStep(result).formulaWithValues
        assertTrue(text.contains("Cm = 1.0"))
        assertTrue(text.contains("beta_dns = 1.0"))
        assertTrue(text.contains("more moment"))
    }

    @Test
    fun sbcStepText_carriesNoFabricatedNumber() {
        val result = design(400.0, 400.0, 8200.0, 500.0, isBraced = true, code = DesignCode.SBC)
        val text = classificationStep(result).formulaWithValues + " " + classificationStep(result).formula +
            " " + classificationStep(result).result
        assertFalse(text.contains("Long≤44"))
        assertFalse(text.contains("Long<=44"))
        assertFalse(text.contains("Short≤15"))
    }

    @Test
    fun ecpBraced_klOverRAboveTable68_isStillRefused() {
        // ECP compares on He/t: lambda = 0.75 * 18666 / 400 = 35.0, above the Table 6-8 braced limit of 30
        val result = design(400.0, 400.0, 19166.0, 500.0, isBraced = true, code = DesignCode.ECP)
        assertEquals("Unsafe_Slender", result.columnClassification)
        assertTrue(result.warnings.any { it.contains("Table 6-8") })
    }
}
