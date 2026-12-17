package com.civileg.app.domain.calculations.stair

import android.os.Parcelable
import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import com.civileg.app.domain.entities.DesignCode
import kotlinx.parcelize.Parcelize
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * The anchorage length of a stair's bars, computed once by the lane engine and carried on the result.
 *
 * Why it lives here and not in a drawing or a schedule: the sheet, the report and the bar schedule all print a
 * length for the same bar, and a second computation anywhere makes them able to disagree. [values] is the one
 * formatted statement of the numbers, and [mainDevelopmentMm] / [topDevelopmentMm] / [topExtensionMm] are the one
 * set of numbers the drawing and the schedule read.
 *
 * What the lengths are, and what they are not:
 * - [mainDevelopmentMm] and [topDevelopmentMm] are the tension development length Ld of the bar the lane selected,
 *   from the lane's own code clause ([clause]). Nothing is added to them: a hook, a bend, a lap or an embedment the
 *   sheet draws is not credited, so the length errs long rather than short.
 * - [topExtensionMm] is the distance the support top bar runs into the span: the larger of L/4 of the flight and
 *   [topDevelopmentMm], capped at half the flight so the two support bars cannot meet. L/4 is a detailing
 *   convention, not a code value, and [basis] says so.
 * - Zero lengths mean the lane recorded none for this result (a row saved before this field existed, or a lane with
 *   no bar of that position). No consumer may substitute a length of its own: [isRecorded] says whether there is a
 *   number to print, and [StairAnchorageRule] is the only thing that produces one.
 */
@Parcelize
data class StairAnchorage(
    /** Diameter of the main (flight bottom) bar the lane selected, mm; 0 = not recorded. */
    val mainBarDiameterMm: Double = 0.0,
    /** Tension development length of the main bar, mm; 0 = not recorded. */
    val mainDevelopmentMm: Double = 0.0,
    /** Diameter of the support top bar the lane selected, mm; 0 = the lane designed no top bar. */
    val topBarDiameterMm: Double = 0.0,
    /** Tension development length of the support top bar, mm; 0 = no top bar. */
    val topDevelopmentMm: Double = 0.0,
    /** Distance the support top bar runs into the span, mm (see the class note); 0 = no top bar. */
    val topExtensionMm: Double = 0.0,
    /** Short citation of the clause the lengths come from, printed beside them. */
    val clause: String = "",
    /** The coefficients and minimums the clause was applied with, in the wording of [RcDevelopmentLength]. */
    val basis: String = ""
) : Parcelable {

    /** True when the lane computed the lengths for this result. */
    val isRecorded: Boolean get() = mainDevelopmentMm > 0.0

    /**
     * The numbers as one sentence, formatted once. Every surface prints this string or reads the fields above, so no
     * two of them can state a different length for the same bar.
     */
    val values: String
        get() {
            if (!isRecorded) return ""
            val main = "main Ø${mm(mainBarDiameterMm)} Ld = ${mm(mainDevelopmentMm)} mm"
            if (topBarDiameterMm <= 0.0 || topDevelopmentMm <= 0.0) return main
            return "$main; top Ø${mm(topBarDiameterMm)} Ld = ${mm(topDevelopmentMm)} mm, " +
                "extension into the span ${mm(topExtensionMm)} mm"
        }

    /** The line the sheet prints in its notes, or empty when the lane recorded no length. */
    val sheetLine: String get() = if (!isRecorded) "" else "ANCHORAGE: $values ($clause)"

    /** The value the report prints in its anchorage row, or empty when the lane recorded no length. */
    val reportLine: String get() = if (!isRecorded) "" else "$values ($clause)"

    /**
     * The line the sheet prints under [sheetLine]: the clause, and the one part of the extension that is not a code
     * value. Written from [clause] rather than printed from [basis], which names the edition year - no edition year is
     * printed on a screen or a sheet. [basis] keeps the coefficients and the year, for whoever traces the number.
     */
    val basisLine: String get() = when {
        !isRecorded -> ""
        topExtensionMm > 0.0 -> "$clause. Top-bar extension: larger of L/4 of the flight and Ld, " +
            "capped at L/2 (detailing convention, not a code value)"
        else -> clause
    }

    private fun mm(value: Double): String = String.format(Locale.US, "%.0f", value)

    companion object {
        /**
         * Printed wherever a sheet or a schedule needs an anchorage length the engine did not record: the page says so
         * rather than drawing or pricing a length of its own.
         */
        const val NOT_RECORDED_NOTE: String =
            "ANCHORAGE NOT RECORDED: the engine recorded no anchorage length for this design, so none is drawn or scheduled"
    }
}

/**
 * The one place a stair anchorage length is computed. Each lane calls the function for its own code with the bars it
 * selected; nothing else in the app computes a stair anchorage length.
 *
 * The formulas are not written here either. ECP goes through [RcDevelopmentLength.ecpTension] (Eq. [4-66] with Eq.
 * [4-67] and the clause 4-2-5-1 minimums) and ACI/SBC through [RcDevelopmentLength.aciSbcTension] (25.4.2), the same
 * two implementations the beam, the tank and the DXF detailing helper use, so a stair bar and a beam bar of the same
 * size cannot develop different lengths in this app.
 *
 * The coefficients each lane takes, and why:
 * - ECP alpha: Table 4-7's straight end, 1.00. The sheet draws a hook at each bar end, but the hook geometry is not
 *   designed, so it is not credited and the straight-end length (the longest row of that table) is used.
 * - ECP beta: Table 4-8's ribbed bar in tension, 0.75. Stair bars are deformed.
 * - ECP eta: 1.00 (clause 4-2-5-1 (ب)), because no bar of a flight has more than 300 mm of concrete cast below it:
 *   the waist is 100-200 mm. The cantilever step is the exception the app already carried - its bars sit at the top
 *   face of a step cast against a wall or spine - and it keeps the 1.30 it was scheduled with before this rule existed,
 *   so no cantilever quantity moves.
 * - ACI/SBC: "other cases" of Table 25.4.2.2 (k = 1.4 small bars, 1.1 large), psi_t = 1.0, uncoated, normalweight.
 *   Whether the spacing-and-cover row applies is a detailing check this page does not run, so the longer row is used.
 */
