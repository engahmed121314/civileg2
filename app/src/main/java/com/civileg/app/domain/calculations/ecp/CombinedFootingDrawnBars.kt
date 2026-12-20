package com.civileg.app.domain.calculations.ecp

/**
 * The bar numbers a combined footing drawing is drawn with, taken from the record instead of from its labels.
 *
 * The ECP combined result carries each row twice: as the label a person reads ("8Ø16") and as the count, diameter and
 * spacing the engine placed (ECPCombinedFooting.kt:84-105). The page read the label back with a regular expression and
 * re-derived the spacing from the footing length, so the drawing on the paper was a second opinion about the same
 * design - and two readers of one formatted string is how a sheet and a screen end up disagreeing.
 *
 * This takes the numbers the engine used. The label stays what it is for: a label.
 */
data class CombinedFootingDrawnBars(
    val longCount: Int,
    val longDia: Double,
    val transCount: Int,
    val transDia: Double,
    val topCount: Int,
    val topDia: Double,
    /** The pitch the engine placed the long row at, or null when the record predates the field. */
    val longSpacingMm: Double?,
    /** The pitch the engine placed the transverse row at, or null when the record predates the field. */
    val transSpacingMm: Double?
)

/**
 * The drawing's numbers for [r].
 *
 * The spacings are the pitches the engine placed the bars at, and they are what the drawing must use: the page derived
 * its own from the footing length and the count, clamped to 100..250 mm, and that derivation used the wrong dimension
 * for both rows - the long bars are spread across the footing's WIDTH (ECPCombinedFooting.kt:449) and the transverse
 * row along its LENGTH, and the page divided the length by the long count and the width by the transverse count. So the
 * two were swapped as well as clamped, and the drawing showed bars at a pitch the design did not use.
 *
 * The count/diameter fallbacks are the ones the page already used when its parse found nothing (8 bars of 16, 6 of 12),
 * kept for a record written before the fields existed - those read 0, and a drawing cannot be drawn from a 0. The
 * spacings come back null in that case, and the caller falls back to its own derivation and says on the sheet that it
 * is a fallback rather than the design's number.
 * The top row is drawn only when the design has top steel at all, which is the same condition the page applied.
 */
fun combinedFootingDrawnBars(r: CombinedFootingResult): CombinedFootingDrawnBars = CombinedFootingDrawnBars(
    longCount = r.longBottomBarCount.takeIf { it > 0 } ?: 8,
    longDia = r.longBottomBarDia.takeIf { it > 0 }?.toDouble() ?: 16.0,
    transCount = r.transBottomBarCount.takeIf { it > 0 } ?: 6,
    transDia = r.transBottomBarDia.takeIf { it > 0 }?.toDouble() ?: 12.0,
    topCount = if (r.longTopAs > 0.0) r.longTopBarCount.takeIf { it > 0 } ?: 0 else 0,
    topDia = r.longTopBarDia.takeIf { it > 0 }?.toDouble() ?: 0.0,
    longSpacingMm = r.longBottomBarSpacing.takeIf { it > 0.0 },
    transSpacingMm = r.transBottomBarSpacing.takeIf { it > 0.0 }
)
