package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PILE_CAPACITY_NOT_ASSESSED_NOTE
import com.civileg.app.domain.PileInput
import com.civileg.app.domain.PileType
import com.civileg.app.domain.SoilType
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import com.civileg.app.ui.compose.components.drawings.pileDrawingSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PILE-NA-1: rock and mixed soil capacity has no sourced method, so the axial check is NOT ASSESSED:
 * informational number, never a pass, left out of the utilisation, flagged on the result and on the sheet.
 * Clay and sand keep the design reference axial check.
 *
 * Hand check of the input below (rock, cu = 100 kPa as rock strength, bored D 0.6 m, L 15 m, embedment 1.5 m, FS 3):
 *   Qs = 0.2 * 100 * pi * 0.6 * 1.5 = 56.549 kN, Qb = 100 * 5 * 0.282743 = 141.372 kN, Qa = 197.921 / 3 = 65.974 kN
 *   demand per pile = 4000 / 4 = 1000 kN -> axial ratio about 15 or more, which must NOT drive the verdict.
 */
class PileCapacityNotAssessedTest {
    private val rock = PileInput(
        pileType = PileType.BORED, pileDiameter = 600.0, pileLength = 15.0, numberOfPiles = 4,
        axialLoad = 4000.0, soilType = SoilType.ROCK, cu = 100.0, embedmentDepth = 1.5, safetyFactor = 3.0
    )

    private fun check(r: com.civileg.app.domain.PileDesignResult, compareUtil: Boolean = true) {
        assertTrue(r.capacityNotAssessed)
        assertFalse("never code accepted", r.codeAcceptanceComplete)
        assertTrue(r.warnings.contains(PILE_CAPACITY_NOT_ASSESSED_NOTE))
        val axialRatio = (r.axialLoad / r.numberOfPiles + r.negativeSkinFriction) /
            (r.capacityResult.allowableCapacity * r.groupResult.efficiencyFactor)
        if (compareUtil) {
            assertTrue("axial ratio $axialRatio is large", axialRatio > 5.0)
            assertTrue("utilisation ${r.utilizationRatio} excludes the unassessed axial ratio", r.utilizationRatio < axialRatio)
        }
        // Nov 29 rule: no NOT ASSESSED row, only the plain note in the warnings
        assertTrue(pileDrawingSummary(r).safetyChecks.none { it.name.startsWith("Pile axial") })
        assertEquals(0, pileDrawingSummary(r).notAssessedCheckCount)
    }

    @Test fun ecpRock() = check(ECPPileFoundation().designPile(rock))
    @Test fun sbcRock() = check(SBCPileFoundation().designPile(rock))
    @Test fun aciRock() = check(ACIPileFoundation().designPile(rock))
    @Test fun mixedIsAlsoNotAssessed() = check(ECPPileFoundation().designPile(rock.copy(soilType = SoilType.MIXED)), compareUtil = false)

    @Test
    fun clayStaysAssessed() {
        val r = ECPPileFoundation().designPile(PileInput())
        assertFalse(r.capacityNotAssessed)
        assertFalse(r.warnings.contains(PILE_CAPACITY_NOT_ASSESSED_NOTE))
        assertTrue(pileDrawingSummary(r).safetyChecks.any { it.name.startsWith("Pile axial") })
        assertEquals(7, pileDrawingSummary(r).safetyChecks.size)
    }
}
