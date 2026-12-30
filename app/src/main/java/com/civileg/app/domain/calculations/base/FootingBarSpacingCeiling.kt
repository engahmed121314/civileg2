package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.LocaleHelper
import java.util.Locale

/**
 * The ceiling a footing mat's main-bar spacing is held to, the term that set it and the clause it is read from.
 *
 * No code gives a footing a maximum spacing of its own. The footing clauses say where the rule lives and send the
 * designer out to a member clause (ECP 203 7-3-3-2; SBC 304 13.3.2.1 for one-way and 13.3.3.1 for two-way footings,
 * both of which defer to Chapter 7). For a mat the member clause that fits is the solid-slab one, so the number below
 * is the code's slab number applied to a footing, and the page names that clause rather than the deferral.
 *
 *  - ECP 203 6-3-1-2-6-4 item (a): 200 mm, flat. The clause carries no thickness term, so the app applies none.
 *    The one-way slab clause 6-2-1-2-6 item 4 prints the same 200 mm.
 *  - ACI 318 7.7.2.3, reached through 13.3.2.1 and 13.3.3.1: the lesser of three times the thickness h and 450 mm.
 *    h is the thickness, not the effective depth: the clause's own term is the thickness.
 *
 * The 750 mm that used to sit inside all three expressions is gone. It never governed, because 200 or 450 binds first
 * for any footing that exists, and no clause in either print carries it.
 */
data class BarSpacingCeiling(
    /** The ceiling applied, in mm. */
    val limitMm: Double,
    /** Which term produced [limitMm]: the thickness term, or the flat number the clause prints. */
    val governingTerm: String,
    /** The clause the ceiling is read from: a clause number only, never an edition year or a printed page. */
    val clause: String
)

object FootingBarSpacingCeiling {

    /**
     * The row's name on the page and in the report. Other code matches on this string, so it is the key and not a
     * label: the localized text is looked up from it.
     */
    const val ROW_NAME = "Max Bar Spacing"

    /** ECP 203 6-3-1-2-6-4 item (a): one flat number, no thickness term. */
    const val ECP_FLAT_MM = 200.0

    /** ACI 318 7.7.2.3 and SBC 304 7.7.2.3: the flat term of the lesser-of. */
    const val LESSER_OF_FLAT_MM = 450.0

    /**
     * No ceiling, because this code's has not been read from its print.
     *
     * It is a statement about the state of the reading, not a number to design by: a caller that passes it is saying
     * the clause for its own code has not been read yet, and the spacing is therefore left to the bar selector. Each
     * code still owes its own print read - ACI 318 7.7.2.3 and SBC 304 7.7.2.3 for the ACI and SBC retaining walls,
     * whose ceiling is the lesser of 3h and the flat 450. Passing this keeps the gap visible at the call site instead
     * of hiding it in a parameter default.
     */
    const val CEILING_NOT_READ = Double.MAX_VALUE

    /** ECP 203-2025 6-5-2-1-2-2: a wall's horizontal bars, the lesser of fifteen vertical diameters and 200 mm. */
    const val ECP_WALL_DISTRIBUTION_FLAT_MM = 200.0

    const val ECP_CLAUSE = "ECP 203 6-3-1-2-6-4"

    /**
     * ECP 203 6-5-2-5-1, the wall's own clause: the spacing between a wall's vertical bars shall not exceed 250 mm.
     * One flat number, no thickness term - the same shape as the slab number below and a different clause.
     */
    const val ECP_WALL_FLAT_MM = 250.0

    /** The clause the wall's 250 mm is read from: ECP 203 6-5-2-5-1, the wall's own vertical-reinforcement item. */
    const val ECP_WALL_CLAUSE = "ECP 203 6-5-2-5-1"
    const val ACI_CLAUSE = "ACI 318 7.7.2.3"
    const val SBC_CLAUSE = "SBC 304 7.7.2.3"

    /**
     * The same ceiling for a cast-in-place wall's longitudinal bars.
     *
     * Both codes print the wall rule in their walls chapter rather than their slab chapter: the spacing of longitudinal
     * bars in a cast-in-place wall is the lesser of 3h and 450 mm, and both add that where shear reinforcement is
     * required for in-plane strength the spacing is the lesser of that and lw/3. A cantilever retaining wall's stem is
     * a cast-in-place wall, so its bars are held to this clause and not to the one-way slab clause a footing strip
     * takes. Both chapters print the same 3h and 450 mm, so the number is the same and the clause is not.
     *
     * The walls chapter's two-layer rule for a wall thicker than 250 mm carries an explicit exception for cantilever
     * retaining walls in both prints; this spacing clause carries none, which is why the stem is inside it.
     */
    const val ACI_WALL_CLAUSE = "ACI 318 11.7.2.1"
    const val SBC_WALL_CLAUSE = "SBC 304 11.7.2.1"

    /**
     * True for the ceiling row. The engine clamps the spacing into the ceiling, so this row can never fail: it restates
     * the ceiling the design was held under, which is a statement and not a verdict. It prints, and it stays out of the
     * PASS tally, because a row that cannot fail is not a check and counting it would make the tally mean less than
     * it says.
     */
    fun isCeilingRow(name: String): Boolean = name == ROW_NAME

