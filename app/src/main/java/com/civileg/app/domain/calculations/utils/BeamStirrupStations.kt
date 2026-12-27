// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

/**
 * Where the stirrups stand along a beam, for the drawing and the takeoff alike.
 *
 * The elevation used to walk its own stations from the cover and the takeoff counted its own from the axis -
 * `2 x ceil(zone / sSup) + ceil((span - 2 zone) / sMid)` - and the two disagreed by one or two bars on ordinary
 * geometries: the axis count takes the bar at a shared boundary twice and never sees the cover the walk starts from.
 * Two rules that agree today drift tomorrow, so there is one walk here and both read it.
 *
 * The walk is the drawing's, unchanged: start one cover in from the support axis, step at the support spacing while
 * the station is inside a support zone, at the midspan spacing between the zones, and stop at the far cover.
 */
object BeamStirrupStations {

    /** One station per stirrup, as a distance from the left support axis in millimetres. */
    fun stations(spanMm: Double, coverMm: Double, zoneMm: Double, sSup: Double, sMid: Double): List<Double> {
        if (spanMm <= 0.0 || sSup <= 0.0 || sMid <= 0.0) return emptyList()
        val out = ArrayList<Double>()
        var x = coverMm
        while (x <= spanMm - coverMm) {
            out.add(x)
            x += if (x < zoneMm || x > spanMm - zoneMm) sSup else sMid
        }
        return out
    }

    /**
     * The stations that stand in the two support zones together. The two ends are counted together rather than as
     * one end doubled: the walk steps from the left cover and lands on the right zone wherever the midspan spacing
     * puts it, so the ends can differ by one and "each end" would be a number the drawing does not have.
     */
    fun inSupportZone(stations: List<Double>, spanMm: Double, zoneMm: Double): Int =
        stations.count { it < zoneMm || it > spanMm - zoneMm }
}
