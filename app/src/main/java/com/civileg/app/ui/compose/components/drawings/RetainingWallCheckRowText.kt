package com.civileg.app.ui.compose.components.drawings

/**
 * The value cell a retaining wall's safety-check row prints, or null when it prints none.
 *
 * Two kinds of row carry no figure. A row that reached no verdict prints its sentence where the number would be, and a
 * row that states a constraint the design was held to - the bar-spacing ceiling is one - has no demand to compare
 * against a limit the design already satisfies. Printing "actual 450.00 / limit 450.00 mm" for a ceiling turns a limit
 * into a measurement, which is the reading this function exists to prevent.
 *
 * It is here rather than inline in the page so the decision is assertable: a test can hold a ceiling row and a check
 * row against it without a device.
 */
fun retainingWallCheckValueCell(
    informational: Boolean,
    notAssessed: Boolean,
    value: Double,
    limit: Double,
    unit: String
): String? {
    if (informational || notAssessed) return null
    return "actual ${"%.2f".format(value)} / limit ${"%.2f".format(limit)} $unit"
}
