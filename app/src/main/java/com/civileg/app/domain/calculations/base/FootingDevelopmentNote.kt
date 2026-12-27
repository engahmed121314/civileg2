package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import com.civileg.app.domain.entities.DesignCode

/**
 * The bottom bars' tension development, as one line for a footing sheet.
 *
 * No footing sheet checked this: the isolated sheet prints a dowel's compression bond length, the combined sheet
 * prints the top mat's anchorage at a column, and the strap sheet prints neither - so the bars that actually carry
 * the footing's bending were the ones nobody asked about. The formula has been in the tree all along
 * ([RcDevelopmentLength]); what was missing is the question, which is always the same: the length the bar needs
 * against the length it has, from the column face to the bar end.
 *
 * The inputs are the ones each sheet already holds - fy, the concrete strength on the result, the bar diameter, the
 * spacing and the cover, which together pick the Table 25.4.2.2 row - and the available length is geometry the
 * caller measures on its own drawing, because a strap's bar runs a direction the other two do not have.
 */
object FootingDevelopmentNote {

    /** One row of bottom steel: which direction it runs, the length it has and the length it needs. */
    data class Row(
        val label: String,
        val availableMm: Double,
        val requiredMm: Double,
        val clause: String,
        /** Which of the formula and the code minimum set [requiredMm]. */
        val governing: String
    ) {
        val satisfied: Boolean get() = availableMm + 1e-6 >= requiredMm
    }

    /**
     * @param code ECP reads Eq 4-66 of 4-2-5-1; ACI and SBC read 25.4.2 with the Table 25.4.2.2 row the spacing and
     *   cover select.
     * @param strengthMpa fcu for ECP, f'c as entered for ACI and SBC - the same number the page labels.
     * @param spacingMm the row's own spacing, which with [coverMm] decides whether the confinement row of Table
     *   25.4.2.2 applies: clear spacing at least db and clear cover at least db. Transverse reinforcement is not an
     *   input here, so the "other cases" row is taken whenever those two do not both hold, which is the conservative
     *   side of the table.
     */
    fun bottomRow(
        code: DesignCode,
        strengthMpa: Double,
        fyMpa: Double,
        barDiaMm: Double,
        spacingMm: Double,
        coverMm: Double,
        availableMm: Double,
        label: String
    ): Row? {
        if (strengthMpa <= 0.0 || fyMpa <= 0.0 || barDiaMm <= 0.0) return null
        val r = when (code) {
            DesignCode.ECP -> RcDevelopmentLength.ecpTension(fcuMpa = strengthMpa, fyMpa = fyMpa, dbMm = barDiaMm)
            DesignCode.ACI -> RcDevelopmentLength.aciSbcTension(
                fcPrimeMpa = strengthMpa, fyMpa = fyMpa, dbMm = barDiaMm, smallBarLimitMm = 19.0,
                spacingAndCoverMet = confined(spacingMm, coverMm, barDiaMm)
            )
            DesignCode.SBC -> RcDevelopmentLength.aciSbcTension(
                fcPrimeMpa = strengthMpa, fyMpa = fyMpa, dbMm = barDiaMm, smallBarLimitMm = 20.0,
                spacingAndCoverMet = confined(spacingMm, coverMm, barDiaMm)
            )
        }
        val clause = when (code) {
            DesignCode.ECP -> "ECP 203 4-2-5-1 Eq 4-66"
            DesignCode.ACI -> "ACI 318 25.4.2, Table 25.4.2.2"
            DesignCode.SBC -> "SBC 304 25.4.2, Table 25.4.2.2"
        }
        return Row(
            label = label,
            availableMm = availableMm,
            requiredMm = r.length,
            clause = clause,
            governing = if (r.minimum >= r.formulaLength) "the code minimum" else "the development formula"
        )
    }

    private fun confined(spacingMm: Double, coverMm: Double, barDiaMm: Double): Boolean =
        spacingMm - barDiaMm >= barDiaMm && coverMm >= barDiaMm

    /** One sentence for the sheet: every row's verdict, the numbers behind it, and the clause. */
    fun line(rows: List<Row>): String? {
        if (rows.isEmpty()) return null
        val kept = rows
        val body = kept.joinToString("; ") { row ->
            String.format(
                "%s %s - %.0f mm available against %.0f mm required (%s, %s)",
                row.label,
                if (row.satisfied) "OK" else "SHORT",
                row.availableMm,
                row.requiredMm,
                row.governing,
                row.clause
            )
        }
        return "Bottom bar development: $body, measured from the column face to the bar end."
    }
}
