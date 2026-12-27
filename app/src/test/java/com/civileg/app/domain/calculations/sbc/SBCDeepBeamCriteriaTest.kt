// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 9.9.1.1, read off the printed clause: "Deep beams are members that are loaded on one face and
 * supported on the opposite face such that strut-like compression elements can develop between the loads and
 * supports and that satisfy (a) or (b): (a) Clear span does not exceed four times the overall member depth h
 * (b) Concentrated loads exist within a distance 2h from the face of the support".
 *
 * So the limit is on the overall depth h, not the effective depth d, and "does not exceed" puts 4.0 itself on the
 * deep side. Every number here is worked by hand from that sentence.
 */
class SBCDeepBeamCriteriaTest {

    private val engine = SBCAdvancedBeam()

    /** 1500 mm clear span against 4 x 900 = 3600 mm. */
    @Test
    fun aShortSpanIsDeep() {
        val r = engine.checkDeepBeamCriteria(1.5, 900.0, 828.0)
        assertTrue(r.first)
        assertTrue(r.second.any { it.contains("9.9.1.1(a)") })
    }

    /** Equality is deep: 2000 mm clear span against 4 x 500 = 2000 mm. */
    @Test
    fun equalityIsDeep() {
        assertTrue(engine.checkDeepBeamCriteria(2.0, 500.0, 450.0).first)
    }

    /** One millimetre over the limit is an ordinary beam. */
    @Test
    fun oneMillimetreOverIsOrdinary() {
        assertFalse(engine.checkDeepBeamCriteria(2.001, 500.0, 450.0).first)
    }

    /**
     * The measure the patch changes. 2300 mm clear span on h = 600 is deep, 2300 <= 4 x 600 = 2400, and the same
     * beam was ordinary while the ratio was taken on the effective depth: 2300 / 538 = 4.28 > 4.
     */
    @Test
    fun theOverallDepthIsTheMeasureNotTheEffectiveDepth() {
        val r = engine.checkDeepBeamCriteria(2.3, 600.0, 538.0)
        assertTrue(r.first)
        assertTrue(r.second.any { it.contains("Clear span Ln = 2300mm") })
        assertTrue(r.second.any { it.contains("4h = 2400mm") })
    }

    /** Limb (b) cannot be assessed on a page that takes uniform loads only, and says so rather than passing. */
    @Test
    fun limbBIsNamedAsNotRun() {
        val notes = engine.checkDeepBeamCriteria(1.5, 900.0, 828.0).second
        assertTrue(notes.any { it.contains("9.9.1.1(b)") && it.contains("not run") })
    }

    /** The strut-and-tie route is Chapter 23 by 9.9.1.3. Nothing here cites 18.10, which is special walls. */
    @Test
    fun strutAndTieCitesChapter23AndNot18_10() {
        val notes = engine.checkDeepBeamCriteria(1.5, 900.0, 828.0).second
        assertTrue(notes.any { it.contains("9.9.1.3") && it.contains("Chapter 23") })
        assertTrue(notes.none { it.contains("18.10") })
    }

    /**
     * Table 6.3.2.1: each side of web is the least of 8h, sw/2 and ln/8, and one side of web is the least of 6h,
     * sw/2 and ln/12. hf 150 gives 8h = 1200 and 6h = 900, ln 6000 gives ln/8 = 750 and ln/12 = 500. The invented
     * L/4 line is gone, and the row that is applied is named.
     */
    @Test
    fun flangeNotesCiteWhatExists() {
        val notes = engine.checkTBeamFlange(
            flangeWidth = 1200.0,
            flangeThickness = 150.0,
            webWidth = 300.0,
            span = 6.0
        ).second
        assertTrue(notes.none { it.contains("L/4") })
        assertTrue(notes.any { it.contains("one side of web") && it.contains("ln/12 = 500") })
        assertTrue(notes.any { it.contains("6.3.2.2") && it.contains("0.5bw = 150") })
    }
}
