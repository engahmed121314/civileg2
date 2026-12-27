// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The declared link steel type has to reach the web-steel floor, and the undeclared case has to say so.
 *
 * ECP 203-2025 4-2-2-1-6 item أ keys the percentage floor to the steel type in words: 0.15 per cent for ordinary
 * plain steel, 0.10 per cent for high-strength deformed steel. The floor is a property of the input, so this pins the
 * input's journey - the argument on the page's engine call - rather than the arithmetic, which
 * BeamShearMinimumFloorTest already pins on both branches.
 */
class BeamLinkSteelTypeReachesTheReviewTest {

    // designBeam is an instance method on the engine class, so the test holds an engine the way the rest of the suite
    // does rather than calling it off the type.
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(type: LinkSteelType) = engine.designBeam(
        width = 300.0, height = 500.0, span = 5.0, fcu = 30.0, fy = 420.0,
        deadLoad = 15.0, liveLoad = 10.0, preferredDiameter = 16, code = DesignCode.ECP,
        linkSteelType = type
    )

    private fun floorOf(type: LinkSteelType): Double {
        val review = design(type).shearCodeReview
        assertTrue("the ECP path must carry a shear review", review != null)
        return review!!.checks.first { it.name == "Web steel per unit length" }.limit
    }

    @Test
    fun `high-grade deformed links reach the review as the 0_10 per cent floor`() {
        assertEquals(0.0010 * 300.0, floorOf(LinkSteelType.HIGH_GRADE_DEFORMED), 1e-6)
    }

    @Test
    fun `plain links reach the review as the 0_15 per cent floor`() {
        assertEquals(0.0015 * 300.0, floorOf(LinkSteelType.MILD_PLAIN), 1e-6)
    }

    @Test
    fun `an undeclared type takes the 0_15 floor and keeps the sentence saying it was not entered`() {
        val review = design(LinkSteelType.NOT_ENTERED).shearCodeReview!!
        assertEquals(0.0015 * 300.0, review.checks.first { it.name == "Web steel per unit length" }.limit, 1e-6)
        // The sentence lives in the basis block and nowhere else: one statement in one place, never a copy in
        // unresolved to make an assertion pass.
        assertTrue(
            "the undeclared case must keep saying the type was not entered: ${review.assumptions}",
            review.assumptions.any { it.contains("not entered", ignoreCase = true) }
        )
        assertTrue(
            "and it must not also sit in unresolved: ${review.unresolved}",
            review.unresolved.none { it.contains("not entered", ignoreCase = true) }
        )
        assertTrue(
            "and it must not claim high-grade steel was declared",
            review.assumptions.none { it.contains("declared high-grade") }
        )
    }

    @Test
    fun `a declared type says which floor it used`() {
        val high = design(LinkSteelType.HIGH_GRADE_DEFORMED).shearCodeReview!!
        assertTrue(
            "the card names the floor in the print's own per-cent form and in ratio form: ${high.assumptions}",
            high.assumptions.any { it.contains("0.10 per cent") && it.contains("0.0010") }
        )
        val plain = design(LinkSteelType.MILD_PLAIN).shearCodeReview!!
        assertTrue(
            "the card names the 0.15 per cent floor: ${plain.assumptions}",
            plain.assumptions.any { it.contains("0.15 per cent") && it.contains("0.0015") }
        )
        assertTrue(
            "and neither of them still says the type was not entered",
            high.assumptions.none { it.contains("not entered") } && plain.assumptions.none { it.contains("not entered") }
        )
    }
}
