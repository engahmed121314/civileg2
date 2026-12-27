// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand check of ECPCombinedFooting statics.
 * P1=1500, P2=1800 kN (ultimate), cols 400x500, c-c 4.0 m, SBC=200 kPa net, t=500, fcu=25, fy=360.
 *   service=2200, netSBC=187.5, Areq=12.907 -> L=5.70, B=2.30, A=13.11, q=251.72 kPa
 *   col1X=0.6682, d=415, cantRight=0.7818 -> muPos=176.9 kN.m; muNeg=940.3 kN.m; muTrans=113.6 kN.m/m
 *   min steel Eq 4-9 (printed 4-100): mu_min = max(0.225*sqrt(25)/360, 1.1/360, 0.0015) = 0.003125
 *   As,bottom = max(1390, 0.003125*2300*415) = 2984 mm2 = 29.83 cm2
 *   As,top = 8240 mm2 = 82.40 cm2 ; As,trans = 1296.9 mm2/m = 12.97 cm2/m
 *   one-way Vu at d/2 from col2 inner face (ECP 203-2025 Fig 6-3-26): x = 4.4182 - 0.2075 = 4.2107, V = 578.94*4.2107 - 1500 = 937.7 kN (inner col1 side 848.3); at d it was 817.6. Vc = 0.16*sqrt(25/1.5)*2300*415/1000 = 623.5 kN (fails, warned)
 *   transverse bars = total 1296.9*5.7 = 7392 mm2 spread along the length -> 49 Phi14 (was 12 Phi16 before the fix)
 *   steel weight = 648 kg (was 468 t: mm-vs-m slip, x1000)
 *   spacing across the width = (2300 - 2*75) / (20 - 1) = 2150/19 = 113.2 mm centre to centre (the layout number, not 1000/20 = 50)
 */
class ECPCombinedFootingHandCheckTest {
    private val r = ECPCombinedFooting().apply { coverMm = 75.0 }.design(
        1500.0, 1800.0, 400.0, 500.0, 400.0, 500.0, 4000.0, 200.0, 500.0, 25.0, 360.0,
        // The service loads the engine used to recover by dividing by 1.5 - passed explicitly now, so every number in
        // this hand check is unchanged and the divide is gone.
        p1Service = 1500.0 / 1.5, p2Service = 1800.0 / 1.5
    )

    @Test fun geometryAndPressure() {
        assertEquals(5.70, r.footingLength, 0.01)
        assertEquals(2.30, r.footingWidth, 0.01)
        assertEquals(251.72, r.qMax, 0.05)
        assertEquals(415.0, r.effectiveDepth, 0.01)
    }

    @Test fun reinforcementAreas() {
        assertEquals(29.83, r.longBottomAs, 0.05)
        assertEquals(82.40, r.longTopAs, 0.05)
        assertEquals(12.97, r.transBottomAs, 0.02)
    }

    @Test fun barCountsSpreadInTheRightDirection() {
        // Longitudinal bars across the 2.3 m width: 20 Phi14 = 3079 mm2 >= 2984
        assertTrue(r.longBottomBars.startsWith("20"))
        // The spacing that count implies, at the 75 mm cover the engine assumes:
        //   (2300 - 2*75) / (20 - 1) = 2150 / 19 = 113.2 mm centre to centre.
        // This is the layout number across the width. It is not 1000/count: 1000/20 = 50 is a per-metre count and
        // would read as a spacing while being wrong by more than half. Asserted so the page's substituted 150 cannot
        // come back without a test failing.
        assertEquals(113.2, r.longBottomBarSpacing, 0.1)
        // Transverse total 7392 mm2 along the 5.7 m length: 49 Phi14 = 7543 mm2
        assertTrue(r.transBottomBars.startsWith("49"))
    }

    @Test fun oneWayShearIsHonestAboutFailing() {
        assertEquals(937.7, r.oneWayShearVu, 1.0)
        assertEquals(623.48, r.oneWayShearVc, 1.0)
        assertFalse(r.oneWayShearSafe)
        assertFalse(r.isSafe)
    }

    // Punching perimeter, ECP 203-2025 4-2-2-2 (d/2 from the faces): both columns are interior here (margins 418, 782 and 950 mm exceed d/2 = 207.5),
    // so bo = 2(c1 + c2) + 4d = 2*(400+500) + 4*415 = 3460 mm, and the result carries it to the screen/PDF/DXF consumers.
    @Test
    fun `theEnteredServiceLoadsAreUsedAndNotTheDividedFactoredLoad`() {
        val footing = com.civileg.app.domain.calculations.ecp.ECPFooting().also { it.coverMm = 75.0 }
        // Pu1 = 1500 and Pu2 = 1800. The divide recovered 1000 and 1200, a service sum of 2200.
        val divided = footing.designCombinedFooting(
            25.0, 360.0, 1500.0, 1800.0, 4000.0, 200.0, 500.0,
            com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE, 400.0, 500.0, 400.0, 500.0,
            1500.0 / 1.5, 1800.0 / 1.5
        )
        // The same factored loads with the service loads a dead-heavy pair really carries: 2600 and 400 is a service
        // sum of 3000, not the 2200 the divide assumed. If the engine still divided, these two would be identical.
        val entered = footing.designCombinedFooting(
            25.0, 360.0, 1500.0, 1800.0, 4000.0, 200.0, 500.0,
            com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE, 400.0, 500.0, 400.0, 500.0,
            2600.0, 400.0
        )
        assertTrue(
            "a larger entered service load must give a larger footing, not the same one the divide produced",
            entered.requiredLength > divided.requiredLength + 1.0
        )
    }

