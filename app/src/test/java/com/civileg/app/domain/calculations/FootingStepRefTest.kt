package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.MinimumSteel
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** One canned reference sat under all five footing steps: the bearing step cited Eq 4-29 shear and Eq 4-44/4-46 punching,
 *  and the plan-size step cited a rule it does not perform. Each step now states what governs it, or says the rule is the
 *  app's own where no clause fixes it. The flexural step names one requirement: whichever of flexure and the minimum
 *  actually produced the design's limit. */
class FootingStepRefTest {
    private fun footing(code: DesignCode) = CalculatorEngine().calculateFooting(
        type = CalculatorEngine.FootingType.ISOLATED, p = 1200.0, fcu = 25.0, fy = 360.0, soil = 150.0,
        colB = 400.0, colT = 400.0, code = code, ps = 900.0
    )

    @Test
    fun everyEcopFootingStepStatesWhatGovernsIt() {
        val res = footing(DesignCode.ECP)
        val steps = res.calculationSteps
        assertEquals("the footing page prints five steps", 5, steps.size)
        val refs = steps.map { it.codeReference }
        // 1 and 3 are the app's own rules, in the same sentences ACI and SBC already print: no clause fixes the plan area,
        // and the allowable bearing is the value the engineer entered. ECP's sentence names no other code's clause.
        assertEquals("App rule: plan area and proportions are the app's own; no clause fixes them", refs[0])
        assertEquals("App rule: plan area and proportions are the app's own; no clause fixes them", refs[1])
        assertEquals("App rule: the allowable bearing is the value you entered; no clause number is held for the comparison", refs[2])
        assertTrue("the bearing step names no shear or punching equation: ${refs[2]}", !refs[2].contains("4-29") && !refs[2].contains("4-46"))
        assertTrue("and no other code's clause: ${refs[2]}", !refs[2].contains("SBC"))
        // 4 is punching, with the net force it is computed on named.
        assertEquals("ECP 203-2025 Eq 4-46 (punching; net force per Eq 4-44)", refs[3])
        // 5 names the requirement that governs this design and not both: the engine's limit is max(As,flexure, As,min).
        val minSteel = res.minimumSteel
        val minGoverns = minSteel is MinimumSteel.Known && minSteel.mm2PerMetre >= res.reinforcement.astRequired - 1e-9
        assertEquals(
            if (minGoverns) "App rule: the minimum steel governs; its clause is not yet read from the print"
            else "ECP 203-2025 Eq 4-4, Table 4-1 (single-reinforcement limit)",
            refs[4]
        )
        assertTrue("no single line under all five: $refs", refs.distinct().size >= 4)
    }

    @Test
    fun theOtherCodesSayTheSameWhereTheRuleIsTheApps() {
        for (code in listOf(DesignCode.ACI, DesignCode.SBC)) {
            val refs = footing(code).calculationSteps.map { it.codeReference }
            assertEquals("plan size is the app's rule for $code", "App rule: plan area and proportions are the app's own; no clause fixes them", refs[0])
            assertTrue("no step is left without a reference for $code: $refs", refs.all { it.isNotBlank() })
            assertTrue("no shear equation on the bearing step for $code: ${refs[2]}", !refs[2].contains("4-29"))
            // The ACI and SBC footing engines expose no minimum, so the flexural step admits that instead of naming a clause
            // that may not have governed. One sentence serves every lane that cannot say.
            assertEquals("App rule: the engine that sized this footing exposes no minimum steel, so which requirement governed is not stated here", refs[4])
        }
    }
}
