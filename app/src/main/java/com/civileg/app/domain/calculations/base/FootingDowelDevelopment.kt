// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import com.civileg.app.domain.entities.DesignCode

/**
 * The compression development (bond) length of the footing-column dowels.
 *
 * A dowel is a bar in compression at the footing-column interface: it carries the column load into the footing
 * over its embedment, so the length the code gives for it is the compression bond length and not the tension
 * development length of a flexural bar. The two differ by the Table 4-8 coefficient alone (0.45 ribbed in
 * compression against 0.75 in tension), so reading one as the other understates the embedment by about 40 %.
 *
 * Only the ECP path is implemented, because [RcDevelopmentLength] carries a compression equation for it
 * (ECP 203 section 4-2-5-1, Eq. 4-66, with the Table 4-8 compression coefficient). The object has no compression
 * equation for ACI 318 or SBC 304, so this returns null for those codes and the caller prints "not computed"
 * rather than borrowing the tension value from another equation.
 */
object FootingDowelDevelopment {

    data class Result(
        /** Length to use: the formula length, not less than the code minimum, mm. */
        val lengthMm: Double,
        /** The clause and table that govern the number, printed beside it on the sheet. */
        val clause: String,
        /** The inputs the length was formed from, one line, so the number is traceable without the code. */
        val basis: String
    )

    /** No edition year beside the designation, and none claimed: the equation is section 4-2-5-1 of the print. */
    private const val ECP_CLAUSE = "ECP 203 Eq. 4-66, Table 4-8 (compression)"

    /**
     * @param dowelDiaMm the starter bar diameter. A 0 diameter means the dowels were not defined, and no length
     *   is formed for an undefined bar.
     * @return null when the length cannot be formed: an undefined input, or a code with no compression equation.
     */
    fun forDowel(
        code: DesignCode,
        fcuMpa: Double,
        fyMpa: Double,
        dowelDiaMm: Double
    ): Result? {
        if (fcuMpa <= 0.0 || fyMpa <= 0.0 || dowelDiaMm <= 0.0) return null
        return when (code) {
            DesignCode.ECP -> {
                val r = RcDevelopmentLength.ecpCompression(fcuMpa, fyMpa, dowelDiaMm)
                Result(lengthMm = r.length, clause = ECP_CLAUSE, basis = r.basis)
            }
            // No compression bond equation in RcDevelopmentLength for these codes: nothing to print.
            DesignCode.ACI, DesignCode.SBC -> null
        }
    }
}
