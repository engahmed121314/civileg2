package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.ReinforcementResult
import org.junit.Assert.assertEquals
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
