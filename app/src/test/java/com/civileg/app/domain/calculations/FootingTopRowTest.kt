// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.FootingRowNotes
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The longitudinal top row is stated by the design or it is absent, and no reader substitutes a bar size for it.
 *
 * `FootingResult.topBarDiameter` defaulted to 16 and the combined branch wrote `topMat?.barDiameter?.toInt()?.takeIf { it
 * > 0 } ?: 16`, so a design that states no top steel still answered 16 mm. The schedule then read
 * `if (topBarDiameter > 0) topBarDiameter else barDiameter`, which turned that 16 into a priced bar mark, and a count with
 * no diameter would have been priced at the main diameter. Both are the same defect the transverse row had: one value
 * covering "the design states this" and "the design states nothing".
 *
 * The row is now `topRow: ReinforcementBar?`, read through `topRowStated`, and these tests hold the two states apart.
 */
class FootingTopRowTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    private fun isolated() = engine.calculateFooting(
        type = CalculatorEngine.FootingType.ISOLATED,
        p = 1500.0, fcu = 25.0, fy = 360.0, soil = 200.0, colB = 400.0, colT = 400.0,
        code = DesignCode.ECP, coverMm = 50.0, ps = 1000.0
    )

    private fun combined() = engine.calculateFooting(
        type = CalculatorEngine.FootingType.COMBINED,
        p = 500.0, fcu = 25.0, fy = 360.0, soil = 250.0, colB = 400.0, colT = 400.0,
        code = DesignCode.ECP, p2 = 500.0, distance = 3000.0, combinedThickness = 500.0,
        // The combined path refuses a design with no service load; Pu/1.5 is the number its own divide recovered.
        serviceLoad1Kn = 500.0 / 1.5, serviceLoad2Kn = 500.0 / 1.5
    , coverMm = 75.0)

    @Test
    fun `a design with no top steel states no top diameter instead of 16 mm`() {
        val r = isolated()
        assertEquals("an isolated pad has no top row", 0, r.reinforcementTopX)
        assertEquals("no top steel means no diameter, not the 16 mm the field used to default to", 0, r.topBarDiameter)
        assertNull("and no row", r.topRowStated)
    }

    @Test
    fun `a combined design states its top row exactly when it states a count and a diameter`() {
        val r = combined()
        // Whatever this recipe designs, the two states must agree: a row is stated when the count and the diameter are,
        // and a count without a diameter is not a row. Nothing is asserted about which state the recipe lands in, because
        // that is the engine's answer and not this test's subject.
        assertEquals(
            "a top row exists exactly when a count and a diameter are stated",
            r.reinforcementTopX > 0 && r.topBarDiameter > 0,
            r.topRowStated != null
        )
        if (r.topRowStated == null) {
            assertEquals("no top row: no diameter is stated either", 0, r.topBarDiameter)
        }
    }

    @Test
    fun `a count with no diameter issues no top bar mark and is stated as a missing row`() {
        val r = isolated().copy(
            isCombined = true, reinforcementTopX = 8, topBarDiameter = 0, topRow = null,
            topBarLength = 4150.0, topBarHookLength = 168.0
        )
        assertNull("a count with no diameter is not a row", r.topRowStated)
        val marks = BbsGenerator.generateFootingBbs("F1", r).map { it.barMark }
        assertFalse(
            "no stated diameter: the schedule must not price a top bar at the main diameter, found $marks",
            marks.contains("03")
        )
        assertTrue(
            "and the page must be able to say which row is missing",
            FootingRowNotes.missing(r).contains(FootingRowNotes.Row.LONGITUDINAL_TOP)
        )
    }

    @Test
    fun `a stated top row is priced at its own diameter and count`() {
        val r = isolated().copy(
            isCombined = true, reinforcementTopX = 12, topBarDiameter = 16, topRow = null,
            topBarLength = 4150.0, topBarHookLength = 168.0
        )
        val entry = BbsGenerator.generateFootingBbs("F1", r).first { it.barMark == "03" }
        assertEquals(16, entry.diameter)
        assertEquals(12, entry.count)
        assertTrue("a stated row is not reported missing", FootingRowNotes.missing(r).isEmpty())
    }
}
