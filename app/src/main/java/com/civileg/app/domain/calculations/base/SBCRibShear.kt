// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import kotlin.math.min
import kotlin.math.sqrt

/**
 * SBC 304-CR-18 one-way shear for the rib of a two-way joist system.
 *
 * 8.8.1.5: «Vc shall be permitted to be taken as 1.1 times the values calculated in 22.5». The "22.5" is
 * Section 22.5, one-way shear: the rib's Vc is that section's value multiplied by 1.1. The 1.1 is a permission, so a
 * page that takes it has to say so, and every caller here reports that it was taken.
 *
 * The 22.5 value is the least of the three expressions of Table 22.5.5.1:
 *   (a) (0.16 lambda sqrt(f'c) + 17 rho_w Vu d / Mu) bw d
 *   (b) (0.16 lambda sqrt(f'c) + 17 rho_w) bw d
 *   (c) 0.29 lambda sqrt(f'c) bw d
 * with rho_w = As / (bw d), lambda = 1.0 for normalweight concrete (19.2.4), and Vu and Mu at the same section - the
 * table's own note [1]. Section 22.5.5.1 does not print the 0.17 lambda sqrt(f'c) bw d equation that ACI carries in
 * older editions; the route here is the table.
 *
 * sqrt(f'c) is held to 8.3 MPa by 22.5.3.1 for the value used in Vc. The exception in 22.5.3.2 that would allow more
 * is conditioned on minimum web reinforcement to 9.6.3.3 or 9.6.4.2, so a page that designs no web reinforcement is
 * not entitled to it and the cap stays. The cap only binds above f'c = 68.9 MPa.
 */
object SBCRibShear {
    /** 22.5.3.1: the value of sqrt(f'c) used in Vc shall not exceed 8.3 MPa unless 22.5.3.2 applies. */
    const val SQRT_FC_CAP_MPA = 8.3

    /** Table 21.2.1 row (b): shear. */
    const val SHEAR_PHI = 0.75

    /** The three Table 22.5.5.1 terms, the least of them, and the 8.8.1.5 value. All in kN, all per rib. */
    data class Capacity(
        val aKn: Double,
        val bKn: Double,
        val cKn: Double,
        /** Least of (a), (b), (c): the Vc of Section 22.5. */
        val vc22_5Kn: Double,
        /** 1.1 x [vc22_5Kn], the Vc of 8.8.1.5. */
        val vcKn: Double,
        val rhoW: Double,
        /** sqrt(f'c) as entered, and the value the Vc terms may use after 22.5.3.1. */
        val sqrtFcEntered: Double,
        val sqrtFcUsed: Double
    )

    /**
     * The rib's Vc for one section. [vuKn] and [muKnM] are per rib and simultaneous at that section; a Mu of zero or
     * less leaves row (a) undefined, and the least of (b) and (c) then governs.
     */
    fun capacity(
        fcPrime: Double, ribWidthMm: Double, dMm: Double, asMm2: Double, vuKn: Double, muKnM: Double
    ): Capacity {
        require(fcPrime > 0.0) { "f'c must be positive" }
        require(ribWidthMm > 0.0) { "rib width must be positive" }
        require(dMm > 0.0) { "effective depth must be positive" }
        require(asMm2 > 0.0) { "steel area must be positive" }
        val sqrtFcEntered = sqrt(fcPrime)
        val sqrtFc = min(sqrtFcEntered, SQRT_FC_CAP_MPA)
        val rhoW = asMm2 / (ribWidthMm * dMm)
        val base = 0.16 * sqrtFc
        val bw = ribWidthMm * dMm
        // Row (a) carries Vu d / Mu, which is dimensionless: Vu in kN and Mu in kN.m need the 1000 below.
        val aKn = if (muKnM > 0.0) (base + 17.0 * rhoW * vuKn * dMm / (muKnM * 1000.0)) * bw / 1000.0 else Double.POSITIVE_INFINITY
        val bKn = (base + 17.0 * rhoW) * bw / 1000.0
        val cKn = 0.29 * sqrtFc * bw / 1000.0
        val vc22_5 = min(aKn, min(bKn, cKn))
        return Capacity(aKn, bKn, cKn, vc22_5, 1.1 * vc22_5, rhoW, sqrtFcEntered, sqrtFc)
    }

    /** Vc in kN, per rib: 1.1 times the least of Table 22.5.5.1, the value 8.8.1.5 permits. */
    fun capacityKn(fcPrime: Double, ribWidthMm: Double, dMm: Double, asMm2: Double, vuKn: Double, muKnM: Double): Double =
        capacity(fcPrime, ribWidthMm, dMm, asMm2, vuKn, muKnM).vcKn

    /**
     * 22.5.1.2: Vu shall not exceed phi (Vc + 0.66 sqrt(f'c) bw d). Vc is the value taken, so the 8.8.1.5 value when
     * a page takes that allowance. The 0.66 term keeps sqrt(f'c) as entered: 22.5.3.1 caps the value used in Vc, Vci
     * and Vcw, and this limit is not one of them. The two readings differ only above f'c = 68.9 MPa.
     */
    fun sectionLimitKn(fcPrime: Double, ribWidthMm: Double, dMm: Double, vcKn: Double): Double {
        val bw = ribWidthMm * dMm
        return SHEAR_PHI * (vcKn + 0.66 * sqrt(fcPrime) * bw / 1000.0)
    }

    /**
     * The capacity as the rib design path reads it: [WaffleRibCalc.Shear] with the SBC phi and the source stated, so a
     * rib design that is wired to it gets this Vc rather than a second copy of it.
     */
    fun ribShear(fcPrime: Double, ribWidthMm: Double): WaffleRibCalc.Shear = WaffleRibCalc.Shear(
        capacityKn = { d, asProv, vuKn, muKnM -> capacityKn(fcPrime, ribWidthMm, d, asProv, vuKn, muKnM) },
        phi = SHEAR_PHI,
        source = "SBC 304 8.8.1.5 with Table 22.5.5.1: Vc = 1.1 x least of (a), (b), (c), sqrt(f'c) capped at 8.3 MPa by 22.5.3.1",
        atD = false
    )
}
