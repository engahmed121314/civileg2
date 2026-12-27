// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.slab

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-2018 7.3.1.1 sends a one-way slab that misses the Table 7.3.1.1 thickness to the calculated
 * deflection limits of 7.3.2, calculated per 24.2 and checked against 24.2.2. 8.3.2 is the two-way
 * clause and does not apply to the one-way strip. Both branches are pinned here so a later edit cannot
 * move the two-way sentence either.
 */
class SbcDeflectionClauseTest {

    @Test
    fun theOneWayNoteCitesTheOneWayClause() {
        val oneWay = SbcSolidSlab.deflectionExemption(
            oneWay = true, spanMm = 6000.0, h = 220.0, fy = 360.0, confirmed = true
        )

        assertTrue("the one-way note must name 7.3.2: ${oneWay.text}", oneWay.text.contains("7.3.2"))
        assertTrue("the one-way note must name the calculation chapter 24.2: ${oneWay.text}", oneWay.text.contains("24.2"))
        assertFalse("the one-way note must not send the reader to the two-way clause: ${oneWay.text}", oneWay.text.contains("8.3.2"))
        assertFalse("the slab is thinner than the limit, so the exemption does not hold", oneWay.exempt)
    }

    @Test
    fun theTwoWayNoteKeepsTheTwoWayClause() {
        val twoWay = SbcSolidSlab.deflectionExemption(
            oneWay = false, spanMm = 6000.0, h = 220.0, fy = 360.0, confirmed = true
        )

        assertTrue("the two-way note names 8.3.2, which is correct there: ${twoWay.text}", twoWay.text.contains("8.3.2"))
        assertTrue("the two-way note names Table 8.3.1.2: ${twoWay.text}", twoWay.text.contains("8.3.1.2"))
    }
}
