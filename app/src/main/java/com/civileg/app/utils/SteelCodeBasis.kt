package com.civileg.app.utils

import com.civileg.app.domain.entities.DesignCode

/**
 * The steel design basis printed on screen, in the QC checks and in the exported report.
 * One source of truth: no surface may print a different code name for the same selection.
 *
 * ECP 205 (LRFD) is the first edition, 2008: reference [6] of the ECP / AISC / EC3 comparison
 * study used for the resistance factors reads "EGYPTIAN CODE OF PRACTICE FOR STEEL CONSTRUCTION
 * AND BRIDGES 'ECP 205 (LRFD)' First Edition 2008".
 *
 * AISC and SBC editions are not verified in this app: the steel engines cite AISC 360-10 (D2),
 * 360-16 (G2.1, F5) and 360-22 in different places, and no SBC 306 text was obtained. Those two
 * therefore print as an adopted basis with no edition, rather than claiming one.
 */
object SteelCodeBasis {

    /** Short code name. */
    fun label(code: DesignCode): String = when (code) {
        DesignCode.ECP -> "ECP 205 (LRFD) 2008"
        DesignCode.ACI -> "AISC 360 (steel)"
        DesignCode.SBC -> "SBC 306 (steel)"
    }

    /** Full basis line for a report header or a check reference. */
    fun basis(code: DesignCode): String = when (code) {
        DesignCode.ECP -> label(code)
        else -> "${label(code)} - adopted basis, edition not verified"
    }
}
