package com.civileg.app.domain.calculations.pilegroup

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.SoilType
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PILE-NSF-5 hand checks: the dragload depth is entered on the page, never assumed, and an empty field is
 * not a depth of zero. All three engines share one depth and one effective-stress profile.
 *
 * Bored pile, D 600 mm (perimeter pi * 0.6 = 1.884956 m), clay cu 50 kPa, alpha 0.35 -> 17.5 kPa adhesion:
 *   depth 8.0 m entered  = 17.5 * 1.884956 * 8.0   = 263.894 kN
 *   depth 20.0 m entered = limited to the shaft above the tip, 15.0 - 1.5 = 13.5 m
 *                        = 17.5 * 1.884956 * 13.5  = 445.321 kN
 *   no depth entered     = no dragload, and the page says why in words instead of printing 0.0 kN
 *
 * Sand, bored (K_HC 0.7), gamma 18 kN/m3, settling depth 13.5 m entered, water table 20 m (below the layer):
 *   sigma' at mid-depth 6.75 m = 18 * 6.75 = 121.5 kPa, all of it above the water table
 *   unit friction 0.3 * 0.7 * 121.5 = 25.515 kPa -> 25.515 * 1.884956 * 13.5 = 649.278 kN
 *   With the water table at the pile head instead, sigma' = (18 - 9.81) * 6.75 = 55.283 kPa,
 *   unit friction 11.609 kPa and the dragload is 295.421 kN: the water table no longer sets the depth,
 *   it only shapes sigma', and the page says which case it used.
 */
class PileSettlingLayerStatesTest {
    private val engines = listOf(ECPPileFoundation(), SBCPileFoundation(), ACIPileFoundation())

    @Test
    fun enteredDepthIsUsedAndPrintedWithItsBasis() {
        for (e in engines) {
            val r = e.designPile(PileInput(settlingLayerDepth = 8.0))
            assertEquals(263.894, r.negativeSkinFriction, 0.01)
            assertTrue(r.warnings.any { it.contains("8.00 m from the pile head") })
        }
    }

    @Test
    fun enteredDepthIsLimitedToTheShaftAboveTheTipAndSaysSo() {
        for (e in engines) {
            val r = e.designPile(PileInput(settlingLayerDepth = 20.0))
            assertEquals(445.321, r.negativeSkinFriction, 0.01)
            assertTrue(r.warnings.any { it.contains("limited to the shaft above the tip") })
        }
    }

    @Test
    fun noDepthComputesNoDragloadAndSaysWhy() {
        for (e in engines) {
            val r = e.designPile(PileInput())
            assertEquals(0.0, r.negativeSkinFriction, 1e-9)
            assertTrue(r.warnings.any { it.contains("settling-layer depth") })
            assertTrue(r.codeNotes.none { it.contains("Negative skin friction") })
            assertFalse(r.isSafe)
        }
    }

    @Test
    fun emptyFieldIsNotADepthOfZero() {
        // 0.0 is the not-entered marker and must behave exactly like an empty field: no dragload, a prompt.
        for (e in engines) {
            val r = e.designPile(PileInput(settlingLayerDepth = 0.0))
            assertEquals(0.0, r.negativeSkinFriction, 1e-9)
            assertTrue(r.warnings.any { it.contains("settling-layer depth") })
        }
    }

    @Test
    fun sandUsesTotalStressAboveTheWaterTableAndSaysWhereTheWaterTableIs() {
        val input = PileInput(soilType = SoilType.SAND, settlingLayerDepth = 13.5, waterTableDepth = 20.0)
        for (e in engines) {
            val r = e.designPile(input)
            assertEquals(649.278, r.negativeSkinFriction, 0.01)
            assertTrue(r.warnings.any { it.contains("at or below the settling layer") })
        }
    }
}
