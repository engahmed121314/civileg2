// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.pilegroup

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.SoilType
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import com.civileg.app.ui.compose.components.drawings.pileDrawingSummary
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
 *   no depth entered     = no dragload, a plain prompt in words, and the page stays out of SAFE
 *   0 entered            = no compressible layer above the shaft: dragload zero by decision, printed in
 *                          words as a decision, no prompt, and the axial check alone decides the verdict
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
            // The note list is the subject of the absence below and the warning above is a different list: every pile
            // page writes its code notes (ECPPileFoundation.kt:184, :196), so say the notes are there first.
            assertTrue("the pile must carry its code notes: ${r.codeNotes}", r.codeNotes.isNotEmpty())
            assertTrue(r.codeNotes.none { it.contains("Negative skin friction") })
            assertFalse(r.isSafe)
        }
    }

    @Test
    fun typedZeroIsADecisionAndIsSaidOutLoud() {
        // 0 is not a missing answer: it says there is no compressible layer above the shaft. No prompt, and
        // the zero is printed as a decision so a sheet cannot be read as having forgotten the dragload.
        for (e in engines) {
            val r = e.designPile(PileInput(settlingLayerDepth = 0.0))
            assertEquals(0.0, r.negativeSkinFriction, 1e-9)
            assertTrue(r.warnings.any { it.contains("no compressible layer above the shaft") })
            assertTrue(r.warnings.none { it.contains("Enter the settling-layer depth") })
            assertTrue(pileDrawingSummary(r).codeNotes.any { it.contains("no compressible layer above the shaft") })
        }
    }

    @Test
    fun noSettlingLayerCanReachSafe() {
        // Same complete input as the verdict gate, with 0 entered: nothing above the shaft settles, so the
        // dragload is zero by decision and the verdict is the axial check alone.
        for (e in engines) {
            val r = e.designPile(
                PileInput(
                    axialLoad = 600.0, spacing = 3.5, pileDiameter = 1200.0, embedmentDepth = 15.0,
                    settlingLayerDepth = 0.0, soilModulusEsMpa = 20.0, allowableSettlementMm = 25.0
                )
            )
            assertEquals(0.0, r.negativeSkinFriction, 1e-9)
            assertTrue(r.isSafe)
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
