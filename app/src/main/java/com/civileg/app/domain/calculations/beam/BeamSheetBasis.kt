package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.entities.DesignCode

/**
 * The bar-values line a beam sheet prints, for the code the beam was designed under.
 *
 * The sheet branched two ways: ECP got the ECP line and everything else got one sentence naming three SBC tables,
 * "Table 25.3.2 ..., Table 25.3.1, Table 25.5.2.1 (lap 1.3 ld)". The else covers ACI as well as SBC, so an ACI 318
 * beam sheet named three Saudi tables and the American code appeared nowhere on it. Milder than the column sheet,
 * which also pulled in an ECP clause - the beam stayed inside the text the rule actually comes from - but the same
 * defect: the sheet does not say which code detailed it.
 *
 * The sentence is the one SlabBarDetailing:216 already uses for the same three codes, because this is a note line and
 * not a check name: "ACI 318 25.5.2.1 Class B, evaluated from the SBC 304 text". SBC 304-CR-18 is ACI 318-14 clause
 * for clause, which is why the ACI line cites ACI's own number and names the SBC print behind it.
 *
 * The ECP and SBC lines are unchanged: they were right, and a sheet that already read correctly must not move.
 */
object BeamSheetBasis {

    /** The ECP line, exactly as the sheet printed it. */
    const val ECP_LINE = "Bar values: hooks and bends SBC 304 Table 25.3.2 and 25.3.1 (stirrup 135 deg hook, 4 db bend, " +
        "extension max 6 db / 75 mm); laps ECP 203 4-2-5-4-1 (1.3 x lb from cube fcu)"

    /** The SBC line, exactly as the sheet printed it. */
    const val SBC_LINE = "Bar values: SBC 304 Table 25.3.2 (stirrup 135 deg hook, 4 db bend, extension max 6 db / 75 mm), " +
        "Table 25.3.1, Table 25.5.2.1 (lap 1.3 ld)"

    /** The same hooks and the same 1.3 ld, with ACI's own clause and the SBC print that gave it. */
    const val ACI_LINE = "Bar values: SBC 304 Table 25.3.2 (stirrup 135 deg hook, 4 db bend, extension max 6 db / 75 mm), " +
        "Table 25.3.1; laps ACI 318 25.5.2.1 Class B, evaluated from the SBC 304 text (1.3 ld)"

    fun barValuesLine(code: DesignCode): String = when (code) {
        DesignCode.ECP -> ECP_LINE
        DesignCode.ACI -> ACI_LINE
        DesignCode.SBC -> SBC_LINE
    }
}
