package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode

/**
 * The maximum spacing of a footing's distribution steel, per code, with the clause where the tree holds one.
 *
 * The app carried two answers to this question and neither was cited: ECPFooting capped distribution bars at 250 mm,
 * and DistributionSteel - used by the ACI and SBC footing lanes - capped them at min(450, 3d, 750). The 750 in that
 * expression is a rib and joist clear-spacing number (SBC 304-CR-2018 9.8.1.4) borrowed into a mat, and the 250 the
 * ECP path used was 25 % above the 200 the code prints for main bars.
 *
 * This object is the one place the question is answered. Where the tree holds a citation it returns the number with
 * it; where it does not, it says so, and the caller applies no cap rather than a borrowed one. A rule nobody can
 * cite is a rule that has to be read in the code first - the ECP 203 and SBC 304 texts are not in this workspace.
 */
object FootingDistributionSpacing {

    sealed interface Rule {
        /** A number the tree can cite. */
        data class Known(val limitMm: Double, val clause: String) : Rule

        /** No number this tree can cite: the caller applies no cap and says the rule is not in hand. */
        data class NotInHand(val code: DesignCode, val reason: String) : Rule
    }

    /**
     * ECP 203-2025 6-2-1-2-6 item 4, printed page 6-7, gives one flat 200 mm for main bars in moment regions with
     * no thickness term - a solid-slab rule applied to a mat by analogy, because the code names no foundation. That
     * is the ceiling the isolated footing already reads for its main mat, and it is the only footing-mat spacing this
     * tree can point to a page for.
     */
    val ECP_200 = Rule.Known(
        200.0,
        "ECP 203-2025 6-2-1-2-6 item 4, printed page 6-7: 200 mm flat for main bars in moment regions"
    )

    fun of(code: DesignCode): Rule = when (code) {
        DesignCode.ECP -> ECP_200
        DesignCode.ACI, DesignCode.SBC -> Rule.NotInHand(
            code,
            "the maximum spacing of distribution steel in a footing mat is not in hand for $code: the 450/3d/750 " +
                "this app used traced to no clause, and its 750 is a rib clear-spacing number. No cap is applied " +
                "until the code is read"
        )
    }
}
