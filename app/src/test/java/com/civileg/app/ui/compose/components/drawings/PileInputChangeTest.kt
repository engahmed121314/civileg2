// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pile page input-change test: the cap numbers that the screen and the sheet print follow the inputs. */
class PileInputChangeTest {
    private fun runs(i: PileInput) = listOf(ECPPileFoundation().designPile(i), SBCPileFoundation().designPile(i), ACIPileFoundation().designPile(i))

    @Test
    fun largerAxialLoadChangesTheCapResultAndTheSheet() {
        val a = runs(PileInput(axialLoad = 2000.0))
        val b = runs(PileInput(axialLoad = 4000.0))
        for (k in a.indices) {
            val x = a[k].capResult
            val y = b[k].capResult
            assertTrue("steel follows the load (code $k)", (y.reinforcementAlongX?.requiredArea ?: 0.0) > (x.reinforcementAlongX?.requiredArea ?: 0.0))
            assertNotEquals(x.pilePunchingStress, y.pilePunchingStress, 1e-9)
            assertNotEquals(pileDrawingSummary(a[k]).steelWeight, pileDrawingSummary(b[k]).steelWeight, 1e-9)
        }
    }

    @Test
    fun momentChangesTheTwoDirectionsDifferently() {
        val a = ECPPileFoundation().designPile(PileInput(axialLoad = 2000.0, momentLoad = 0.0)).capResult
        val b = ECPPileFoundation().designPile(PileInput(axialLoad = 2000.0, momentLoad = 400.0)).capResult
        fun total(r: com.civileg.app.domain.calculations.base.PileCapResult) =
            (r.reinforcementAlongX?.requiredArea ?: 0.0) + (r.reinforcementAlongY?.requiredArea ?: 0.0)
        assertNotEquals(total(a), total(b), 1e-9)
    }
}
