// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.ecp.ECPAdvancedBeam
import com.civileg.app.domain.calculations.sbc.SBCAdvancedBeam
import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The advanced beam engines design ordinary beams only, so a deep beam is refused by name instead of being designed
 * as an ordinary one. Each code classifies on its own measure: SBC 304-CR-18 9.9.1.1(a) on the clear span against
 * four times the overall depth (ln/h), ECP 203 6-3-2-1 Eq [6-28] on the effective span against four times the
 * effective depth (L/d). Because h > d the two disagree over a band of spans, and that band is part of the verdict.
 */
class BeamDeepClassificationTest {

    private fun ecpDesign(spanM: Double, depthMm: Double) = ECPAdvancedBeam().designBeam(
        BeamType.SimplySupported(spanM), BeamSectionType.RECTANGULAR, 30.0, 400.0, 20.0, 15.0,
        250.0, depthMm, null, LoadCombination.DEAD_LIVE
    )

    private fun sbcDesign(spanM: Double, depthMm: Double) = SBCAdvancedBeam().designBeam(
        BeamType.SimplySupported(spanM), BeamSectionType.RECTANGULAR, 30.0, 400.0, 20.0, 15.0,
        250.0, depthMm, null, LoadCombination.DEAD_LIVE, false
    )

    private fun refusalOf(design: () -> Any): String {
        try {
            design()
        } catch (e: IllegalArgumentException) {
            return e.message ?: ""
        }
        fail("a deep beam was designed instead of refused")
        return ""
    }

    @Test
    fun theEcpEngineRefusesADeepBeamAndNamesTheModuleThatDesignsIt() {
        // 2.0 m span over d = 800 - 50 = 750 mm, so L/d = 2.67, at or below 4.0.
        val msg = refusalOf { ecpDesign(2.0, 800.0) }
        assertTrue(msg, msg.contains("2.67"))
        assertTrue(msg, msg.contains("4.0"))
        assertTrue(msg, msg.contains("6-3-2-1"))
        assertTrue(msg, msg.contains("Deep Beam module"))
        assertTrue("the refusal is in both languages", msg.contains("كمرة عميقة"))
    }

    @Test
    fun theSbcEngineRefusesADeepBeamOnTheOverallDepthAndNamesTheModuleThatDesignsIt() {
        // 2.0 m span over h = 800 mm, so ln/h = 2.50 against 4h = 3200 mm. The measure is the overall depth, not the
        // effective depth 738 mm this section also has: SBC 304-CR-18 9.9.1.1(a) compares the clear span to 4h.
        val msg = refusalOf { sbcDesign(2.0, 800.0) }
        assertTrue(msg, msg.contains("2.50"))
        assertTrue(msg, msg.contains("4h = 3200"))
        assertTrue(msg, msg.contains("9.9.1.1(a)"))
        assertTrue(msg, msg.contains("Deep Beam module"))
        assertTrue("the refusal is in both languages", msg.contains("كمرة عميقة"))
    }

    @Test
    fun anOrdinaryBeamStillDesignsOnBothCodes() {
        assertTrue(ecpDesign(6.0, 600.0).flexureResult.astRequired > 0.0)
        assertTrue(sbcDesign(6.0, 600.0).flexureResult.astRequired > 0.0)
    }

    @Test
    fun theClassificationTakesTheShortestSpanOfAContinuousBeam() {
        val continuous = BeamType.Continuous(listOf(6.0, 2.0, 5.0), emptyList())
        assertEquals(2000.0, BeamDeepClassification.spanMm(continuous), 1e-9)
        assertEquals(2.0, BeamDeepClassification.ratio(2000.0, 1000.0), 1e-9)
    }
}
