package com.civileg.app.viewmodel

/**
 * The drop panel a flat slab's PDF drawing may print, mm. 0 = no drop is drawn.
 *
 * The page's own drawing has been gated on [com.civileg.app.domain.FlatSlabResult.dropTaken] since the drop was first
 * drawn: a drop that fails 6-2-5-2-d is excluded from the flexure and from the punching depth, so drawing it would show
 * a drop the calculation does not contain. The PDF path passed `maxOf(dropSizeX, dropSizeY)` unconditionally, so a
 * design that refused the drop still had one drawn in the report - and the report is the surface that leaves the office.
 *
 * The depth is the design's own when the result carries one, and the entered value only for a record saved before the
 * result carried it: a sheet that prints a depth the design did not use is the same defect one parameter along.
 *
 * The decision lives here rather than inside the export lambda so that it can be asserted on its own: the drawing is a
 * Bitmap and cannot be tested, the numbers that reach it can.
 */
internal data class FlatSlabPdfDrop(val sizeMm: Double, val thicknessMm: Double)

internal fun flatSlabPdfDrop(
    dropSizeX: Double,
    dropSizeY: Double,
    enteredThicknessMm: Double,
    designThicknessMm: Double,
    dropTaken: Boolean
): FlatSlabPdfDrop {
    if (!dropTaken) return FlatSlabPdfDrop(0.0, 0.0)
    return FlatSlabPdfDrop(
        sizeMm = maxOf(dropSizeX, dropSizeY),
        thicknessMm = if (designThicknessMm > 0.0) designThicknessMm else enteredThicknessMm
    )
}
