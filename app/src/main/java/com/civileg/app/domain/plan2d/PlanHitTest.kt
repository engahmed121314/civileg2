package com.civileg.app.domain.plan2d

/**
 * Which element a tap on the plan means.
 *
 * A tap that reports the wrong member is worse than a tap that reports none, so the order is a rule and not a
 * matter of which element happens to come first in the list. Elements overlap on this drawing as the ordinary
 * case, not the exception: a footing sits under every column, and its footprint is several times the column's.
 *
 * The rule, applied in this order:
 *  1. The tap must be on the element's drawn rectangle, expanded by the tolerance. An element whose design gave no
 *     size is still tappable at its centre, inside the tolerance alone: it is drawn, so it can be pressed, and the
 *     member with no size is exactly the one whose card has something to say.
 *  2. Among the elements under the tap, the smallest drawn area wins. A column inside a footing's footprint is the
 *     more specific member, so a tap on the middle of the pair means the column and the footing is reached from its
 *     own edge, which is drawn and visible.
 *  3. Two elements of the same area: the one later in the drawing wins, which is the one drawn on top, so what he
 *     sees is what he gets.
 *
 * The tolerance is in millimetres of the drawing, not screen pixels: the caller converts, because the same rule has
 * to hold at every zoom level.
 */
object PlanHitTest {

    /** A member under the tap: what the plan calls it and where it is. */
    data class Hit(val mark: String, val kind: PlanElementKind, val gridI: Int, val gridJ: Int)

    /** 40 mm of drawing, roughly a finger's width across on a phone at the page's opening zoom. */
    const val DEFAULT_TOLERANCE_MM = 40.0

    fun at(
        drawing: PlanDrawing.Drawing,
        xMm: Double,
        yMm: Double,
        toleranceMm: Double = DEFAULT_TOLERANCE_MM
    ): Hit? {
        var best: PlanDrawing.Element? = null
        var bestArea = Double.MAX_VALUE
        for (e in drawing.elements) {
            val (w, h) = e.sizeMm ?: (0.0 to 0.0)
            val halfW = w / 2.0
            val halfH = h / 2.0
            val inside = xMm >= e.centreXMm - halfW - toleranceMm &&
                xMm <= e.centreXMm + halfW + toleranceMm &&
                yMm >= e.centreYMm - halfH - toleranceMm &&
                yMm <= e.centreYMm + halfH + toleranceMm
            if (!inside) continue
            val area = w * h
            // `<=` on the area, so of two equal elements the later one - the one drawn on top - wins.
            if (best == null || area <= bestArea) {
                best = e
                bestArea = area
            }
        }
        return best?.let { Hit(it.mark, it.kind, it.gridI, it.gridJ) }
    }
}
