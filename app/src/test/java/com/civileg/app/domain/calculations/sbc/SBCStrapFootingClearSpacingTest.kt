package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.aci.ACIStrapFooting
import com.civileg.core.engineering.StrapFootingDesignEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 25.2.1 (printed page 201): for parallel nonprestressed reinforcement in a horizontal layer, clear
 * spacing is at least the greatest of 25 mm, db, and (4/3) d_agg. The strap beam's mat is checked in the width left
 * inside the links after cover, not across the full width, and the result says which of the three states it is in:
 * fits, does not fit, or not checked because the rule or the aggregate is missing.
 *
 * Nothing here claims coverage for ECP or ACI. The ACI case below asserts the opposite: without an ACI rule supplied
 * the check reports itself as not run.
 */
class SBCStrapFootingClearSpacingTest {

    private val medium = StrapFootingDesignEngine.Inputs(
        600.0, 900.0, 4000.0, 350.0, 450.0, 400.0, 500.0, 180.0, 28.0, 420.0, 400.0
    )

    @Test
    fun theMediumCaseTopMatDoesNotFitAndIsNotCertified() {
        val r = SBCStrapFooting().design(medium.copy(maxAggregateMm = 20.0))
        // 400 mm beam, 75 mm cover each face, 8 mm links: 234 mm of usable width. 3908 mm2 needs 13 dia20, which leaves
        // a negative clear distance; (4/3) x 20 = 26.7 mm is what the clause asks for.
        assertFalse(r.isSafe)
        assertEquals(listOf("Strap beam top"), r.unbuildableMats)
        assertTrue("the check ran, so nothing is incomplete: ${r.spacingIncomplete}", r.spacingIncomplete.isEmpty())
        assertEquals(13, r.strapBeam.topReinforcement.numberOfBars)
        assertEquals(3908.0, r.strapBeam.topReinforcement.areaRequired, 20.0)
        assertTrue(
            "the reason names the section, the clear distance and the clause value: ${r.warningsEn}",
            r.warningsEn.any {
                it.startsWith("Strap beam top") && it.contains("26.7 mm") && it.contains("234 mm of usable width")
            }
        )
        // The remedy is no longer a diameter that cannot be placed: no arrangement in this section is offered as a fix.
        assertTrue(
            "no impossible diameter is offered: ${r.warningsEn}",
            r.warningsEn.none { it.contains("would give") && it.contains("bars at") }
        )
    }

    @Test
    fun aWideEnoughBeamPassesTheSameCheck() {
        val r = SBCStrapFooting().design(medium.copy(strapBeamWidth = 800.0, maxAggregateMm = 20.0))
        assertTrue("this section can carry the mat: ${r.warningsEn}", r.isSafe)
        assertTrue(r.unbuildableMats.isEmpty())
        assertTrue(r.spacingIncomplete.isEmpty())
        assertEquals(11, r.strapBeam.topReinforcement.numberOfBars)
        assertEquals(3412.0, r.strapBeam.topReinforcement.areaRequired, 20.0)
    }

    @Test
    fun withoutTheAggregateTheCheckIsNotRun() {
        val r = SBCStrapFooting().design(medium)
        assertFalse(r.isSafe)
        assertEquals(2, r.spacingIncomplete.size)
        assertTrue(
            "the gap is named as the aggregate, not as a missing rule: ${r.spacingIncomplete}",
            r.spacingIncomplete.all { it.contains("no nominal maximum aggregate entered") }
        )
        assertTrue(r.unbuildableMats.isEmpty())
        assertTrue(
            "the sheet says the check was not run: ${r.warningsEn}",
            r.warningsEn.any { it.startsWith("Bar clear spacing not checked") }
        )
    }

    @Test
    fun theAciLaneDoesNotInheritTheSbcRule() {
        val r = ACIStrapFooting().design(medium.copy(maxAggregateMm = 20.0))
        assertFalse(r.isSafe)
        assertEquals(2, r.spacingIncomplete.size)
        assertTrue(
            "no ACI rule was supplied, so nothing is checked rather than the SBC rule borrowed: ${r.spacingIncomplete}",
            r.spacingIncomplete.all { it.contains("no clear-spacing rule supplied for this code") }
        )
    }
}
