package com.civileg.app.ui.compose.components.drawings

/**
 * The two cells a retaining-wall bar-schedule row prints for its bar, or an em dash when there is no bar to name.
 *
 * The engine says whether it placed a row: `ReinforcementBar.placeable` is false for a row it refused, and such a row
 * comes back carrying the constructor's defaults - diameter 12, spacing 0.0 (CalculatorEngine.parseBarSpec, and the
 * constructor's own defaults). The sheet printed them, so a refused base row read "Ø12 @0mm": a diameter nobody
 * selected and a pitch nobody formed. Only the two rows that already printed an em dash for a missing mesh escaped it.
 *
 * These live here rather than inline in the table so the decision is a function that can be called and asserted, not a
 * string built inside a @Composable nothing can reach.
 */
fun retainingWallBarDiaLabel(diaMetres: Double, placeable: Boolean): String =
    if (placeable && diaMetres > 0.0) "\u00D8${(diaMetres * 1000).toInt()}" else "\u2014"

fun retainingWallBarSpacingLabel(spacingMetres: Double, placeable: Boolean): String =
    if (placeable && spacingMetres > 0.0) "@${(spacingMetres * 1000).toInt()}mm" else "\u2014"