    /**
     * The ceiling for [code]. [thicknessMm] is the footing thickness h, which the ECP number does not use and which
     * the other two cannot be computed without.
     */
    /**
     * The ceiling for a wall's longitudinal bars, read from the code's own wall clause.
     *
     * ECP is not here: this app has not read the ECP clause that sets a maximum spacing for a wall's bars, and a code
     * whose print has not been read is left at [CEILING_NOT_READ] rather than given the slab's number with a wall's
     * name on it.
     */
    fun ofWall(code: DesignCode, thicknessMm: Double = Double.NaN): BarSpacingCeiling = when (code) {
        DesignCode.ECP -> BarSpacingCeiling(ECP_WALL_FLAT_MM, "250 mm", ECP_WALL_CLAUSE)
        DesignCode.ACI -> lesserOf(code, thicknessMm, ACI_WALL_CLAUSE)
        DesignCode.SBC -> lesserOf(code, thicknessMm, SBC_WALL_CLAUSE)
    }

    fun of(code: DesignCode, thicknessMm: Double = Double.NaN): BarSpacingCeiling = when (code) {
        DesignCode.ECP -> BarSpacingCeiling(ECP_FLAT_MM, "200 mm", ECP_CLAUSE)
        DesignCode.ACI -> lesserOf(code, thicknessMm, ACI_CLAUSE)
        DesignCode.SBC -> lesserOf(code, thicknessMm, SBC_CLAUSE)
    }

    private fun lesserOf(code: DesignCode, thicknessMm: Double, clause: String): BarSpacingCeiling {
        require(!thicknessMm.isNaN() && thicknessMm > 0.0) {
            "$code maximum bar spacing is the lesser of 3h and 450 mm, so it needs the footing thickness h; none was given."
        }
        val threeH = 3.0 * thicknessMm
        return if (threeH < LESSER_OF_FLAT_MM) BarSpacingCeiling(threeH, "3h", clause)
        else BarSpacingCeiling(LESSER_OF_FLAT_MM, "450 mm", clause)
    }

    /**
     * The sentence under the row: the ceiling, the term that set it and the clause, in the language the app is in.
     * The figures are isolated so a right-to-left line does not reorder them.
     */
    fun basisText(code: DesignCode, thicknessMm: Double): String =
        build(code, thicknessMm, LocaleHelper.isArabic())

    /** The same sentence in English, for the report, which is English whatever the app's language is. */
    fun basisTextEn(code: DesignCode, thicknessMm: Double): String = build(code, thicknessMm, arabic = false)

    private fun build(code: DesignCode, thicknessMm: Double, arabic: Boolean): String {
        val ceiling = of(code, thicknessMm)
        val clause = ceiling.clause
        return when (code) {
            DesignCode.ECP -> if (arabic) {
                "حد 200 مم من البند $clause (أ): رقم ثابت 200 مم لأسياخ البلاطة الرئيسية في مناطق العزوم، بلا حد " +
                    "للسمك؛ وبند البلاطات ذات الاتجاه الواحد 6-2-1-2-6 يعطي نفس الـ200 مم"
            } else {
                "Ceiling 200 mm, $clause item (a): one flat 200 mm for main bars in moment regions, with no thickness " +
                    "term; the one-way slab clause 6-2-1-2-6 item 4 prints the same 200 mm."
            }
            DesignCode.ACI, DesignCode.SBC -> {
                val threeH = figure(3.0 * thicknessMm, arabic)
                val flat = figure(LESSER_OF_FLAT_MM, arabic)
                val governsFlat = ceiling.governingTerm == "450 mm"
                if (arabic) {
                    if (governsFlat) {
                        "حد 450 مم من البند $clause: الأقل من 3h = $threeH مم و450 مم، فـ450 مم هي الحاكمة؛ " +
                            "ويحيل بند القواعد 13.3.2.1 و13.3.3.1 إلى هذا البند"
                    } else {
                        "حد 3h = $threeH مم من البند $clause: الأقل من 3h = $threeH مم و450 مم، فـ3h هي الحاكمة؛ " +
                            "ويحيل بند القواعد 13.3.2.1 و13.3.3.1 إلى هذا البند"
                    }
                } else if (governsFlat) {
                    "Ceiling $flat mm, $clause: the lesser of 3h = $threeH mm and $flat mm, so $flat mm governs; " +
                        "13.3.2.1 and 13.3.3.1 send a footing to this clause."
                } else {
                    "Ceiling 3h = $threeH mm, $clause: the lesser of 3h = $threeH mm and $flat mm, so 3h governs; " +
                        "13.3.2.1 and 13.3.3.1 send a footing to this clause."
                }
            }
        }
    }

    /**
     * A whole millimetre figure with Western digits. In an Arabic line it is isolated so the bidi pass keeps it in
     * place; the English sentence and the report take the plain figure, which needs no isolation and reads as text.
     */
    private fun figure(valueMm: Double, arabic: Boolean): String {
        val text = String.format(Locale.US, "%.0f", valueMm)
        return if (arabic) "\u2066$text\u2069" else text
    }
}
