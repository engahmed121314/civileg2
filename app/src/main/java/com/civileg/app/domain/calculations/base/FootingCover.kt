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
    /** The strap beam tying two pads. It is a beam in the table's own third row, and a member cast against ground in
     *  the first row when it is cast on the ground, so which row applies is asked rather than assumed. */
    STRAP_BEAM
}

/**
 * The exposure rows of SBC 304-CR-18 Table 20.6.1.3.1, in the table's own words.
 *
 * The app used to carry a "corrosive / normal" axis of its own here. The table has no such classes: it has these
 * three conditions, and the corrosive-environment clause (20.6.1.4.1) gives no number at all. So the control on the
 * page is the table's own row, and a corrosive site is a warning that asks for a number rather than a class that
 * produces one.
 */
enum class FootingCoverRow(val printed: String) {
    CAST_AGAINST_GROUND("cast against and permanently in contact with ground"),
    EXPOSED("exposed to weather or in contact with ground"),
    NOT_EXPOSED("not exposed to weather or in contact with ground")
}

/**
 * A clear cover and where it came from.
 *
 * [basis] is printed beside the number, so a reader can see which row produced it. [codeTable] is null when no code
 * value was located for this element, which means [coverMm] is a design input the user supplied, never a value the
 * app chose.
 */
data class FootingCover(
    val coverMm: Double,
    val basis: String,
    val codeTable: String? = null
) {
    val isCodeValue: Boolean get() = codeTable != null
}

/**
 * The one place a footing cover comes from, read from SBC 304-CR-18 Table 20.6.1.3.1 ("Specified concrete cover for
 * cast-in-place nonprestressed concrete members"). Every footing page asks this rule rather than carrying its own
 * number: a cover repeated per page is how the strap page ended up with four copies of 75 mm, one of them a literal
 * on the PDF capture path.
 *
 * The table's rows, as printed:
 *  - cast against and permanently in contact with ground: all members, all reinforcement, 75 mm.
 *  - exposed to weather or in contact with ground: all members, Dia 18 through Dia 50 bars 50 mm, Dia 16 bar and
 *    smaller 40 mm.
 *  - not exposed to weather or in contact with ground: slabs, joists and walls 40 mm for Dia 40 and Dia 50 bars and
 *    20 mm for Dia 36 bar and smaller; beams, columns, pedestals and tension ties 40 mm.
 *
 * The cover therefore depends on the bar diameter, which is why the diameter is part of this signature.
 *
 * ECP 203's durability minima were not read in this lane, and the app's own note records that no cast-against-earth
 * value was located for a footing, so ECP and ACI return null: the page asks for a cover. Null is not "no cover
 * needed" and it is never filled in with a remembered number.
 */
object FootingCoverRule {

    /** The table this rule reads. */
    const val SBC_COVER_TABLE = "SBC 304-CR-18 Table 20.6.1.3.1"

    /**
     * 20.6.1.4.1 requires the cover to be increased in a corrosive environment and gives no number: "the specified
     * concrete cover shall be increased as deemed necessary". A value here would be the app's, so the rule carries
     * the sentence and the page asks for the number.
     */
    const val CORROSIVE_ENVIRONMENT_NOTE =
        "SBC 304-CR-18 20.6.1.4.1: in corrosive environments the cover shall be increased as deemed necessary - " +
            "the code gives no number, so the design sets it"

    private const val CAST_AGAINST_GROUND_MM = 75.0
    private const val EXPOSED_LARGE_BAR_MM = 50.0   // Dia 18 through Dia 50
    private const val EXPOSED_SMALL_BAR_MM = 40.0   // Dia 16 bar, MW200 or MD200 wire, and smaller
    private const val NOT_EXPOSED_BEAM_MM = 40.0    // beams, columns, pedestals, tension ties

    /**
     * The table's numbers as one sentence for a code note, built from the constants the derivation reads, so a note
     * cannot quote a number the derivation does not use.
     */
    fun sbcTableSummary(): String {
        return "$SBC_COVER_TABLE: cast against and permanently in contact with ground ${mmText(CAST_AGAINST_GROUND_MM)}mm; " +
            "exposed to weather or in contact with ground ${mmText(EXPOSED_LARGE_BAR_MM)}mm (Dia 18 through Dia 50) and " +
            "${mmText(EXPOSED_SMALL_BAR_MM)}mm (Dia 16 bar and smaller); not exposed to weather or in contact with ground " +
            "${mmText(NOT_EXPOSED_BEAM_MM)}mm (beams)"
    }

    /** Millimetres as the sheets print them: no trailing ".0". */
    private fun mmText(v: Double): String = if (v % 1.0 == 0.0) v.toInt().toString() else v.toString()

