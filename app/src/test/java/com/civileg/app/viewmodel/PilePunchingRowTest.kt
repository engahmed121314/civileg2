// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import com.civileg.app.domain.PileDesignResult
import com.civileg.app.domain.PileReinforcementResult
import com.civileg.app.domain.calculations.base.PileCapResult
import com.civileg.app.domain.calculations.base.PileCapacityResult
import com.civileg.app.domain.calculations.base.PileGroupResult
import com.civileg.app.domain.calculations.base.PileSettlementResult
import com.civileg.app.domain.calculations.base.RebarDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pile punching row, read off the same list exportToPdf hands to the reporter.
 *
 * The result is built by hand: pileSafetyChecks is pure, so no ViewModel, Context or database is involved. Spacing 2400 on a
 * 600 mm pile is above 3D, so the cap rows are in the list, and the cap's own punching and beam shear pass, which leaves the
 * pile punching as the only row that can move between these cases.
 */
class PilePunchingRowTest {

    private fun result(pilePunchCapacity: Double, pilePunchOk: Boolean) = PileDesignResult(
        pileType = "BORED",
        soilType = "SAND",
        pileDiameterMm = 600.0,
        pileLengthM = 12.0,
        numberOfPiles = 4,
        fcu = 30.0,
        fy = 400.0,
        capacityResult = PileCapacityResult(
            ultimateCapacity = 3000.0, allowableCapacity = 1500.0,
            shaftResistance = 1800.0, endBearingResistance = 1200.0,
            fs = 2.0, utilizationRatio = 0.8
        ),
        groupResult = PileGroupResult(
            efficiencyFactor = 0.85, groupCapacity = 5100.0, individualCapacity = 1500.0,
            spacing = 2400.0, numberOfPiles = 4, pattern = "2x2"
        ),
        settlementResult = PileSettlementResult(
            immediateSettlement = 5.0, consolidationSettlement = 3.0,
            totalSettlement = 8.0, allowableSettlement = 25.0, isOk = true
        ),
        capResult = PileCapResult(
            capWidth = 2400.0, capLength = 2400.0, capThickness = 800.0,
            punchingShearOk = true, punchingShearStress = 1.2, punchingShearCapacity = 2.0,
            beamShearOk = true, beamShearStress = 0.8, beamShearCapacity = 1.5,
            flexuralReinforcement = RebarDetail(
                bars = 12, diameter = 16, spacing = 150,
                area = 2412.0, requiredArea = 2000.0, ratio = 0.83
            ),
            punchingReinforcement = null,
            concreteVolume = 4.6, steelWeight = 380.0,
            pilePunchingOk = pilePunchOk,
            pilePunchingStress = 0.71,
            pilePunchingCapacity = pilePunchCapacity
        ),
        lateralCapacity = 200.0,
        lateralUtilizationRatio = 0.4,
        negativeSkinFriction = 0.0,
        pileReinforcement = PileReinforcementResult(
            longitudinalBars = 8, longitudinalDiameter = 20,
            longitudinalArea = 2513.0, requiredLongitudinalArea = 2000.0,
            tiesDiameter = 8, tiesSpacing = 200, isSafe = true, ratio = 0.01
        ),
        isSafe = false,
        utilizationRatio = 1.0
    )

    @Test
    fun `pile punching that ran and failed has a row that fails`() {
        val rows = pileSafetyChecks(result(pilePunchCapacity = 1.29, pilePunchOk = false))
        val row = rows.firstOrNull { it.name == "Pile Punching Shear" }
        assertTrue("the pile punching check ran, so its row must be in the list", row != null)
        assertFalse("the row carries the failing check", row!!.passed)
        assertEquals(0.71, row.calculated, 1e-9)
        assertEquals(1.29, row.limit, 1e-9)
        assertEquals("MPa", row.unit)
    }

    @Test
    fun `pile punching that ran and passed keeps its row`() {
        val rows = pileSafetyChecks(result(pilePunchCapacity = 1.29, pilePunchOk = true))
        val row = rows.firstOrNull { it.name == "Pile Punching Shear" }
        assertTrue("a passing check is still a row the page accounts for", row != null)
        assertTrue(row!!.passed)
    }

    @Test
    fun `no pile in compression leaves no pile punching row`() {
        val rows = pileSafetyChecks(result(pilePunchCapacity = 0.0, pilePunchOk = false))
        // A none {} over an empty list is true: the list has to carry the rows the mapper always writes - the axial
        // capacity row is added unconditionally (PileFoundationViewModel.kt:348) - before the absence is read.
        assertTrue(
            "the list carries the rows the mapper emitted: ${rows.map { it.name }}",
            rows.any { it.name.startsWith("Axial capacity per pile") }
        )
        assertTrue(
            "capacity 0 means the check never ran, so there is nothing to draw",
            rows.none { it.name == "Pile Punching Shear" }
        )
    }
}
