package com.civileg.app.domain.calculations.base

/**
 * The equivalent thickness of a ribbed slab section, mm, from the dimensions the page collects: the topping,
 * which is the total thickness less the rib depth below it, plus the rib web as a fraction of the spacing.
 *
 * This is the same construction the hordi branch of the concrete volume uses, so a waffle and a hordi section
 * with the same ribs read the same, and neither is a fraction of the entered thickness.
 *
 * A spacing of zero contributes no web. The rib then has no width per metre of slab, and inventing one here
 * would be the defect this replaces.
 */
internal fun ribbedSectionEquivalentThicknessMm(
    totalThicknessMm: Double,
    ribDepthMm: Double,
    ribWidthMm: Double,
    ribSpacingMm: Double
): Double {
    val webFraction = if (ribSpacingMm > 0.0) ribDepthMm * ribWidthMm / ribSpacingMm else 0.0
    return (totalThicknessMm - ribDepthMm) + webFraction
}

/**
 * The equivalent thickness, mm, that the drop panels of a flat slab add over one panel. The page collects one
 * square drop size, and the drop-edge punching check reads it the same way, so one panel carries one square of
 * that size at the drop thickness: dropPanelSize^2 x dropPanelThickness, spread over the panel area.
 *
 * Zero when the panel area is not entered, because there is then nothing to spread the drop concrete over.
 */
internal fun dropPanelEquivalentThicknessMm(
    dropPanelSizeMm: Double,
    dropPanelThicknessMm: Double,
    panelAreaM2: Double
): Double = if (panelAreaM2 > 0.0) {
    dropPanelSizeMm * dropPanelSizeMm * dropPanelThicknessMm / (panelAreaM2 * 1e6)
} else 0.0
