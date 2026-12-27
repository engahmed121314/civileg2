package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIFooting
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACIFooting takes d = h - cover - 10 mm, and the 10 mm is half a Dia 20 bar chosen before the bar is selected (the
 * main bar comes out of the moments, from 12 to 25 mm). A footing has no ties, so that shape is right; the assumption
 * is the 10 mm, and it decides the one-way and punching capacities. The page has to say which bar it assumed, which
 * bar the design chose, and which side of the truth the checks therefore fall on - the same rule as a null input:
 * named on the page, never silent.
 */
class FootingEffectiveDepthAssumptionTest {

    private fun notes(): String = ACIFooting().designIsolatedFooting(
        fcu = 30.0, fy = 420.0, columnWidth = 400.0, columnDepth = 400.0, axialLoad = 400.0,
        momentX = 0.0, momentY = 0.0, soilBearingCapacity = 300.0, footingDepth = 800.0,
        loadCombination = LoadCombination.DEAD_LIVE, serviceAxialLoad = 400.0 / 1.4
    ).codeNotes.joinToString(" | ")

    @Test
    fun `the assumed half-bar and the selected bar are both on the page`() {
        val n = notes()
        assertTrue("the assumption is named: $n", n.contains("assumes a Dia 20 bar"))
        assertTrue("and the true depth with the selected bar is printed", n.contains("the true d is"))
        assertTrue(
            "and which side the checks fall on",
            n.contains("conservative") || n.contains("unsafe side")
        )
    }
}
