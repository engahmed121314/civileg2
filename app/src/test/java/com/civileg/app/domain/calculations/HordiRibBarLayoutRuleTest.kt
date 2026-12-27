// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.sbc.SBCHordiSlabDesign
import com.civileg.app.domain.calculations.utils.HordiVerdict
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * BeamBarLayout refuses a row of fewer than two bars on every code. That is an app rule and not a code
 * one: SBC 304-CR 2018 25.2.1 and 25.2.2 set clear spacing and layer contact, not a minimum bar count,
 * so the refusal is cited to no clause and the sentence the engineer reads says so.
 *
 * This is the section that rule fires on in this suite. A 100 mm rib with 20 mm cover and an 8 mm link
 * leaves 100 - 2 x 28 = 44 mm, and at 26.67 mm clear spacing (25.2.1 with a 20 mm aggregate) that holds
 * one 12 mm bar per row. Nothing else in the section fails: cover 20 is the Table 20.6.1.3.1 minimum,
 * the 50 mm topping meets 9.8.3.1, h 350 is inside 3.5 x 100, and flexure (2 phi 16, phi*Mn 40.8
 * against Mu 10), shear (phi*Vc 21.3 against Vu 5) and the deemed-to-satisfy deflection (l/h 11.4
 * against 16) all pass. So the verdict and its reason can only come from the layout.
 * d here is 350 - 20 - 8 - 25/2 = 309.5 mm, from the top of the topping.
 */
class HordiRibBarLayoutRuleTest {

    private fun sbc() = SBCHordiSlabDesign().designHordiSlab(
        fcu = 30.0, fy = 420.0, ribWidth = 100.0, ribSpacing = 400.0,
        totalThickness = 350.0, toppingThickness = 70.0, span = 4000.0,
        designMoment = 10.0, designShear = 5.0, loadCombination = LoadCombination.DEAD_LIVE,
        coverMm = 20.0, linkDiaMm = 8.0, mainBarDiaMm = 25.0,
        barBondClass = BarBondClass.DEFORMED,
        supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
        loadingApplicability = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS)

    @Test
    fun `one bar per row is refused, and the refusal is the stated reason`() {
        val r = sbc()
        assertTrue("44 mm usable at 26.67 mm clear holds one 12 mm bar per row, so the warning must name " +
            "the bar layout; warnings: ${r.warnings}",
            r.warnings.any { it.contains("At least two bars per row") })
        assertFalse("a single-bar row is not a designable section, so the verdict must not be safe", r.isSafe)
        assertTrue("a refused layout is a failed check, so this is FAIL and not INCOMPLETE",
            r.assessedFailure == true)
        assertTrue("the reason the verdict carries must be the layout refusal, not a missing input; " +
            "reasons: ${r.failedCheckReasons}",
            r.failedCheckReasons?.any { it.contains("At least two bars per row") } == true)
        // A refused layout is a failed check, so the page reads FAIL with that reason and not INCOMPLETE:
        // INCOMPLETE would send the engineer looking for an input to supply when there is none.
        assertEquals("a refused layout is FAIL, not INCOMPLETE", HordiVerdict.Kind.FAIL,
            HordiVerdict.classify(r).kind)
    }

    @Test
    fun `the refusal is cited to no clause, and says so`() {
        // A rule attributed to a clause that does not state it is worse than an uncited rule: an engineer
        // who checks the clause and finds nothing stops trusting the other citations on the page.
        val sentence = sbc().warnings.first { it.contains("At least two bars per row") }
        assertTrue("the sentence must declare the rule an app rule: $sentence", sentence.contains("app rule"))
        assertFalse("the sentence must not cite a clause for the minimum bar count: $sentence",
            sentence.contains("25.2.1") || sentence.contains("25.2.2"))
    }
}
