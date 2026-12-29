package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.entities.DesignCode

/**
 * The bar-basis line a column sheet prints, for the code the column was designed under.
 *
 * It used to be one fixed sentence on every column: "Bar values: SBC 304 Table 25.3.1 (foot hook 12 db), Table 25.3.2
 * (tie 135 deg hook), 25.5.5.1(a) (compression lap, greater of 0.071 fy db and 300 mm); ECP 203 column detailing:
 * printed (6-4-7)". An ACI 318 column sheet therefore told its reader the laps were Saudi and the detailing Egyptian,
 * and never named the American code the column was designed under. The beam sheet next door already branches on the
 * code (BeamViewModel:295): ECP gets the ECP line and everything else the SBC line. This is the same shape.
 *
 * The lap half is the engine's own clause, not a second sentence: [lapClause] is ColumnLap.Result.clause, so the sheet
 * cannot drift from the number it prints. SBC 304-CR-18 is ACI 318-14 clause for clause (ColumnLap.kt:14), so an ACI
 * column's lap is the SBC clause with that relationship named - "ACI 318 via SBC 304 25.5.5.1", the register
 * ACIShearWall:220 uses for the same reason.
 *
 * The hooks and bends stay the SBC tables on every code, because they are what the sheet draws whatever the design
 * code - the beam's ECP line says the same.
 */
object ColumnSheetBasis {

    /** The hook and bend tables every column sheet is drawn to. */
    const val HOOKS = "SBC 304 Table 25.3.1 (foot hook 12 db), Table 25.3.2 (tie 135 deg hook)"

    /** What the line says when the engine assessed no lap: the rule, with no clause claimed for a number that is absent. */
    const val LAP_NOT_ASSESSED = "25.5.5.1(a) (compression lap, greater of 0.071 fy db and 300 mm)"

    /**
     * @param code the code the column was designed under - [com.civileg.app.domain.calculations.utils.CalculatorEngine.ColumnResult.code].
     * @param lapClause ColumnLap.Result.clause, or null when no lap was assessed.
     */
    fun line(code: DesignCode, lapClause: String?): String {
        val clause = lapClause?.trim()?.takeIf { it.isNotEmpty() }
        val lap = when {
            clause == null -> LAP_NOT_ASSESSED
            code == DesignCode.ACI -> "ACI 318 via " + clause
            else -> clause
        }
        return when (code) {
            DesignCode.ECP -> "Bar values: " + HOOKS + "; laps " + lap + "; ECP 203 column detailing: printed (6-4-7)"
            else -> "Bar values: " + HOOKS + "; laps " + lap
        }
    }
}
