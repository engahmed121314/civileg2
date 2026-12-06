package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.StepStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 6.2.5 on the columns page: the limit is the clause's own number, and there is no ceiling.
 *
 * 6.2.5a gives 22 for a column not braced against sidesway. 6.2.5b gives 34 + 12(M1/M2) for a braced one, with
 * 6.2.5c capping it at 40. This page carries no sign for its end moments, so it takes M1/M2 = -1, single curvature,
 * the end of the rule that permits least: 22. Above 22 the code does not refuse the column, 6.2.6 requires
 * second-order effects, and this page does not yet perform the code's own second-order check, so a column above the
 * limit is refused with that reason. The refusal is the page's limit, not a code ceiling.
 */
class SbcColumnSlendernessLimitTest {

    private fun design(
        b: Double, t: Double, H: Double, beamDepth: Double,
        isBraced: Boolean, code: DesignCode, topCond: Int = 1, botCond: Int = 1
    ) = ColumnDesignEngine.designColumn(
        b = b, t = t, H = H,
        beamDepthIn = beamDepth, beamDepthOut = beamDepth,
        cover = 40.0,
        Pu = 1200.0, MextIn = 40.0, MextOut = 0.0,
        fcu = 30.0, fy = 420.0,
        isBraced = isBraced,
        topCond = topCond, botCond = botCond,
        preferredDia = 16,
        code = code
    )

    private fun step(result: ColumnDesignResult) =
        result.calculationSteps.first { it.title == "Slenderness Classification" }

    @Test
    fun sbcBraced_klOverRAbove22_isRefusedWithTheTrueReason() {
        // 400 x 400, k = 0.75, clear height 3700, r = 400/root12: lambda = 0.75 * 3700 / 115.47 = 24.0
        val result = design(400.0, 400.0, 4200.0, 500.0, isBraced = true, code = DesignCode.SBC)
        assertEquals("Unsafe_Slender", result.columnClassification)
        assertTrue(result.warnings.any { it.contains("6.2.6") })
        assertTrue(result.warnings.any { it.contains("M1/M2 = -1") })
        assertTrue(step(result).formulaWithValues.contains("6.2.5b"))
    }

    @Test
    fun sbcBraced_klOverRAbove44_isRefusedWithTheTrueReason() {
        // lambda = 0.75 * 7700 / 115.47 = 50.0: refused, and the reason names 6.2.6 rather than a ceiling
        val result = design(400.0, 400.0, 8200.0, 500.0, isBraced = true, code = DesignCode.SBC)
        assertEquals("Unsafe_Slender", result.columnClassification)
        assertTrue(result.warnings.any { it.contains("6.2.6") })
    }

    @Test
    fun sbcUnbraced_klOverRAbove22_isRefusedWithTheTrueReason() {
        // k = 1.20 unbraced, lambda = 1.20 * 3849 / 115.47 = 40.0
        val result = design(400.0, 400.0, 4349.0, 500.0, isBraced = false, code = DesignCode.SBC)
        assertEquals("Unsafe_Slender", result.columnClassification)
        assertTrue(step(result).formulaWithValues.contains("6.2.5a"))
        assertTrue(result.warnings.any { it.contains("6.2.6") })
    }

    @Test
    fun sbcBraced_klOverRBelow22_isShort() {
        // lambda = 0.75 * 2500 / 115.47 = 16.2
        val result = design(400.0, 400.0, 3000.0, 500.0, isBraced = true, code = DesignCode.SBC)
        assertEquals("Short", result.columnClassification)
    }

    @Test
    fun sbcStepText_carriesNoFabricatedNumber() {
        val result = design(400.0, 400.0, 8200.0, 500.0, isBraced = true, code = DesignCode.SBC)
        val text = step(result).formulaWithValues + " " + step(result).formula + " " + step(result).result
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
