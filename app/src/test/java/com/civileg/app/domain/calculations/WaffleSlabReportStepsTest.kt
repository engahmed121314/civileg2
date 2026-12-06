package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIWaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleBeamDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabReportSteps
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.calculations.sbc.SBCWaffleSlabDesign
import com.civileg.app.domain.entities.CalculationStep
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * The waffle PDF's methodology section may list only the steps the page's engine ran. It used to print one generic
 * slab list, whose load combination, moment coefficients and effective depth the SBC and ACI paths never compute.
 *
 * Hand check of the ECP load step on the default panel (Lx 6000, Ly 7500, S 600, bw 150, h 300, ts 50, DL 3, LL 3):
 *  self weight = 25 (ts + h) / 1000 = 25 x 350 / 1000 = 8.75 kN/m2
 *  wu = 1.4 (3 + 8.75) + 1.6 x 3 = 1.4 x 11.75 + 4.8 = 16.45 + 4.8 = 21.25 kN/m2
 */
class WaffleSlabReportStepsTest {

    private fun input(code: DesignCode) = WaffleSlabDesign.WaffleSlabInput(
        designCode = code,
        supportCase = WaffleSlabDesign.SupportCase.ON_BEAMS
    )

    private fun text(s: CalculationStep): String =
        listOf(s.title, s.formula, s.formulaWithValues, s.result, s.codeReference).joinToString(" | ")

    @Test
    fun ecpLoadStepReadsTheEnginesOwnFactors() {
        val r = ECPWaffleSlabDesign().design(input(DesignCode.ECP))
        assertEquals("hand check: 1.4 (3 + 8.75) + 1.6 x 3 = 21.25", 21.25, r.wu, 1e-9)
        assertEquals("hand check: 25 x 350 / 1000", 8.75, r.selfWeight, 1e-9)

        val steps = WaffleSlabReportSteps.of(input(DesignCode.ECP), r)
        assertEquals("the ECP page prints its load step first", "Ultimate load", steps[0].title)
        val load = steps.first { it.title == "Ultimate load" }

        // Both the formula and the substituted line are built from the constants the engine multiplies by.
        assertEquals(
            "wu = %.1f (DL + self weight) + %.1f LL".format(Locale.US, WaffleBeamDesign.GAMMA_D, WaffleBeamDesign.GAMMA_L),
            load.formula
        )
        assertEquals(
            "wu = %.1f x (3.00 + 8.75) + %.1f x 3.00 = 21.25 kN/m2".format(Locale.US, WaffleBeamDesign.GAMMA_D, WaffleBeamDesign.GAMMA_L),
            load.formulaWithValues
        )
        assertEquals("wu = 21.25 kN/m2", load.result)
    }

    @Test
    fun sbcAndAciWaffleStepsCarryNoLoadCombination() {
        for (code in listOf(DesignCode.SBC, DesignCode.ACI)) {
            val r = if (code == DesignCode.SBC) SBCWaffleSlabDesign().design(input(code))
            else ACIWaffleSlabDesign().design(input(code))
            assertEquals("$code computes no factored load", 0.0, r.wu, 0.0)

            val steps = WaffleSlabReportSteps.of(input(code), r)
            assertTrue("$code must not fall back to the generic slab list", steps.isNotEmpty())
            assertEquals(
                "$code prints the comparisons its review ran, one step each",
                r.safetyChecks.count { !it.informational },
                steps.size
            )
            for (s in steps) {
                val t = text(s)
                assertFalse("$code printed a load step it never ran: $t", t.contains("wu", ignoreCase = true))
                assertFalse("$code printed a partial factor it never used: $t", t.contains("1.4") || t.contains("1.6"))
                assertFalse("$code printed a moment coefficient: $t", t.contains("moment coefficient", ignoreCase = true))
                assertFalse("$code printed an effective depth: $t", t.contains("effective depth", ignoreCase = true))
            }
        }
    }

    @Test
    fun aRefusedPageListsItsOwnReasonInsteadOfTheGenericList() {
        val bad = WaffleSlabDesign.WaffleSlabInput(
            liveLoad = 6.0,
            supportCase = WaffleSlabDesign.SupportCase.ON_BEAMS
        )
        val r = ECPWaffleSlabDesign().design(bad)
        assertTrue("live load above 5 kN/m2 is refused, not designed", r.refusalReason != null)

        val steps = WaffleSlabReportSteps.of(bad, r)
        assertEquals("Design not issued", steps[0].title)
        assertFalse(steps.any { it.title.contains("Moment Coefficients", ignoreCase = true) })
    }
}
