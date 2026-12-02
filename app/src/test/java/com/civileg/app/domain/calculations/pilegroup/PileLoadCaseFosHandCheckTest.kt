package com.civileg.app.domain.calculations.pilegroup

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.PileLoadCase
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * PILE-FOS-1: the design reference, Deep Foundations (2016) printed: Qall = Qult / FOS with FOS 3.0 for D+L,
 * 2.5 for secondary loads such as wind, 2.0 for seismic. Default page (clay bored): Qult = 494.801 + 63.617 = 558.418 kN
 *   NORMAL  : 558.418 / 3.0 = 186.139 kN (the user's safetyFactor input is used)
 *   WIND    : 558.418 / 2.5 = 223.367 kN
 *   SEISMIC : 558.418 / 2.0 = 279.209 kN
 */
class PileLoadCaseFosHandCheckTest {
    private val engines = listOf(ECPPileFoundation(), SBCPileFoundation(), ACIPileFoundation())

    @Test fun capacityFollowsTheLoadCase() {
        for (e in engines) {
            assertEquals(186.139, e.calculatePileCapacity(PileInput()).allowableCapacity, 1e-2)
            assertEquals(223.367, e.calculatePileCapacity(PileInput(loadCase = PileLoadCase.WIND)).allowableCapacity, 1e-2)
            assertEquals(279.209, e.calculatePileCapacity(PileInput(loadCase = PileLoadCase.SEISMIC)).allowableCapacity, 1e-2)
        }
    }

    @Test fun normalCaseKeepsTheUsersFactor() {
        assertEquals(3.5, PileInput(safetyFactor = 3.5).effectiveSafetyFactor, 1e-12)
        assertEquals(2.5, PileInput(safetyFactor = 3.5, loadCase = PileLoadCase.WIND).effectiveSafetyFactor, 1e-12)
        assertEquals(2.0, PileInput(loadCase = PileLoadCase.SEISMIC).effectiveSafetyFactor, 1e-12)
    }
}
