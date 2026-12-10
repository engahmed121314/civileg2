package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode

/** The cast-in-place footing member whose clear cover is being set. */
enum class FootingElement {
    /** A strap (cantilever) footing pad, cast against ground. */
    STRAP_PAD,
    /** An isolated footing pad, cast against ground. */
    ISOLATED_PAD,
    /** A combined footing pad, cast against ground. */
    COMBINED_PAD,
    /** The strap beam tying two pads: a cast-in-place beam, not a member cast against ground. */
    STRAP_BEAM
}

/** How the member's exposure is stated on the page. */
enum class FootingExposure { CORROSIVE, NORMAL }

/**
 * A clear cover and where it came from.
 *
 * [basis] is printed beside the number, so a reader can see which table produced it. [codeTable] is null when no
 * code value was located for this element, which means the number in [coverMm] is a design input the user supplied,
 * never a value the app chose.
 */
data class FootingCover(
    val coverMm: Double,
    val basis: String,
    val codeTable: String? = null
) {
    val isCodeValue: Boolean get() = codeTable != null
}

/**
 * The one place a footing cover comes from. Every footing page asks this rule rather than carrying its own number:
 * a cover repeated per page is how the strap page ended up with four copies of 75 mm, one of them a literal on the
 * PDF capture path.
 *
 * What is here today is what the app has read:
 *  - SBC 304-CR-18 Table 20.6.1.3.1, cast against ground: 75 mm for the corrosive class, 50 mm for the normal class.
 *  - ECP 203 gives durability minima by exposure class in Tables 2-21..2-23, and no cast-against-earth value was
 *    located for a footing, so no ECP derivation is offered. ECP 203's slab crack-control table (4-13) is for walls
 *    and solid slabs and is not applied to a footing pad here.
 *  - ACI: no table for this is carried in the app.
 *
 * Where a code returns null, the page asks for a cover and the sheet prints that the code cover is not verified.
 * Null is not "no cover needed" and it is never filled in with a remembered number.
 */
object FootingCoverRule {

    /** The table this rule reads for cast-against-ground members. */
    const val SBC_COVER_TABLE = "SBC 304-CR-18 Table 20.6.1.3.1"

    private const val SBC_CORROSIVE_MM = 75.0
    private const val SBC_NORMAL_MM = 50.0

    /** True when the code states a cover for this element, so the page must ask for the exposure class. */
    fun requiresExposure(code: DesignCode, element: FootingElement): Boolean =
        when (code) {
            DesignCode.SBC -> sbcAppliesTo(element)
            DesignCode.ECP, DesignCode.ACI -> false
        }

    /** The SBC cover for an exposure class, mm. Exposed so a note and a derivation cannot drift apart. */
    fun sbcCover(exposure: FootingExposure): Double = when (exposure) {
        FootingExposure.CORROSIVE -> SBC_CORROSIVE_MM
        FootingExposure.NORMAL -> SBC_NORMAL_MM
    }

    /**
     * The cover the code gives this element at this exposure, or null when the code value was not located.
     * A null [exposure] gives null: an unstated exposure is not the normal class.
     */
    fun forElement(code: DesignCode, element: FootingElement, exposure: FootingExposure?): FootingCover? {
        if (exposure == null) return null
        return when (code) {
            DesignCode.SBC -> {
                if (!sbcAppliesTo(element)) null
                else FootingCover(
                    coverMm = sbcCover(exposure),
                    basis = "$SBC_COVER_TABLE: cast against ground, " +
                        when (exposure) {
                            FootingExposure.CORROSIVE -> "corrosive class"
                            FootingExposure.NORMAL -> "normal class"
                        },
                    codeTable = SBC_COVER_TABLE
                )
            }
            DesignCode.ECP, DesignCode.ACI -> null
        }
    }

    /**
     * SBC 304-CR-18 Table 20.6.1.3.1 states the cast-against-ground cover for a foundation member. The strap beam is
     * a cast-in-place beam rather than a member cast against ground, so this table is not read for it here.
     */
    private fun sbcAppliesTo(element: FootingElement): Boolean = when (element) {
        FootingElement.STRAP_PAD, FootingElement.ISOLATED_PAD, FootingElement.COMBINED_PAD -> true
        FootingElement.STRAP_BEAM -> false
    }
}