object StairAnchorageRule {

    /**
     * ECP 203 clause 4-2-5-1, Eq. [4-66] with Eq. [4-67]; verified in docs/CLAUSE_LOG.md (SL-06).
     *
     * The printed citations carry the code name and the clause number and no edition year: no edition year is printed
     * on a screen or on a sheet. The edition stays in [StairAnchorage.basis] and in the clause log, where it belongs.
     */
    const val ECP_CLAUSE: String = "ECP 203 4-2-5-1, Eq. 4-66"

    /** SBC 304 25.4.2, the same equation ACI 318 25.4.2 prints. */
    const val SBC_CLAUSE: String = "SBC 304 25.4.2"

    /** ACI 318 25.4.2. */
    const val ACI_CLAUSE: String = "ACI 318 25.4.2"

    /** The detailing convention the top-bar extension uses, stated wherever the extension is printed. */
    private const val QUARTER_SPAN = 4.0

    /**
     * ECP 203-2025 lengths for a flight (or a cantilever step) designed on the ECP lane.
     *
     * @param mainDiaMm diameter of the main bar the lane selected; 0 = no bar, and no length is recorded.
     * @param topDiaMm diameter of the support top bar; 0 = the lane designed none, so no top length and no extension.
     * @param inclineMm the flight's inclined length, mm, the L in "L/4".
     * @param mainBarEta130 true for the cantilever step, whose bars sit at the top face of a step cast against the
     *   wall or spine: the 1.30 of clause 4-2-5-1 (ب), the basis that case was scheduled on before this rule existed.
     */
    fun ecp(
        mainDiaMm: Double,
        topDiaMm: Double,
        fcu: Double,
        fy: Double,
        inclineMm: Double,
        mainBarEta130: Boolean = false
    ): StairAnchorage {
        if (mainDiaMm <= 0.0 || fcu <= 0.0 || fy <= 0.0) return StairAnchorage(clause = ECP_CLAUSE)
        val main = RcDevelopmentLength.ecpTension(
            fcuMpa = fcu,
            fyMpa = fy,
            dbMm = mainDiaMm,
            topBarWithMoreThan300mmBelow = mainBarEta130,
            endShapeAlpha = 1.0,
            surface = RcDevelopmentLength.BarSurface.DEFORMED
        )
        val top = if (topDiaMm > 0.0) RcDevelopmentLength.ecpTension(
            fcuMpa = fcu,
            fyMpa = fy,
            dbMm = topDiaMm,
            topBarWithMoreThan300mmBelow = false,
            endShapeAlpha = 1.0,
            surface = RcDevelopmentLength.BarSurface.DEFORMED
        ) else null
        return StairAnchorage(
            mainBarDiameterMm = mainDiaMm,
            mainDevelopmentMm = main.length,
            topBarDiameterMm = if (top != null) topDiaMm else 0.0,
            topDevelopmentMm = top?.length ?: 0.0,
            topExtensionMm = extension(inclineMm, top?.length ?: 0.0),
            clause = ECP_CLAUSE,
            basis = main.basis
        )
    }

    /**
     * SBC 304-CR-2018 / ACI 318M-14 25.4.2 lengths for a flight designed on those lanes. Neither lane designs support
     * top steel, so only the main bar carries a length.
     *
     * @param fcPrimeMpa the cylinder strength the lane itself used (the SBC and ACI stair engines both take 0.8 fcu),
     *   never a second conversion here.
     */
    fun aciSbc(
        code: DesignCode,
        mainDiaMm: Double,
        fcPrimeMpa: Double,
        fy: Double,
        inclineMm: Double
    ): StairAnchorage {
        if (mainDiaMm <= 0.0 || fcPrimeMpa <= 0.0 || fy <= 0.0) {
            return StairAnchorage(clause = if (code == DesignCode.ACI) ACI_CLAUSE else SBC_CLAUSE)
        }
        val smallBarLimit = if (code == DesignCode.ACI) 19.0 else 20.0
        val main = RcDevelopmentLength.aciSbcTension(
            fcPrimeMpa = fcPrimeMpa,
            fyMpa = fy,
            dbMm = mainDiaMm,
            smallBarLimitMm = smallBarLimit,
            spacingAndCoverMet = false,
            topBarWithMoreThan300mmBelow = false
        )
        return StairAnchorage(
            mainBarDiameterMm = mainDiaMm,
            mainDevelopmentMm = main.length,
            clause = if (code == DesignCode.ACI) ACI_CLAUSE else SBC_CLAUSE,
            basis = main.basis
        )
    }

    /** The top bar's run into the span: the larger of L/4 and Ld, capped at L/2; 0 when there is no top bar. */
    private fun extension(inclineMm: Double, topDevelopmentMm: Double): Double {
        if (topDevelopmentMm <= 0.0 || inclineMm <= 0.0) return 0.0
        return min(max(inclineMm / QUARTER_SPAN, topDevelopmentMm), inclineMm / 2.0)
    }
}
