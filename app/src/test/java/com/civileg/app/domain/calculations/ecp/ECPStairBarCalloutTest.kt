// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.base.StaircaseInput
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The stair bar label reads as a callout: count, diameter, spacing.
 *
 * It used to read "Ø12 @ 150 mm c/c", which states a spacing and leaves the reader to work out how many bars that is.
 * The label now carries the count the selection already computed, and the parsers that read the diameter and the
 * spacing back out of it still read the same two numbers - which is why this test checks the area as well as the text.
 */
class ECPStairBarCalloutTest {

    private fun input() = StaircaseInput(
        StairType.STRAIGHT, 3.0, 1.8, 1.2, 200.0, 25.0, 360.0, 6.0, 4.0, 0, 0.0
    )

    /** count, diameter, spacing: the three parts a callout has to state. */
    private val callout = Regex("""^\d+ Ø\d+ @ \d+ mm$""")

    @Test
    fun `main and distribution steel are stated as count, diameter and spacing`() {
        val r = ECPStaircase().designStaircase(input())
        assertTrue("main label is not a callout: ${r.mainRebar}", callout.matches(r.mainRebar))
        assertTrue("distribution label is not a callout: ${r.distributionRebar}", callout.matches(r.distributionRebar))
    }

    @Test
    fun `the count in the label is the bars per metre the spacing implies`() {
        val r = ECPStaircase().designStaircase(input())
        val parts = r.mainRebar.split("Ø", " @ ")
        val count = parts[0].trim().toInt()
        val spacing = parts[2].trim().split(" ")[0].toDouble()
        assertTrue("count $count does not match 1000 / spacing $spacing", count == Math.round(1000.0 / spacing).toInt())
    }

    @Test
    fun `the parsers still read the diameter and the spacing out of the new label`() {
        val r = ECPStaircase().designStaircase(input())
        // mainRebarArea is parsed back out of the label string; if the count broke the parse it would be 0.
        assertTrue("main rebar area parsed as ${r.mainRebarArea}", r.mainRebarArea > 0.0)
        assertTrue("distribution rebar area parsed as ${r.distributionRebarArea}", r.distributionRebarArea > 0.0)
    }

    @Test
    fun `no edition year is printed in the callout`() {
        val r = ECPStaircase().designStaircase(input())
        assertFalse("the callout carries an edition year: ${r.mainRebar}", r.mainRebar.contains("2025") || r.mainRebar.contains("2020"))
        assertFalse("the callout carries an edition year: ${r.distributionRebar}", r.distributionRebar.contains("2025") || r.distributionRebar.contains("2020"))
    }
}
