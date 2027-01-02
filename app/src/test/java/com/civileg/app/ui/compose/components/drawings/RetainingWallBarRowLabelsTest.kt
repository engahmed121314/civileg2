package com.civileg.app.ui.compose.components.drawings

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A refused bar row prints an em dash, not the constructor's defaults.
 *
 * The engine refuses a row by returning a bar with `placeable = false` and leaving diameter and spacing at their
 * defaults - 12 mm and 0.0 (CalculatorEngine.parseBarSpec's three refusal branches). The retaining-wall sheet printed
 * those two numbers as if they were designed: "Ø12 @0mm" for a bar nobody selected and a pitch nobody formed.
 */
class RetainingWallBarRowLabelsTest {

    @Test
    fun a_placed_row_prints_its_own_diameter_and_pitch() {
        assertEquals("\u00D816", retainingWallBarDiaLabel(0.016, placeable = true))
        assertEquals("@200mm", retainingWallBarSpacingLabel(0.200, placeable = true))
    }

    @Test
    fun a_refused_row_prints_an_em_dash_rather_than_the_defaults_it_carries() {
        // What a refused row actually holds: the defaults, which is why the flag and not the number decides.
        val defaultDiaMm = 12.0 / 1000.0
        val defaultSpacingMm = 0.0
        assertEquals("\u2014", retainingWallBarDiaLabel(defaultDiaMm, placeable = false))
        assertEquals("\u2014", retainingWallBarSpacingLabel(defaultSpacingMm, placeable = false))
    }

    @Test
    fun a_placed_row_with_no_number_still_prints_an_em_dash() {
        // The guard is the flag and the number together: a placeable row that carries 0 still has no value to state.
        assertEquals("\u2014", retainingWallBarDiaLabel(0.0, placeable = true))
        assertEquals("\u2014", retainingWallBarSpacingLabel(0.0, placeable = true))
    }
}