    @Test
    fun `aSavedCombinedFootingWithoutServiceLoadsIsRefusedInTheRecordsOwnTerms`() {
        // A record saved before the page asked for the service load carries null, not zero, and the refusal says so:
        // nothing is wrong with the saved design and nothing was forgotten, the page simply did not ask at the time.
        val e = runCatching {
            com.civileg.app.domain.calculations.ecp.ECPFooting().also { it.coverMm = 75.0 }.designCombinedFooting(
                25.0, 360.0, 1500.0, 1800.0, 4000.0, 200.0, 500.0,
                com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE, 400.0, 500.0, 400.0, 500.0
            )
        }.exceptionOrNull()
        assertTrue("a combined footing with no service load must be refused", e is IllegalArgumentException)
        val message = e!!.message ?: ""
        assertTrue(
            "the refusal must say the design was saved before the page asked for the field: $message",
            message.contains("saved before the page asked")
        )
        assertTrue(
            "the refusal must say nothing is wrong with the saved design: $message",
            message.contains("Nothing is wrong with the saved design")
        )
        assertTrue("the refusal must say what to enter: $message", message.contains("service load under each column"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `aCombinedFootingWithoutServiceLoadsIsRefused`() {
        // No service load, no design: the page asks for it and the engine refuses rather than recovering it.
        com.civileg.app.domain.calculations.ecp.ECPFooting().also { it.coverMm = 75.0 }.designCombinedFooting(
            25.0, 360.0, 1500.0, 1800.0, 4000.0, 200.0, 500.0,
            com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE, 400.0, 500.0, 400.0, 500.0
        )
    }

    @Test fun punchingPerimeterIsCarried() {
        assertEquals(3460.0, r.punchingCol1Perimeter, 1e-6)
        assertEquals(3460.0, r.punchingCol2Perimeter, 1e-6)
        val full = com.civileg.app.domain.calculations.ecp.ECPFooting().also { it.coverMm = 75.0 }.designCombinedFooting(
            25.0, 360.0, 1500.0, 1800.0, 4000.0, 200.0, 500.0,
            com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE, 400.0, 500.0, 400.0, 500.0
        , (1500.0) / 1.5, (1800.0) / 1.5)
        // Facade path: the interface load is factored (ultimate), so 1500/1800 reaches the engine unchanged and the facade result must be the
        // engine result above. d depends only on the thickness, so bo is 3460 mm.
        assertEquals(3460.0, full.punchingShearCheck.criticalPerimeter, 1e-6)
    }

    @Test fun steelWeightInKg() {
        // One bar length for weight, sheet and BBS: the bar as placed, L - 2 cover and B - 2 cover, straight (no 9d hooks; the design reference draws no hook on these bars).
        // Bottom 20 Phi14 x 5.55 m + transverse 49 Phi14 x 2.15 m = 3078.8e-6*5.55*7850 + 7543.0e-6*2.15*7850 = 134.1 + 127.3 = 261.4 kg
        // (before: 5.70 m and 2.30 m full size, 274.0 kg).
        // Top mat 22 Phi22 (8362.9 mm2, selectFootingBars for As 8240) cover to cover + one 12 phi hook (CombinedTopBar):
        // L = 5700 - 2*75 = 5550 mm, hook 12*22 = 264 mm, 22 x 5.814 m = 127.9 m x 380.13e-6 x 7850 = 381.7 kg. Total 261.4 + 381.7 = 643.1 kg.
        assertEquals(5550.0, r.topBarLength, 1e-6)
        assertEquals(264.0, r.topBarHookLength, 1e-6)
        assertTrue(r.topLengthSource.contains("the design reference"))
        assertEquals(643.1, r.steelWeight, 1.0)
    }

    @Test fun rigidFootingConditionIsGatedNotHidden() {
        // ECP 203-2025 6-7-3-2: linear pressure needs Kr >= 0.5 or spacing < 1.75/beta, both need the soil modulus (not an input).
        assertEquals(listOf(ECPCombinedFooting.RIGIDITY_NOT_ASSESSED), r.assessmentIncomplete)
        // The gate never turns a computed failure into pending: the one-way shear failure above still gives isSafe = false.
        assertFalse(r.isSafe)
    }
}
