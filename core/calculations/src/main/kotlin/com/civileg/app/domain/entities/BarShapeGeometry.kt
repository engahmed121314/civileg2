package com.civileg.app.domain.entities

import kotlin.math.max
import kotlin.math.tan

/**
 * The one home of the bend, hook and tail arithmetic that turns a drawn bar shape into a cutting length.
 *
 * Two different things meet in a cut bar and they have two different sources, which is why they are named apart here:
 *
 *  - the BEND and the TAIL are the code's, printed per bar size and grade;
 *  - the BEND ALLOWANCE is geometry. None of the three codes prints a bend allowance: ECP 203 Table 4-7 prints the
 *    inside bend diameter D and the standard hook extensions, SBC 304-CR-18 and ACI 318M-14 Tables 25.3.1 and 25.3.2
 *    print the same two things, and none of them prints the length the corner costs. That length is derived here from
 *    D and the bar diameter, and it is stated as derived rather than quoted.
 *
 * Rows read on the prints:
 *  - ECP 203-2025 Table 4-7 and its footnote (printed page 4-52): D = 4 phi for steel 240, D = 6 phi for
 *    6 mm < phi < 25 mm, D = 8 phi for phi >= 25 mm. The middle row's upper bound and the third row's lower bound
 *    both include 25 mm; all three rows are minimums, so the greater governs and 25 mm bends at 8 phi. Above 36 mm
 *    ECP's rows do not reach: SBC 304-CR-2018 Table 25.3.1 gives 10 db for Dia 45 and Dia 60 and has no row between
 *    Dia 36 and Dia 45, so 40 and 43 mm keep the stricter 10 db rather than a row the table does not carry.
 *  - SBC 304-CR-2018 and ACI 318M-14 Table 25.3.1, standard hook for a flexural bar in tension: D = 6db Dia 10 to
 *    Dia 25 (ACI No. 10 to No. 25), 8db Dia 28 to Dia 36, 10db Dia 45 and Dia 60; straight extension 12db. The
 *    flexural row below follows ECP's, which is the stricter of the two at exactly 25 mm.
 *  - SBC 304-CR-2018 and ACI 318M-14 Table 25.3.2, stirrups, ties and hoops: 135 degree hook, D = 4db for Dia 10 to
 *    Dia 16 and 6db for Dia 18 to Dia 25; straight extension the greater of 6db and 75 mm.
 *
 * One convention, stated because a cutting length is meaningless without it: the legs a caller passes in are measured
 * along the bar centreline to the intersection of the two centrelines at a corner. Under that convention the corner
 * costs 2 R tan(theta/2) of leg and returns theta R of arc, R being the centreline radius, which is what
 * [cornerDeductionMm] takes off and [arcMm] gives back. A leg measured to the outside corner instead would take off
 * 2 (R + db/2) and is a different number for the same bar.
 */
object BarShapeGeometry {

    /** The leg a 90 degree standard hook draws, in bar diameters: SBC 304 / ACI 318 Table 25.3.1, 12db. */
    const val HOOK_LEG_FACTOR_DB = 12.0

    /**
     * Minimum inside bend diameter of a flexural bar, mm. [fyMpa] is the steel grade where the call site knows it: a
     * plain 240 bar is allowed the tighter 4 phi row, and a call site that does not pass a grade gets the ribbed row.
     *
     * The boundary is 240, the grade the printed row names, not 250. A 250 MPa bar is not a 240 bar, and 4 phi is the
     * tighter bend: reading the row for it would take the tighter diameter on a grade the row was not written for,
     * which is the unsafe side of a difference this small. 240 takes 4 phi, 241 does not.
     */
    fun mainBendDiaMm(barDiaMm: Double, fyMpa: Double? = null): Double = barDiaMm * when {
        fyMpa != null && fyMpa <= 240.0 -> 4.0
        barDiaMm < 25.0 -> 6.0
        barDiaMm <= 36.0 -> 8.0
        else -> 10.0
    }

    /** Minimum inside bend diameter of a stirrup, tie or hoop, mm: SBC 304 / ACI 318 Table 25.3.2. */
    fun stirrupBendDiaMm(barDiaMm: Double): Double = barDiaMm * (if (barDiaMm <= 16.0) 4.0 else 6.0)

    /**
     * Straight extension of a 135 degree stirrup or tie hook, mm: the greater of 6db and 75 mm, SBC 304-CR-2018 and
     * ACI 318M-14 Table 25.3.2. This is the only tail the app draws on a closed link, so it is the only one here: a
     * 90 degree hook's 12db is [HOOK_LEG_FACTOR_DB], and the 90 degree stirrup hook's 6db and the 180 degree hook's
     * 4db and 65 mm are rows no page of this app draws, so they are not implemented rather than guessed at.
     */
    fun stirrupTailMm(barDiaMm: Double): Double = max(6.0 * barDiaMm, 75.0)

    /** Centreline radius of a bend, mm: half the inside bend diameter plus half the bar. */
    fun centrelineRadiusMm(bendDiaMm: Double, barDiaMm: Double): Double = bendDiaMm / 2.0 + barDiaMm / 2.0

    /** Arc length at the bar centreline through a bend of [angleDeg], mm. */
    fun arcMm(bendDiaMm: Double, barDiaMm: Double, angleDeg: Double): Double =
        Math.toRadians(angleDeg) * centrelineRadiusMm(bendDiaMm, barDiaMm)

    /**
     * Length a corner takes off the legs when the legs are measured to the centreline intersection: the two tangent
     * lengths less the arc that replaces them, mm. At 90 degrees this is 2R - (pi/2) R; at 135 degrees
     * 2 R tan(67.5) - (3 pi/4) R. It is geometry from the printed bend diameter, not a code value.
     */
    fun cornerDeductionMm(bendDiaMm: Double, barDiaMm: Double, angleDeg: Double): Double {
        val r = centrelineRadiusMm(bendDiaMm, barDiaMm)
        val halfAngle = Math.toRadians(angleDeg) / 2.0
        return 2.0 * r * tan(halfAngle) - Math.toRadians(angleDeg) * r
    }

    /**
     * Cutting length of a closed rectangular link whose outside dimensions are [widthMm] by [depthMm]: the centreline
     * perimeter, less the four 90 degree corners, plus two 135 degree hooks (arc and tail).
     */
    fun closedLinkCutMm(widthMm: Double, depthMm: Double, barDiaMm: Double): Double {
        val bendDia = stirrupBendDiaMm(barDiaMm)
        val perimeter = 2.0 * (widthMm - barDiaMm) + 2.0 * (depthMm - barDiaMm)
        val corners = 4.0 * cornerDeductionMm(bendDia, barDiaMm, 90.0)
        val hooks = 2.0 * (arcMm(bendDia, barDiaMm, 135.0) + stirrupTailMm(barDiaMm))
        return perimeter - corners + hooks
    }

    /**
     * Cutting length of an open bar of [legsMm] total leg length with [bends] right angle bends in it. The legs are
     * the drawn centreline legs, hook legs included.
     */
    fun openBarCutMm(legsMm: Double, bends: Int, barDiaMm: Double, fyMpa: Double? = null): Double {
        val bendDia = mainBendDiaMm(barDiaMm, fyMpa)
        return legsMm - bends * cornerDeductionMm(bendDia, barDiaMm, 90.0)
    }
}
