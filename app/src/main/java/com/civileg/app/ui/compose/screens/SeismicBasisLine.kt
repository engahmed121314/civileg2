package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.calculations.base.SeismicSpectrumType
import com.civileg.app.domain.calculations.ecp.ECPSeismic
import com.civileg.app.domain.entities.DesignCode

/**
 * The basis sentence the seismic export prints, for the code that actually ran.
 *
 * This is a pure function on purpose. The sentence used to be built inline in the composable, so the only witness the
 * suite could have was a grep over the screen's source text - and a grep proves a literal exists in a file, not that
 * the export reads the right branch. Moving the sentence here lets a test assert the behaviour: which code the line
 * names, whether the spectrum type it prints is the design's own, and what it says where the result holds nothing.
 *
 * The rule the sentence follows: it names the code the design ran under and nothing else. An ASCE 7-16 design carries
 * no spectrum type and no zone scope, so the line prints "-" where it has nothing rather than borrowing the ECP type
 * and zone - a default on a basis line is a fabricated value, and "Type 1, all zones of the Republic" on an ASCE design
 * is a statement about a code that never ran.
 */
object SeismicBasisLine {

    /** The detailing clause both codes' sentences end with, and the two states it can be in. */
    private const val DETAILING_CONFIRMED = "; limited-ductility detailing confirmed, R as entered"
    private const val DETAILING_NOT_CONFIRMED = "; limited-ductility detailing not confirmed, R reduced to 85%"

    /** What a line prints where the design holds no value for that field. Never another code's value. */
    const val NOT_HELD = "-"

    /**
     * The sentence for [code], with the spectrum type and scope the result actually holds.
     *
     * [spectrumType] is null for every code but ECP: the ASCE and SBC results carry none, so their sentences print
     * [NOT_HELD] for both the type and the scope rather than a default.
     */
    fun of(
        code: DesignCode,
        spectrumType: SeismicSpectrumType?,
        ct: Double,
        redSeaCoastFloorApplied: Boolean,
        detailingConfirmed: Boolean
    ): String {
        val detailing = if (detailingConfirmed) DETAILING_CONFIRMED else DETAILING_NOT_CONFIRMED
        return when (code) {
            DesignCode.ECP ->
                "ECP 201 design spectrum " +
                    (spectrumType?.displayName ?: NOT_HELD) +
                    " (" + (spectrumType?.appliesTo ?: NOT_HELD) + ")" +
                    "; Ct = $ct" +
                    (if (redSeaCoastFloorApplied)
                        "; ag raised to ${ECPSeismic.AG_FLOOR_RED_SEA_COAST} g by 8-4-2-1 item 4 (Red Sea coast)" else "") +
                    detailing
            // ASCE 7-16 and SBC 301 results carry no spectrum type and no zone scope: the line names the code that ran
            // and prints "-" where it has nothing, rather than another code's type, scope or country.
            DesignCode.ACI ->
                "ASCE 7-16 design spectrum; type and zone scope: $NOT_HELD; Ct = $ct" + detailing
            DesignCode.SBC ->
                "SBC 301 design spectrum; type and zone scope: $NOT_HELD; Ct = $ct" + detailing
        }
    }
}
