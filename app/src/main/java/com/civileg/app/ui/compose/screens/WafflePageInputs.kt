package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition

/**
 * The waffle page's two edge-column inputs, read in one place so the mapping can be tested without a screen.
 *
 * Both values are design inputs with no default. ECP 203-2025 6-2-5-7-1 takes the column load as given and the app
 * derives no tributary area, and 4-2-2-4 truncates the critical perimeter by the free-edge distance - so a number the
 * page invented for either would reach a punching check the engineer never entered. Blank, zero and unparsable all
 * map to null, which is what makes the engine refuse the case by name instead of checking a guess.
 *
 * The distance is read only for an edge or corner column: an interior column has no free edge, and a distance typed
 * while the position is interior is not a value the engine may use.
 */
object WafflePageInputs {

    fun placement(position: ColumnPosition?, freeEdgeDistanceText: String): ColumnPlacement? {
        val p = position ?: return null
        if (p == ColumnPosition.INTERIOR) return ColumnPlacement(p, null)
        return ColumnPlacement(p, positiveOrNull(freeEdgeDistanceText))
    }

    fun columnReactionKn(text: String): Double? = positiveOrNull(text)

    /** A value the engine may use: entered, parseable and greater than zero. Anything else is "not entered". */
    private fun positiveOrNull(text: String): Double? =
        text.trim().toDoubleOrNull()?.takeIf { it > 0.0 && it.isFinite() }
}
