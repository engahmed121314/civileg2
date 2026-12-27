// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.RetainingWallInput
import com.civileg.app.domain.calculations.sbc.SBCRetainingWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 303 7.4.1: "Sliding stability shall be adequate without including passive pressure at the toe ... The factor of
 * safety against sliding shall not be less than 1.5 for cohesionless backfill and 2.0 for cohesive backfill." 7.4.4
 * permits a resisting-side soil force only where the wall has a key, and only as at-rest pressure under stated
 * conditions. This engine designs no key, so the sliding resistance is base friction alone.
 *
 * It used to add half of Rankine passive at the toe (pp * 0.5), which is the force the clause tells the check to leave
 * out. On this wall that credit was worth 3.375 kN/m against a base friction of 84.15 kN/m, so the factor of safety
 * read 1.427 where the code's own basis gives 1.372 - and any wall between those two numbers passed on the credit.
 */
class SbcSlidingPassiveExclusionTest {

    private fun input() = RetainingWallInput(
        wallHeight = 4.0, stemBaseThickness = 0.4, stemTopThickness = 0.25,
        baseWidth = 2.8, baseThickness = 0.5, toeLength = 0.8, heelLength = 1.6,
        soilDensity = 18.0, frictionAngle = 30.0, surchargeLoad = 10.0,
        waterTableDepth = 99.0, fcu = 30.0, fy = 400.0
    )

    @Test
    fun theSlidingFactorIsBaseFrictionAlone() {
        val r = SBCRetainingWall().designRetainingWall(input())
        // Base friction / active thrust, both from this input: mu = 0.5, totalPa = 61.333 kN/m, and totalW with the
        // stem weighed over H - tFooting: stem 0.5*(0.4+0.25)*3.5*25 = 28.4375, base 2.8*0.5*25 = 35.0, heel soil
        // 1.6*3.5*18 = 100.8, so W = 164.2375 and sliding = 0.5*164.2375/61.333 = 1.338893.
        // Pinned as a number, not recomputed from the engine's own fields.
        assertEquals("sliding FS without passive at the toe", 1.338893, r.slidingFS, 1e-6)
    }

    @Test
    fun theSlidingRowSaysWhatTheClauseSays() {
        val row = SBCRetainingWall().designRetainingWall(input()).safetyChecks.first { it.name == "Sliding FS" }
        assertTrue("the row must cite the clause it comes from: ${row.description}", row.description.contains("7.4.1"))
        assertTrue("the row must say passive is excluded: ${row.description}", row.description.contains("passive"))
    }

    @Test
    fun theCodeNoteCarriesTheClauseRatherThanSayingTheCodeHasNone() {
        val notes = SBCRetainingWall().designRetainingWall(input()).codeNotes
        assertTrue("the stability note must cite SBC 303 7.4", notes.any { it.contains("SBC 303 7.4") })
        assertTrue("and must not still say the code has no stability clause",
            notes.none { it.contains("no stability clause") })
    }
}
