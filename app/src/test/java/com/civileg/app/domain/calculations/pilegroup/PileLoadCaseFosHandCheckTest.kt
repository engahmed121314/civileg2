package com.civileg.app.domain.calculations.pilegroup

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.PileLoadCase
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * PILE-FOS-1: the design reference printed: Qall = Qult / FOS with FOS 3.0 for D+L,
 * 2.5 for secondary loads such as wind, 2.0 for seismic. Default page (clay bored): Qult = 494.801 + 127.235 = 622.035 kN
 * (PILE-02 dropped the unsourced end-bearing embedment factor min(1.5/5D, 1) = 0.5; Qb was 63.617, Qult 558.418)
 *   NORMAL  : 622.035 / 3.0 = 207.345 kN (the user's safetyFactor input is used)
 *   WIND    : 622.035 / 2.5 = 248.814 kN
 *   SEISMIC : 622.035 / 2.0 = 311.018 kN
 */
class PileLoadCaseFosHandCheckTest {
    private val engines = listOf(ECPPileFoundation(), SBCPileFoundation(), ACIPileFoundation())

    @Test fun capacityFollowsTheLoadCase() {
        for (e in engines) {
            assertEquals(207.345, e.calculatePileCapacity(PileInput(
                maxAggregateMm = 20.0
            )).allowableCapacity, 1e-2)
            assertEquals(248.814, e.calculatePileCapacity(PileInput(loadCase = PileLoadCase.WIND,
                maxAggregateMm = 20.0
            )).allowableCapacity, 1e-2)
            assertEquals(311.018, e.calculatePileCapacity(PileInput(loadCase = PileLoadCase.SEISMIC,
                maxAggregateMm = 20.0
            )).allowableCapacity, 1e-2)
        }
    }

    @Test fun normalCaseKeepsTheUsersFactor() {
        assertEquals(3.5, PileInput(safetyFactor = 3.5,
            maxAggregateMm = 20.0
        ).effectiveSafetyFactor, 1e-12)
        assertEquals(2.5, PileInput(safetyFactor = 3.5, loadCase = PileLoadCase.WIND,
            maxAggregateMm = 20.0
        ).effectiveSafetyFactor, 1e-12)
        assertEquals(2.0, PileInput(loadCase = PileLoadCase.SEISMIC,
            maxAggregateMm = 20.0
        ).effectiveSafetyFactor, 1e-12)
    }
}