    /**
     * The cover line an SBC footing result prints. The footing engines read one constant, so the row the table would
     * give that constant is named as the row the design assumes, never as a row the page asked for: a reader has to be
     * able to tell which of the two they are looking at.
     */
    fun sbcAssumedCoverNote(coverMm: Double): String =
        "Cover: ${mmText(coverMm)}mm clear, $SBC_COVER_TABLE cast against and permanently in contact with ground " +
            "(all reinforcement). The design takes that row as its case; the page does not ask which row applies."

    /**
     * The cover line an ACI footing result prints. The app carries this number and the ACI cover table has not been
     * read here, so no clause number is printed: a clause number would be the app claiming a source it does not hold.
     */
    fun appCarriedCoverNote(coverMm: Double): String =
        "Cover: ${mmText(coverMm)}mm clear, the value this app carries for a footing cast against ground. It is an " +
            "app value, not a figure quoted from ACI 318."

    /**
     * The cover line an SBC pile result prints. A pile page has two covers - the pile's own bars and the cap - and this
     * line names the one the design ran on instead of saying "cover" once for both. The table row is named as what the
     * page assumes, never as a value substituted for the entered one.
     */
    fun sbcPileCoverNote(pileCoverMm: Double): String =
        "Cover: the pile design ran on ${mmText(pileCoverMm)}mm clear for the pile's own bars, taken from the cover " +
            "input on the page; the cap cover is a separate input the cap design reads, not this number. " +
            "$SBC_COVER_TABLE gives ${mmText(CAST_AGAINST_GROUND_MM)}mm cast against and permanently in contact with " +
            "ground, which is the row the page assumes; the design does not substitute that value for the entered one."

    /**
     * The same line on an ACI pile page. No clause number and no SBC table: we hold no ACI cover text, so the number is
     * the app's and the line says so.
     */
    fun appCarriedPileCoverNote(pileCoverMm: Double): String =
        "Cover: the pile design ran on ${mmText(pileCoverMm)}mm clear for the pile's own bars, taken from the cover " +
            "input on the page; the cap cover is a separate input the cap design reads, not this number. It is an app " +
            "value, not a figure quoted from ACI 318."

    /**
     * The cover line an SBC pile-cap result prints. The cap reads its own cover input, so the cap's result is where that
     * number has to appear: a cover named only on the pile's sheet is a cover named for the wrong element.
     */
    fun sbcCapCoverNote(capCoverMm: Double): String =
        "Cover: the cap design ran on ${mmText(capCoverMm)}mm clear for the cap's bars, taken from the cover input on " +
            "the page; the pile's own bars have a separate cover input and this number is not it. $SBC_COVER_TABLE " +
            "gives ${mmText(CAST_AGAINST_GROUND_MM)}mm cast against and permanently in contact with ground, which is " +
            "the row the page assumes; the design does not substitute that value for the entered one."

    /** The same line on an ACI cap page: the number is the app's, and no clause is cited for it. */
    fun appCarriedCapCoverNote(capCoverMm: Double): String =
        "Cover: the cap design ran on ${mmText(capCoverMm)}mm clear for the cap's bars, taken from the cover input on " +
            "the page; the pile's own bars have a separate cover input and this number is not it. It is an app value, " +
            "not a figure quoted from ACI 318."

    /** True when the code states a cover for this element, so the page must ask which row applies. */
    fun requiresRow(code: DesignCode): Boolean = code == DesignCode.SBC

    /**
     * The cover the table gives this element in this row, or null when the table states none for that combination.
     * A null row gives null: an unstated condition is not the cast-against-ground row.
     */
    fun forElement(
        code: DesignCode,
        element: FootingElement,
        row: FootingCoverRow?,
        barDiameterMm: Int
    ): FootingCover? {
        if (code != DesignCode.SBC || row == null) return null
        val basis = "$SBC_COVER_TABLE: ${row.printed}"
        return when (row) {
            FootingCoverRow.CAST_AGAINST_GROUND ->
                FootingCover(CAST_AGAINST_GROUND_MM, "$basis, all reinforcement", SBC_COVER_TABLE)

            FootingCoverRow.EXPOSED -> when {
                barDiameterMm in 18..50 ->
                    FootingCover(EXPOSED_LARGE_BAR_MM, "$basis, Dia 18 through Dia 50 bars", SBC_COVER_TABLE)
                barDiameterMm in 1..16 ->
                    FootingCover(EXPOSED_SMALL_BAR_MM, "$basis, Dia 16 bar and smaller", SBC_COVER_TABLE)
                // 17 mm and anything above 50 is not a size the row states, and a size the row does not state gets
                // no number from this rule.
                else -> null
            }

            FootingCoverRow.NOT_EXPOSED -> when (element) {
                FootingElement.STRAP_BEAM ->
                    FootingCover(NOT_EXPOSED_BEAM_MM, "$basis, beams", SBC_COVER_TABLE)
                // The row names slabs, joists, walls, beams, columns, pedestals and tension ties. A footing pad is
                // none of those, so the table states no value for it here and the page asks for one.
                else -> null
            }
        }
    }
}
