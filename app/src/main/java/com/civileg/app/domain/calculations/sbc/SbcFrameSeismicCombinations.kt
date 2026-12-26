package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.LoadCombinationFrame

/**
 * The two seismic combinations of SBC 304 Table 5.3.1, (e) 1.2D + 1.0E + 1.0L and (g) 0.9D + 1.0E, as the plane frame
 * needs them.
 *
 * The arithmetic is not written here. SBC 301 12.4.2.3.1 replaces (e) and (g) with Eq 12-5, and
 * [SbcLoadCombinations301.seismicFactors] is the one place those terms are written: (1.2 + 0.2 SDS) D + rho QE + L and
 * (0.9 - 0.2 SDS) D + rho QE, with the SDS <= 0.125 exception that drops Ev, and the overstrength variant that replaces
 * rho QE by Omega0 QE. This file only renames the two rows for the frame: the letter of the SBC 304 equation travels in
 * the combination name, so the governing combination a page prints says (5.3.1e) or (5.3.1g) and an engineer can check
 * the design against the equation that produced it.
 *
 * Ev, the vertical effect, is not a separate load case. It is folded into the dead-load factor before the combination is
 * formed, because Ev = 0.2 SDS D is proportional to D and 12.4.2.2 gives it a sign: it adds in (e) and subtracts in (g).
 * The horizontal effect enters as the frame's own EQ case, scaled by the signed factor in [LoadCombinationFrame.eqFactor],
 * so the two directions are two combinations rather than a factor of -1 applied to a result afterwards.
 */
object SbcFrameSeismicCombinations {

    /** SBC 304 Table 5.3.1 equation (e): 1.2D + 1.0E + 1.0L. */
    const val CLAUSE_E = "(5.3.1e)"

    /** SBC 304 Table 5.3.1 equation (g): 0.9D + 1.0E. */
    const val CLAUSE_G = "(5.3.1g)"

    /**
     * Four combinations: (e) and (g), each with the horizontal effect in both directions.
     * @param sds the design spectral response acceleration, SBC 301 11.4.5 - the page's own input, never inferred.
     * @param rho the redundancy factor, 12.3.4 - entered, because 1.0 or 1.3 is a decision about the structure.
     * @param omega0 when given, Eq 12-10 replaces rho QE by Omega0 QE (12.4.3.2.1).
     * @param halfLiveFactor Exception 2 of SBC 301 Table 2-1: L may be 0.5L in combination 5.
     */
    fun of(sds: Double, rho: Double, omega0: Double? = null, halfLiveFactor: Boolean = false): List<LoadCombinationFrame> =
        SbcLoadCombinations301.seismicFactors(sds, rho, omega0, halfLiveFactor).map { f ->
            val letter = if (f.comboId.startsWith("5")) CLAUSE_E else CLAUSE_G
            val direction = if (f.qeFactor >= 0.0) "+QE" else "-QE"
            val name = "SBC 304 $letter ${f.text} [$direction]"
            LoadCombinationFrame(
                name = name,
                dlFactor = f.dlFactor,
                llFactor = f.llFactor,
                wlFactor = 0.0,
                nameEn = name,
                eqFactor = f.qeFactor
            )
        }

    /** The SBC 304 equation a combination name carries, or null when it is not one of these two. */
    fun clauseOf(name: String): String? = when {
        name.contains(CLAUSE_E) -> CLAUSE_E
        name.contains(CLAUSE_G) -> CLAUSE_G
        else -> null
    }
}
