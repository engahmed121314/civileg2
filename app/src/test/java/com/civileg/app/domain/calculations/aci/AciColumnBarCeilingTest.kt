package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

/**
 * The ordinary ACI door picks its bar by a 12-bar ceiling, and when no bar in its list meets it the code falls back
 * to 19 mm and says nothing. The fallback is reachable: it fires when the required steel is above 12 x the largest
 * bar's area, 12 x pi x 32^2 / 4 = 9651 mm2, which a large transfer column passes.
 *
 * Nothing unsafe was printed - the loop escalates from the fallback and prints the first diameter that satisfies the
 * interaction check - but the card never said the ceiling had been missed or that the search started above it, so a
 * reader saw a chosen bar where the engine had met an answer it could not satisfy. The card now says both. The
 * search order itself is unchanged: which diameter the loop starts from is a design decision, filed separately.
 */
class AciColumnBarCeilingTest {

    private val engine = ACIColumn()

    private fun design(width: Double, depth: Double, loadKn: Double) = engine.calculateReinforcement(
        fcu = 30.0, fy = 400.0, width = width, depth = depth,
        axialLoad = loadKn, momentX = 0.0, momentY = 0.0,
        loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test
    fun `a column past the twelve-bar ceiling is told the search started above it`() {
        // 700 x 700 at 7 500 kN. The door's own expression is
        //   As = (Pu / (0.65 x 0.80) - 0.85 x 24 x Ag) / (400 - 0.85 x 24),
        // which here is (7 500 000 / 0.52 - 9 996 000) / 379.6 = 11 663 mm2. That is above the 9 651 mm2 the twelve
        // largest bars hold, so no bar meets the ceiling and the fallback fires, and it is below the 4 per cent
        // ceiling of 19 600 mm2, so the section is not refused before the search: a design refused on adequacy
        // returns before the bar search and prints no sentence about a search it never ran. The earlier fixture,
        // 1000 x 1000 at 20 000 kN, asked 47 580 mm2 - above 4 per cent - and was refused there.
        val warnings = design(700.0, 700.0, 7500.0).warnings.joinToString("\n")
        assertTrue("the missed ceiling is stated: $warnings", warnings.contains("12-bar ceiling"))
        val largestBarArea = 12.0 * PI * 32.0 * 32.0 / 4.0
        assertTrue("with the area it could not meet: $warnings",
            warnings.contains("%.0f".format(largestBarArea)))
        assertTrue("and the diameter the search starts from: $warnings", warnings.contains("starts at 19 mm"))
        assertTrue("and it says the design printed is computed, not the fallback: $warnings",
            warnings.contains("computed, not carried over"))
    }

    @Test
    fun `an ordinary column carries no such sentence`() {
        val warnings = design(400.0, 400.0, 1500.0).warnings.joinToString("\n")
        assertFalse("the ceiling was met here: $warnings", warnings.contains("12-bar ceiling"))
    }
}
