// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ECP 203-2025 4-2-1-2-ح item 1 is one rule and this engine has three paths that apply it. Before this test the
 * singly reinforced path gave the clause's relief - Eq 4-9 as a threshold, the minimum 1.3 x the CALCULATED steel,
 * capped by Eq 4-9 - while the two paths inside the doubly reinforced engine took Eq 4-9 as the minimum itself, one
 * function apart. The same section therefore got a different minimum depending on which path the moment took, and
 * two beams on one sheet could disagree with each other.
 */
class EcpBeamMinSteelOneRuleTest {

    private val b = 250.0
    private val h = 610.0
    private val d = 550.0   // doublyAt reads d = h - 60 - dShift, so dShift = 0 gives this

    /**
     * fcu 40, fy 350: Eq 4-9 = 0.225 sqrt(40)/350 = 0.0040658 on b x d = 559.05 mm2; the percentage floor at fcu 40 is
     * 0.18% of Ac = b x h = 274.50 mm2. A calculated 283 mm2 sits between them, so the relief is what governs and it
     * is 1.3 x 283 = 367.9, not the 559.05 the Eq 4-9 value would give.
     */
    @Test
    fun `the relief is 1_3 times the calculated steel, capped by Eq 4-9`() {
        assertEquals(367.9, ECPBeam.minimumSteel(283.0, b, d, h, 40.0, 350.0), 1e-9)
    }

    /** 1.3 x 500 = 650 would pass the Eq 4-9 value, and the clause caps the relief at it: 559.05, not 650. */
    @Test
    fun `the relief may not exceed the Eq 4-9 value`() {
        // The expected value is the clause expression, not a decimal transcribed from it: 0.225 sqrt(40)/350 on b x d.
        assertEquals(0.225 * Math.sqrt(40.0) / 350.0 * b * d, ECPBeam.minimumSteel(500.0, b, d, h, 40.0, 350.0), 1e-9)
    }

    /** Calculated steel above the threshold: the threshold does not bite, and only the floor on Ac is left. */
    @Test
    fun `above the threshold only the percentage floor applies`() {
        assertEquals(274.5, ECPBeam.minimumSteel(600.0, b, d, h, 40.0, 350.0), 1e-9)
    }

    /**
     * The assertion that would have caught the divergence: one section, one moment, both paths. fcu 25, fy 420 gives a
     * floor of 0.15% x 250 x 610 = 228.75 mm2 against an Eq 4-9 value of 368.3 mm2, and a 20 kN.m moment gives a
     * calculated steel whose 1.3 x is below the floor, so the floor governs in both paths and the two must agree
     * exactly. Before the shared rule the doubly path returned 368.3 here.
     */
    @Test
    fun `the singly and the doubly reinforced paths give the same minimum for the same section`() {
        val singly = ECPBeam().calculateFlexureReinforcement(
            fcu = 25.0,
            fy = 420.0,
            width = b,
            effectiveDepth = d,
            totalDepth = h,
            designMoment = 20.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        val doubly = ECPBeam().calculateDoublyReinforcedBeam(
            designMoment = 20.0,
            width = b,
            depth = h,
            fcu = 25.0,
            fy = 420.0
        )
        assertEquals(228.75, singly.astRequired, 1e-6)
        assertEquals(228.75, doubly.tensionSteelArea, 1e-6)
        assertEquals(singly.astRequired, doubly.tensionSteelArea, 1e-6)
    }
}
