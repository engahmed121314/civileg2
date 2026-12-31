package com.civileg.app.domain.calculations.base

/**
 * The tank wall's slenderness, ECP 203-2025 6-5-2-1-1-1(ب): a wall with no horizontal support along its height has its
 * effective length and slenderness determined per 6-4-6 and 6-4-6-5. The page ran none of this, and a tank wall is the
 * member most likely to be slender in the app.
 *
 * Read from the scan we hold (/downloads/ECP203-2025-full-scan-6f2d5588.pdf), pages whose footers read 5-86, 5-96 and
 * 5-106, which are PDF pages 249, 250 and 251. Every number and formula below is printed there; nothing is inferred:
 *
 *  - He = k H, with k from the mean clear spacing of the horizontal supports along the height, Eq 6-54:
 *      k = 1.0 for H/Lf2 below 0.5 (Eq 6-54-a),
 *      k = 1.5 H/Lf2 from 0.5 to 1.0 (Eq 6-54-b),
 *      k = 1/(1 + (H/Lf2)^2) above 1.0 (Eq 6-54-c).
 *  - Table 6-13-a, short walls: lambda at most 15 braced and 10 unbraced.
 *  - Table 6-13-b, slender walls: 40 braced with vertical steel above 1 per cent, 45 braced at 1 per cent or below, and
 *    30 unbraced. The print puts the HIGHER limit on the LOWER steel ratio. That reads backwards and it is what the page
 *    says - the crop was re-read at 600 dpi to be sure of which row carries which number, and the distinction between
 *    the two rows is the bare angle against the angle with the bar under it. The page prints the limit beside the
 *    sentence that says the print's limit is lower for the higher ratio, rather than swapping them quietly.
 *  - lambda = He / t.
 *
 * NO DEFAULT, and this is the point of the object. The clause's own condition is the variable: a tank with a roof slab
 * framing into the wall has a horizontal support and one without does not, so two otherwise identical tanks get
 * different answers. A preselected bracing condition would be a rule the print does not state for the case.
 *
 * The print gives two cases and no third: more than one horizontal support along the height (Eq 6-54), and one
 * supporting WALL (Eq 6-55, a wall braced along one vertical edge and free at the other). A wall with a single
 * horizontal support at its base and nothing above it - an open-top tank - fits neither, and this object refuses it
 * rather than writing He = 2H, which no page here states.
 *
 * Keys, never sentences: the words come from the screen's resources, so the row explains itself in the user's own
 * language instead of printing English on an Arabic page.
 */
object TankWallSlenderness {

    /** The clause the row cites, and the two it sends to. */
    const val CLAUSE = "ECP 203 6-5-2-1-1-1(\u0628) \u2192 6-4-6 / 6-4-6-5"

    /** Table 6-13-a, short walls. */
    const val SHORT_BRACED = 15.0
    const val SHORT_UNBRACED = 10.0

    /** Table 6-13-b, slender walls. */
    const val SLENDER_BRACED_OVER_1_PC = 40.0
    const val SLENDER_BRACED_AT_MOST_1_PC = 45.0
    const val SLENDER_UNBRACED = 30.0

    /** The steel ratio that selects between the two braced rows of Table 6-13-b, as the print writes it: 1 per cent. */
    const val STEEL_RATIO_SPLIT = 0.01

    /** The two things the page must be told. A key is resolved to words by the screen, never here. */
    const val KEY_BRACING = "WALL_BRACING"
    const val KEY_SUPPORT_SPACING = "WALL_SUPPORT_SPACING"

    /** The state the row is in: the rule ran, or the page was not told what it needs. */
    sealed class Outcome {
        /**
         * The rule ran. [braced] and [supportSpacingMm] are carried back so the row prints the basis it was computed on
         * beside the ratio and the limit: a verdict whose bracing answer is only on the input side is a number with no
         * visible basis.
         */
        data class Assessed(
            val k: Double,
            val effectiveHeightMm: Double,
            val slenderness: Double,
            val limit: Double,
            val isShort: Boolean,
            val isOk: Boolean,
            val braced: Boolean,
            val supportSpacingMm: Double,
            val steelRatio: Double
        ) : Outcome()

        /** [missingKey] is one of the KEY_ constants; [noteKey] says which branch the print leaves open. */
        data class Refused(val missingKey: String, val noteKey: String) : Outcome()
    }

    /** Why a wall with a single horizontal support cannot be assessed from this print. */
    const val NOTE_SINGLE_SUPPORT = "SINGLE_HORIZONTAL_SUPPORT"

    /** Why the bracing answer is required rather than assumed. */
    const val NOTE_BRACING_REQUIRED = "BRACING_REQUIRED"

    /**
     * The check, from what the page was told.
     *
     * @param clearHeightMm H, the clear height of the wall.
     * @param thicknessMm t, the wall thickness.
     * @param braced the answer to "is the wall laterally braced"; null when the page was not told.
     * @param supportSpacingMm the mean clear spacing of the horizontal supports along the height (Lf2 in Eq 6-54); null
     *   when there is a single support or the page was not told.
     * @param steelRatio the vertical steel ratio the design applied, as a fraction: it selects the Table 6-13-b row.
     */
    fun assess(
        clearHeightMm: Double,
        thicknessMm: Double,
        braced: Boolean?,
        supportSpacingMm: Double?,
        steelRatio: Double
    ): Outcome {
        require(clearHeightMm > 0.0) { "tank wall slenderness needs the clear height" }
        require(thicknessMm > 0.0) { "tank wall slenderness needs the wall thickness" }
        if (braced == null) return Outcome.Refused(KEY_BRACING, NOTE_BRACING_REQUIRED)
        // Eq 6-54 needs MORE than one horizontal support. One support, or none recorded, is the case the print does not
        // give, and the row says so instead of forming an effective height nobody derived.
        if (supportSpacingMm == null || supportSpacingMm <= 0.0) {
            return Outcome.Refused(KEY_SUPPORT_SPACING, NOTE_SINGLE_SUPPORT)
        }

        val ratio = clearHeightMm / supportSpacingMm
        val k = when {
            ratio < 0.5 -> 1.0                                    // Eq 6-54-a
            ratio <= 1.0 -> 1.5 * ratio                            // Eq 6-54-b
            else -> 1.0 / (1.0 + ratio * ratio)                    // Eq 6-54-c
        }
        val effectiveHeight = k * clearHeightMm
        val slenderness = effectiveHeight / thicknessMm
        val shortLimit = if (braced) SHORT_BRACED else SHORT_UNBRACED
        val limit = if (braced) {
            if (steelRatio > STEEL_RATIO_SPLIT) SLENDER_BRACED_OVER_1_PC else SLENDER_BRACED_AT_MOST_1_PC
        } else {
            SLENDER_UNBRACED
        }
        return Outcome.Assessed(
            k = k,
            effectiveHeightMm = effectiveHeight,
            slenderness = slenderness,
            limit = limit,
            isShort = slenderness <= shortLimit,
            isOk = slenderness <= limit,
            braced = braced,
            supportSpacingMm = supportSpacingMm,
            steelRatio = steelRatio
        )
    }
}
