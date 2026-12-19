package com.civileg.app.domain.calculations.sbc

/**
 * The strength reduction factor for moment, axial force, or combined moment and axial force, and the net tensile strain
 * that selects it: SBC 304 Table 21.2.2 (printed 169) with 21.2.2.1.
 *
 * The table is a function of the strain, not a constant. With transverse reinforcement other than spirals it gives 0.65
 * when the section is compression-controlled (eps_t <= eps_ty), 0.90 when it is tension-controlled (eps_t >= 0.005), and
 * 0.65 + 0.25 (eps_t - eps_ty) / (0.005 - eps_ty) between them. Applying 0.90 to a section that is not tension-controlled
 * overstates its strength, so the design computes the strain the section actually has and takes the factor from it.
 *
 * eps_ty = fy / Es (21.2.2.1), with Es 200 000 MPa; that clause permits 0.002 for Grade 420, which is fy/Es rounded up,
 * so the division gives the same factor there or a hair lower.
 */
object SbcPhi {

    const val ES = 200000.0

    /** Net tensile strain at yield, 21.2.2.1. */
    fun epsTy(fy: Double): Double = fy / ES

    /**
     * beta1, Table 22.2.2.4.3: 0.85 at or below 28 MPa, less 0.05 for each 7 MPa above, not below 0.65.
     */
    fun beta1(fcPrime: Double): Double =
        if (fcPrime <= 28.0) 0.85 else maxOf(0.65, 0.85 - 0.05 * ((fcPrime - 28.0) / 7.0))

    /**
     * The net tensile strain of a singly reinforced rectangular section at nominal strength: eps_t = 0.003 (d - c) / c,
     * with c = As fy / (0.85 f'c beta1 b). A section with no steel has no strain to report and returns the
     * tension-controlled value, which is the state a minimum-steel section is in.
     */
    fun netTensileStrain(asMm2: Double, bMm: Double, dMm: Double, fy: Double, fcPrime: Double): Double {
        if (asMm2 <= 0.0 || bMm <= 0.0 || dMm <= 0.0) return 0.005
        val a = asMm2 * fy / (0.85 * fcPrime * bMm)
        val c = a / beta1(fcPrime)
        if (c <= 0.0) return 0.005
        return 0.003 * (dMm - c) / c
    }

    /**
     * The factor for that strain, with transverse reinforcement other than spirals - Table 21.2.2 items (b), (d) and (f),
     * which are the ones a wall, a slab and a pile cap fall in.
     */
    fun flexure(epsT: Double, fy: Double): Double {
        val ety = epsTy(fy)
        // A grade whose yield strain is at or above 0.005 has no transition band: everything at or above eps_ty is
        // tension-controlled.
        if (ety >= 0.005) return if (epsT <= ety) 0.65 else 0.90
        return when {
            epsT <= ety -> 0.65
            epsT >= 0.005 -> 0.90
            else -> 0.65 + 0.25 * (epsT - ety) / (0.005 - ety)
        }
    }

    /** The factor and the strain it was read from, for a section with the steel it is given. */
    fun flexureFor(asMm2: Double, bMm: Double, dMm: Double, fy: Double, fcPrime: Double): Pair<Double, Double> {
        val epsT = netTensileStrain(asMm2, bMm, dMm, fy, fcPrime)
        return flexure(epsT, fy) to epsT
    }

    /** The line a reader checks the factor with: the strain, the factor, and the zone the strain falls in. */
    fun basis(epsT: Double, fy: Double): String {
        val phi = flexure(epsT, fy)
        val ety = epsTy(fy)
        val zone = when {
            epsT <= ety -> "COMPRESSION-CONTROLLED"
            epsT >= 0.005 -> "TENSION-CONTROLLED"
            else -> "TRANSITION"
        }
        return "FLEXURE PHI: NET TENSILE STRAIN ${"%.5f".format(epsT)} ($zone), PHI ${"%.3f".format(phi)} (SBC 304 TABLE 21.2.2)."
    }
}
