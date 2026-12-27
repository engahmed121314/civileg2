// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.ReinforcementResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A bar row prints the bars it has, or says why it has none. It never prints the row's description.
 *
 * The description field carries the engine's own wording, and on the tank rows that wording is a bar string
 * ("V: 5Ø12@200mm, H: ..."), so the old fallback printed a finished schedule for a row with no count and no spacing.
 */
class ReinforcementBarStringTest {

    private fun tankRow(
        numberOfBars: Int = 0,
        spacing: Double = 0.0,
        placeable: Boolean = true,
        problem: String? = null
    ) = ReinforcementResult(
        astRequired = 875.0,
        astProvided = 942.5,
        barDiameter = 12.0,
        numberOfBars = numberOfBars,
        tiesDiameter = 12.0,
        tiesSpacing = 200.0,
        isSafe = true,
        utilizationRatio = 0.93,
        spacing = spacing,
        description = "V: 5Ø12@200mm, H: 5Ø12@200mm",
        placeable = placeable,
        placementProblem = problem
    )

    @Test
    fun aTankRowWithNoCountAndNoSpacing_printsNotDesignedAndNotItsDescription() {
        assertEquals("not designed", tankRow().barString)
    }

    @Test
    fun aRefusedTankRow_printsItsReason() {
        val refused = tankRow(placeable = false, problem = "the wall steel was not selected")
        assertEquals("the wall steel was not selected", refused.barString)
    }

    @Test
    fun aDesignedTankRow_printsItsCount() {
        assertEquals("5Ø12", tankRow(numberOfBars = 5, spacing = 200.0).barString)
    }

    @Test
    fun aSpacedRow_printsPerMetre() {
        assertEquals("5Ø12/m", tankRow(spacing = 200.0).barString)
    }

    /** The adapter the retaining wall and stair pages read their bars through, one reason per cause. */
    private fun engine() = CalculatorEngine(io.mockk.mockk(relaxed = true))

    @Test
    fun anEmptyBarSpec_isRefusedAndSaysTheSpecWasEmpty() {
        val bar = engine().parseBarSpec("", 0.0)
        assertFalse("an empty spec must be refused", bar.placeable)
        assertEquals("the engine returned an empty bar spec", bar.placementProblem)
        assertEquals("the engine returned an empty bar spec", bar.barString)
    }

    @Test
    fun aNoneSpec_isRefusedAndSaysTheEngineSaidNone() {
        val bar = engine().parseBarSpec("None", 0.0)
        assertFalse("a None spec must be refused", bar.placeable)
        assertEquals("the engine's bar spec says None: it has no bars for this row", bar.placementProblem)
        assertEquals(bar.placementProblem, bar.barString)
    }

    @Test
    fun anUnreadableBarSpec_isRefusedAndSaysNoSizeOrSpacingCanBeRead() {
        val bar = engine().parseBarSpec("each way", 0.0)
        assertFalse(bar.placeable)
        assertEquals("the engine's bar spec holds no size or spacing that can be read", bar.placementProblem)
    }

    @Test
    fun aReadableBarSpec_stillProducesBars() {
        val bar = engine().parseBarSpec("3Φ28", 0.0)
        assertTrue("a readable spec is not a refusal", bar.placeable)
        assertEquals("3Ø28", bar.barString)
    }

    @Test
    fun theAppSideBar_neverPrintsItsDescriptionEither() {
        assertEquals("not designed", CalculatorEngine.ReinforcementBar(description = "V: 5Ø12@200mm").barString)
        assertEquals(
            "no bars",
            CalculatorEngine.ReinforcementBar(placeable = false, placementProblem = "no bars", description = "None").barString
        )
        assertEquals("5Ø12", CalculatorEngine.ReinforcementBar(numBars = 5, diameter = 12).barString)
    }
}
