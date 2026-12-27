// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import kotlin.math.sqrt

/**
 * SBC 304-CR-18 Table 11.6.1: minimum reinforcement for walls with in-plane Vu <= 0.5 phi Vc.
 *
 * Two engines reach this table from different sides - the wall page for its distributed steel and the wall opening
 * page for its mesh - so the selection lives here once instead of twice. Only cast-in-place deformed bars appear in
 * it, which is the only reinforcement this app lays in a wall. The printed rows are:
 *
 *   deformed bars 16 mm or smaller, fy >= 420 MPa : rho_l 0.0012, rho_t 0.0020
 *   deformed bars 16 mm or smaller, fy <  420 MPa : rho_l 0.0015, rho_t 0.0025
 *   deformed bars larger than 16 mm, any fy      : rho_l 0.0015, rho_t 0.0025
 *
 * Above the table's threshold 11.6.2 governs and there is no reduction to take: (a) keeps the longitudinal ratio at
 * 0.0025, (b) sets the transverse ratio at 0.0025. Callers therefore ask this object only on the low-shear side.
 *
 * The threshold is not a constant. 11.6.1 compares Vu with 0.5 phi Vc, and phi is the shear factor the design is
 * using, so a page whose factor changes has a threshold that moves with it. For an ordinary wall phi is Table
 * 21.2.1's 0.75: 21.2.4 modifies the factor only for special moment frames, special structural walls and
 * intermediate precast structural walls, and an ordinary wall is in none of those lists.
 */
internal object SbcWallMinMesh {

    /** One printed row: the two ratios and the row's own words, for the page to name. */
    data class Row(val rhoL: Double, val rhoT: Double, val label: String)

    /** The table row a deformed bar of [barDiameterMm] at yield [fy] takes. */
    fun row(fy: Double, barDiameterMm: Double): Row =
        if (barDiameterMm <= 16.0) {
            if (fy >= 420.0) Row(0.0012, 0.0020, "16 mm or smaller, fy >= 420 MPa")
            else Row(0.0015, 0.0025, "16 mm or smaller, fy < 420 MPa")
        } else {
            Row(0.0015, 0.0025, "larger than 16 mm, any fy")
        }

    /** Vc of an ordinary wall in in-plane shear, 11.5.4.5, kN: 0.17 lambda sqrt(f'c) h d with lambda = 1. */
    fun vcOrdinary(fc: Double, h: Double, d: Double): Double = 0.17 * sqrt(fc) * h * d / 1000.0

    /** True while the table governs: Vu does not exceed 0.5 phi Vc (11.6.1). */
    fun governsTable1161(vu: Double, fc: Double, h: Double, d: Double, phi: Double): Boolean =
        vu <= 0.5 * phi * vcOrdinary(fc, h, d) + 1e-9
}
