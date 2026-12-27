// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.sbc.SBCFooting
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBCFooting takes d = h - cover - half a bar, and the bar is not known until the steel is designed further down the
 * function. The engine used to take half a Dia 20 bar for every footing and print a note afterwards saying which side
 * of the truth the checks had fallen on. It now runs the d-dependent part twice - the second time on half the bar the
 * first pass picked - and reports that pass, the same cut as the ACI isolated footing. The page still has to say what
 * happened: which bar each pass picked, and that the reported d is the bar placed.
 */
class SbcFootingEffectiveDepthAssumptionTest {

    private fun notes(): String = SBCFooting().designIsolatedFooting(
        fcu = 30.0, fy = 420.0, columnWidth = 400.0, columnDepth = 400.0, axialLoad = 400.0,
        momentX = 0.0, momentY = 0.0, soilBearingCapacity = 300.0, footingDepth = 800.0,
        loadCombination = LoadCombination.DEAD_LIVE, serviceAxialLoad = 400.0 / 1.4
    ).codeNotes.joinToString(" | ")

    @Test
    fun `both passes and the bar each one picked are on the page`() {
        val n = notes()
        assertTrue("the first pass and its bar are named: $n", n.contains("Pass 1 assumed a"))
        assertTrue("the second pass and its bar are named: $n", n.contains("pass 2 took that bar's half"))
        assertTrue("the reported d is stated: $n", n.contains("d = "))
        assertTrue(
            "and the page says which pass is reported",
            n.contains("the two passes agree") || n.contains("The second pass is reported")
        )
    }
}
