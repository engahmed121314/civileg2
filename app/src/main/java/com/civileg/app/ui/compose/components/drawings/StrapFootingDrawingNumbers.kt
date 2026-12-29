package com.civileg.app.ui.compose.components.drawings

/**
 * The cover and the two column widths a strap footing drawing is given.
 *
 * The screen passed `col1W.toDoubleOrNull() ?: 300.0` for both columns and `cover.toDoubleOrNull() ?: 75.0` at one call
 * site and a bare `75.0` at the other, so the drawing was assembled from the form's text and the page's own defaults
 * while the result carried the numbers the design actually ran on: StrapFootingResult.coverMm, col1WidthMm and
 * col2WidthMm. A strap footing whose column is not 300 mm wide, or whose cover is not 75, was drawn at the page's
 * defaults, and the two call sites could disagree with each other about the cover.
 *
 * The result wins. The form's text is the fallback for a record saved before the result carried these fields, and the
 * page defaults are the last resort, named here rather than scattered through two call sites.
 */
internal data class StrapFootingDrawingNumbers(
    val coverMm: Double,
    val col1WidthMm: Double,
    val col2WidthMm: Double
)

/** The page's own field defaults, used only when neither the record nor the form states a value. */
private const val PAGE_COLUMN_WIDTH_MM = 300.0
private const val PAGE_COVER_MM = 75.0

private fun pick(design: Double, entered: String, fallback: Double): Double =
    if (design > 0.0) design else entered.toDoubleOrNull()?.takeIf { it > 0.0 } ?: fallback

internal fun strapFootingDrawingNumbers(
    designCoverMm: Double,
    designCol1WidthMm: Double,
    designCol2WidthMm: Double,
    enteredCover: String,
    enteredCol1Width: String,
    enteredCol2Width: String
): StrapFootingDrawingNumbers = StrapFootingDrawingNumbers(
    coverMm = pick(designCoverMm, enteredCover, PAGE_COVER_MM),
    col1WidthMm = pick(designCol1WidthMm, enteredCol1Width, PAGE_COLUMN_WIDTH_MM),
    col2WidthMm = pick(designCol2WidthMm, enteredCol2Width, PAGE_COLUMN_WIDTH_MM)
)
