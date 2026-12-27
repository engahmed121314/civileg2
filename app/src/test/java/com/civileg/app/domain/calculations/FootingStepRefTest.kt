// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIFooting
import com.civileg.app.domain.calculations.base.FootingDesignResult
import com.civileg.app.domain.calculations.base.MinimumSteel
import com.civileg.app.domain.calculations.ecp.ECPFooting
import com.civileg.app.domain.calculations.sbc.SBCFooting
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** One canned reference sat under all five footing steps: the bearing step cited Eq 4-29 shear and Eq 4-44/4-46 punching,
 *  and the plan-size step cited a rule it does not perform. Each step now states what governs it, or says the rule is the
 *  app's own where no clause fixes it. The flexural step names one requirement: whichever of flexure and the minimum
 *  actually produced the design's limit.
 *
 *  The flexural sentence is decided inside the engine from the minimum steel it sized against. The page's record does not
 *  carry that minimum, so this test reads it from the code lane the page designs through, and checks that the page and the
 *  lane are the same design before comparing the sentence with it. */
class FootingStepRefTest {

    /** The page's entry point. The constructor takes the settings manager, which none of these steps reads. */
    private fun footing(code: DesignCode) = CalculatorEngine(io.mockk.mockk(relaxed = true)).calculateFooting(
        type = CalculatorEngine.FootingType.ISOLATED, p = 1200.0, fcu = 25.0, fy = 360.0, soil = 150.0,
        colB = 400.0, colT = 400.0, code = code, ps = 900.0,
        coverMm = if (code == DesignCode.ECP) 50.0 else null
    )

    /**
     * The same isolated-footing design, taken from the code lane the page calls, with the arguments the page passes for an
     * isolated footing: initial depth 600 mm, no moments, DEAD_LIVE, and the entered service load. The lane's result is the
     * one that carries [FootingDesignResult.minimumSteel]; the page's record does not.
     */
    private fun lane(code: DesignCode): FootingDesignResult = when (code) {
        DesignCode.ECP -> ECPFooting().also { it.coverMm = 50.0 }
        DesignCode.ACI -> ACIFooting()
        DesignCode.SBC -> SBCFooting()
    }.designIsolatedFooting(
        fcu = 25.0, fy = 360.0, columnWidth = 400.0, columnDepth = 400.0,
        axialLoad = 1200.0, momentX = 0.0, momentY = 0.0,
        soilBearingCapacity = 150.0, footingDepth = 600.0,
        loadCombination = LoadCombination.DEAD_LIVE, serviceAxialLoad = 900.0
    )

    /** The lane and the page must be one design, or the sentence is being checked against a different calculation. */
    private fun assertSameDesign(code: DesignCode) {
        val page = footing(code)
        val lane = lane(code)
        assertEquals("$code plan width", lane.requiredWidth, page.width, 1e-9)
        assertEquals("$code plan length", lane.requiredLength, page.length, 1e-9)
        assertEquals("$code thickness", lane.requiredThickness, page.thickness, 1e-9)
        assertEquals("$code soil pressure", lane.soilPressure, page.soilPressure, 1e-9)
    }

    @Test
    fun noFootingStepNamesAnEdition() {
        // The edition the engine implements is not verified, and the sheet now says so once above the step table
        // (StepsBasisNotice). A row that printed "ECP 203-2025" contradicted that sentence on the same page.
        for (code in DesignCode.entries) {
            footing(code).calculationSteps.forEach { step ->
                assertFalse(
                    "step ${step.stepNumber} names an edition: ${step.codeReference}",
                    Regex("20\\d\\d").containsMatchIn(step.codeReference)
                )
            }
        }
    }

    @Test
    fun everyEcopFootingStepStatesWhatGovernsIt() {
        assertSameDesign(DesignCode.ECP)
        val res = footing(DesignCode.ECP)
        val lane = lane(DesignCode.ECP)
        val steps = res.calculationSteps
        // Six: the cover line is a step of its own, added after this count was pinned. refs[0] is that step and the
        // design steps this test was written for are refs[1] to refs[5].
        assertEquals("the footing page prints six steps", 6, steps.size)
        assertTrue("the cover step states where its cover came from: ${steps[0].codeReference}", steps[0].codeReference.isNotBlank())
        val refs = steps.map { it.codeReference }
        // 1 and 3 are the app's own rules, in the same sentences ACI and SBC already print: no clause fixes the plan area,
        // and the allowable bearing is the value the engineer entered. ECP's sentence names no other code's clause.
        assertEquals("App rule: plan area and proportions are the app's own; no clause fixes them", refs[1])
        assertEquals("App rule: plan area and proportions are the app's own; no clause fixes them", refs[2])
        assertEquals("App rule: the allowable bearing is the value you entered; no clause number is held for the comparison", refs[3])
        assertTrue("the bearing step names no shear or punching equation: ${refs[3]}", !refs[3].contains("4-29") && !refs[3].contains("4-46"))
        assertTrue("and no other code's clause: ${refs[3]}", !refs[3].contains("SBC"))
        // 4 is punching, with the net force it is computed on named.
        assertEquals("Eq 4-46 (punching; net force per Eq 4-44)", refs[4])
        // 5 names the requirement that governs this design and not both: the engine's limit is max(As,flexure, As,min),
        // and the minimum is the number the lane reports, taken on the strip width the lane chose.
        val minSteel = lane.minimumSteel
        val minGoverns = minSteel is MinimumSteel.Known && minSteel.mm2PerMetre >= lane.reinforcement.astRequired - 1e-9
        assertEquals(
            if (minGoverns) "App rule: the minimum steel governs; its clause is not yet read from the print"
            else "Eq 4-4, Table 4-1 (single-reinforcement limit)",
            refs[5]
        )
        // The sentence and the step have to come from the same numbers: the flexural step prints the required steel the
        // lane computed, so a sentence about the minimum cannot belong to a different design.
        assertTrue(
            "the flexural step must print the required steel the lane computed: ${steps[5].formulaWithValues}",
            steps[5].formulaWithValues.contains("%.0f".format(lane.reinforcement.astRequired))
        )
        assertTrue("no single line under all five: $refs", refs.distinct().size >= 4)
    }

    @Test
    fun theOtherCodesSayTheSameWhereTheRuleIsTheApps() {
        for (code in listOf(DesignCode.ACI, DesignCode.SBC)) {
            assertSameDesign(code)
            val refs = footing(code).calculationSteps.map { it.codeReference }
            assertEquals("plan size is the app's rule for $code", "App rule: plan area and proportions are the app's own; no clause fixes them", refs[1])
            assertTrue("no step is left without a reference for $code: $refs", refs.all { it.isNotBlank() })
            assertTrue("no shear equation on the bearing step for $code: ${refs[3]}", !refs[3].contains("4-29"))
            // The ACI and SBC footing engines expose no minimum, so the flexural step admits that instead of naming a clause
            // that may not have governed. One sentence serves every lane that cannot say, and the lane is what says so.
            assertTrue(
                "$code lane must report no minimum, or the flexural sentence below is wrong",
                lane(code).minimumSteel is MinimumSteel.NotExposed
            )
            assertEquals("App rule: the engine that sized this footing exposes no minimum steel, so which requirement governed is not stated here", refs[5])
        }
    }
}
