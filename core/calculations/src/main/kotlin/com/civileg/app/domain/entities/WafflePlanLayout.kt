package com.civileg.app.domain.entities

/**
 * The waffle panel's rib and pan layout, on one axis, as the plan draws it and the take-off pours it.
 *
 * This exists because the plan used to derive its own pitch: it took [SlabTakeOff.panCount] and then divided the drawn
 * panel by that count, so the pans stretched to fill the panel whatever spacing was entered. On a 5000 mm span at
 * 600 mm the take-off poured eight pans over 4800 mm and left 200 mm of plain topping, the section beside the plan drew
 * ribs at the true 600, and the plan drew eight pans of 625 with no leftover at all. Three counts for one member.
 *
 * The layout is: ribs at the entered pitch measured from the first edge, one pan between each consecutive pair, and
 * whatever is left over at the far edge is topping with no pan in it. [ribCount] and [panCount] are delegated to
 * [SlabTakeOff], so the drawing and the quantity cannot count differently.
 */
object WafflePlanLayout {

    /** One direction of the panel, in millimetres. */
    data class Axis(
        /** The panel dimension on this axis. */
        val spanMm: Double,
        /** The rib pitch the page collected: the distance between rib centrelines. */
        val pitchMm: Double,
        /** Ribs on this axis, counting the one on the first edge. */
        val ribCount: Int,
        /** Pans between consecutive ribs: one fewer than the ribs. */
        val panCount: Int,
        /** Topping at the far edge with no pan in it: [spanMm] less the pans at [pitchMm]. */
        val bandMm: Double
    ) {
        /** The pans and the band close the span exactly, which is what makes the dimensioned plan checkable. */
        fun closes(): Boolean = kotlin.math.abs(panCount * pitchMm + bandMm - spanMm) < 1e-6

        /** Rib centrelines from the first edge, for a drawing that places them rather than distributing them. */
        fun ribPositionsMm(): List<Double> = (0 until ribCount).map { it * pitchMm }
    }

    fun axis(spanMm: Double, pitchMm: Double): Axis {
        if (!spanMm.isFinite() || !pitchMm.isFinite() || spanMm <= 0.0 || pitchMm <= 0.0) {
            return Axis(spanMm, pitchMm, ribCount = 0, panCount = 0, bandMm = 0.0)
        }
        val ribs = SlabTakeOff.ribCount(spanMm / 1000.0, pitchMm)
        val pans = SlabTakeOff.panCount(spanMm / 1000.0, pitchMm)
        val band = (spanMm - pans * pitchMm).coerceAtLeast(0.0)
        return Axis(spanMm, pitchMm, ribCount = ribs, panCount = pans, bandMm = band)
    }
}
