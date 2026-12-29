package com.civileg.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The quality page does not run without a design code, because the code is where every number and every clause on it
 * comes from. These cases pin both halves: an unchosen code refuses with a sentence that says so, and a chosen one is
 * let through - a gate that refuses everything would pass the first case alone.
 */
class DesignCodeGateTest {

    @Test
    fun unchosenCode_refusesAndNamesTheCodeAsTheSource() {
        try {
            requireDesignCodeChosen(false)
            fail("a run with no design code chosen must not be allowed")
        } catch (expected: IllegalArgumentException) {
            assertEquals(NO_DESIGN_CODE, expected.message)
            assertTrue("the sentence says the code is the source", expected.message!!.contains("comes from the code"))
            assertTrue("the sentence says to pick one", expected.message!!.contains("pick one"))
        }
    }

    @Test
    fun chosenCode_runs() {
        requireDesignCodeChosen(true)
    }

    @Test
    fun unchosenSteelSection_refusesAndNamesTheSectionAsWhatTheChecksRunAgainst() {
        try {
            requireSteelSectionChosen("")
            fail("the steel check must not run with no section chosen")
        } catch (expected: IllegalArgumentException) {
            assertEquals(NO_STEEL_SECTION, expected.message)
            assertTrue("the sentence says the section is what the checks run against",
                expected.message!!.contains("run against"))
        }
        requireSteelSectionChosen("IPE 200")
    }

    @Test
    fun theSteelCardOpensWithNoSectionChosen() {
        assertEquals("", SteelQCState().sectionKey)
    }

    @Test
    fun everyQualityPageStateOpensWithNoCodeChosen() {
        assertFalse(ConcreteQCState().designCodeChosen)
        assertFalse(SoilQCState().designCodeChosen)
        assertFalse(RebarQCState().designCodeChosen)
        assertFalse(SteelQCState().designCodeChosen)
        assertFalse(RoadsQCState().designCodeChosen)
        assertFalse(BridgesQCState().designCodeChosen)
        assertFalse(TunnelsQCState().designCodeChosen)
        assertFalse(BuildingsQCState().designCodeChosen)
    }
}
