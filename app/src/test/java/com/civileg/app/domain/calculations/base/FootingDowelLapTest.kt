package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The footing dowel lap moves when an input moves, and it says which item of 4-2-5-4-4-1 produced it.
 *
 * This is the page-level question in testable form: the page supplies fcu, fy and the dowel diameter, and the number it
 * prints has to change when they change. The hand values below are Eq 4-66 evaluated for a deformed bar in tension at
 * fcu 25, with the 40 phi minimum nowhere near governing:
 *   fy 420, dia 16: 0.75 x (420/1.15) / (4 x 0.30 x sqrt(25/1.5)) = 55.92 phi, so Ld = 894.7 mm
 *   fy 500, dia 16: 66.56 phi, so Ld = 1065.0 mm
 *   fy 420, dia 20: 55.92 phi, so Ld = 1118.4 mm
 * The lap is item (c)'s 1.3 Ld because the page enters no centre spacing, so 1163.1, 1384.5 and 1453.9 mm.
 */
class FootingDowelLapTest {

    @Test
    fun theLapFollowsTheBarAndTheSteel() {
        val base = FootingDowelLap.forDowel(DesignCode.ECP, 25.0, 420.0, 16.0)!!
        assertEquals(1163.1, base.first, 0.2)
        assertTrue("the item has to travel with the length: ${base.second}", base.second.contains("(c)"))

        val strongerSteel = FootingDowelLap.forDowel(DesignCode.ECP, 25.0, 500.0, 16.0)!!
        assertEquals(1384.5, strongerSteel.first, 0.2)

        val biggerBar = FootingDowelLap.forDowel(DesignCode.ECP, 25.0, 420.0, 20.0)!!
        assertEquals(1453.9, biggerBar.first, 0.2)

        val strongerConcrete = FootingDowelLap.forDowel(DesignCode.ECP, 35.0, 420.0, 16.0)!!
        assertTrue(
            "stronger concrete shortens the bond length: ${strongerConcrete.first} against ${base.first}",
            strongerConcrete.first < base.first
        )
    }

    @Test
    fun theSpacingConditionIsWhatBuysTheShortLap() {
        val withSpacing = FootingDowelLap.forDowel(DesignCode.ECP, 25.0, 420.0, 16.0, centreSpacingMm = 1200.0)!!
        assertEquals(894.7, withSpacing.first, 0.2)
        assertTrue("item (b) is the one that applies: ${withSpacing.second}", withSpacing.second.contains("(b)"))
        val tooClose = FootingDowelLap.forDowel(DesignCode.ECP, 25.0, 420.0, 16.0, centreSpacingMm = 1100.0)!!
        assertEquals(1163.1, tooClose.first, 0.2)
    }

    @Test
    fun aCodeWithoutTheRuleSaysSoInsteadOfBorrowingOne() {
        assertNull(FootingDowelLap.forDowel(DesignCode.ACI, 25.0, 420.0, 16.0))
        assertNull(FootingDowelLap.forDowel(DesignCode.SBC, 25.0, 420.0, 16.0))
        assertNull("no dowel, no lap", FootingDowelLap.forDowel(DesignCode.ECP, 25.0, 420.0, 0.0))
        assertNull("no strength, no length", FootingDowelLap.forDowel(DesignCode.ECP, 0.0, 420.0, 16.0))
    }
}
