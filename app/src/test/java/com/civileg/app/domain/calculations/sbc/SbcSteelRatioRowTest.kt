// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.ColumnEndConditions
import com.civileg.app.domain.entities.ConnectedSlabType
import com.civileg.app.domain.entities.EndCondition
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 18.7.4.1: a column of a special moment frame carries at least 0.01Ag and not more than 0.06Ag.
 * 10.6.1.1: every other column at least 0.01Ag and not more than 0.08Ag. Both are clauses, not tables.
 *
 * The row that carries this has to be able to fail. A column at 0.07Ag of steel in a special moment frame is one the
 * advanced page passed before this row existed and fails after it, which is the case the first test pins.
 */
class SbcSteelRatioRowTest {

    private val engine = SBCAdvancedColumn()
    private val ag = 400.0 * 400.0

    @Test
    fun aSpecialMomentFrameColumnAtSevenPerCentFailsAgainstSix() {
        val check = engine.steelRatioCheck(agMm2 = ag, astProvidedMm2 = 0.07 * ag, isSeismicZone = true)
        assertFalse("0.07Ag is over the 0.06Ag of 18.7.4.1", check.isSafe)
        assertEquals(6.0, check.limitPercent, 1e-9)
        assertEquals(7.0, check.ratioPercent, 1e-9)
        assertTrue("the row names the clause it fails against: ${check.clause}", check.clause.contains("18.7.4.1"))
    }

    @Test
    fun theSameSevenPerCentPassesOutsideASpecialMomentFrame() {
        val check = engine.steelRatioCheck(agMm2 = ag, astProvidedMm2 = 0.07 * ag, isSeismicZone = false)
        assertTrue("0.07Ag is under the 0.08Ag of 10.6.1.1", check.isSafe)
        assertEquals(8.0, check.limitPercent, 1e-9)
        assertTrue("the row names the clause: ${check.clause}", check.clause.contains("10.6.1.1"))
    }

    @Test
    fun theLimitItselfPassesAndAFractionOverItFails() {
        assertTrue(engine.steelRatioCheck(ag, 0.06 * ag, true).isSafe)
        assertFalse(engine.steelRatioCheck(ag, 0.06 * ag + 1.0, true).isSafe)
        assertTrue(engine.steelRatioCheck(ag, 0.08 * ag, false).isSafe)
        assertFalse(engine.steelRatioCheck(ag, 0.08 * ag + 1.0, false).isSafe)
    }

    @Test
    fun aRealDesignCarriesTheRowInBothModes() {
        fun design(seismic: Boolean) = engine.designAdvancedColumn(
            ColumnType.Rectangular(width = 400.0, depth = 400.0),
            30.0, 400.0, 1500.0, 100.0, 0.0, 3.0,
            ColumnEndConditions(EndCondition.PINNED, EndCondition.FIXED),
            ConnectedSlabType.SOLID, false, null, LoadCombination.DEAD_LIVE,
            ColumnPlacement(ColumnPosition.INTERIOR), isSpiral = false, isSeismicZone = seismic
        ).longitudinalSteelCheck

        val seismic = design(true)
        val ordinary = design(false)
        assertNotNull("the seismic design carries the ratio row", seismic)
        assertNotNull("the ordinary design carries the ratio row", ordinary)
        assertEquals(6.0, seismic!!.limitPercent, 1e-9)
        assertEquals(8.0, ordinary!!.limitPercent, 1e-9)
    }
}
