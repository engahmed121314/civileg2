package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.DesignCode
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * ECP 203-2025 6-7-3-2 (Eq 6-60a, 6-60b): the rigid-foundation test that licenses the linear soil pressure model.
 * One implementation for the three lanes that carry the clause - strip, raft, combined footing - so they cannot drift.
 *
 * The clause makes the rigid method applicable when EITHER condition holds:
 *  (a) Kr = Ec I_B / (Esoil b^3) >= 0.5, where I_B is the inertia per unit length of that direction
 *      (b h^3 / 12 divided by the span) and b is that direction's width, or
 *  (b) the average spacing of adjacent columns is below 1.75 / beta,
 *      beta = (K b / (4 Ec I))^(1/4) (N and m), Ec I the bending stiffness of the same direction.
 * Ec = 4400 sqrt(fcu) (4-1-1-1). Each condition is evaluated only when its own input exists: Kr needs Esoil, the
 * spacing needs K and two or more column lines. Otherwise the clause's condition is not computed, and the status
 * says so rather than passing. Other codes: no rigidity criterion is read for them here (NOT_REQUIRED, no note).
 *
 * The lane supplies the geometry it can measure: one [Direction] and one spacing for a strip or a combined footing
 * (two columns on one span), two directions and their spacings for a raft.
 */
object EcpRigidity6732 {

    enum class Status { NOT_REQUIRED, RIGID, NOT_RIGID, NOT_ASSESSED }

    /**
     * One direction the clause can be applied to.
     * [widthMm] is the clause's b for this direction, [spanMm] the length it bends over, and [inertiaMm4] is
     * b*h^3/12 for the same direction (the full width inertia, not per metre).
     */
    data class Direction(val widthMm: Double, val spanMm: Double, val inertiaMm4: Double)

    data class Result(
        val status: Status,
        /** Kr per direction, in the order the directions were supplied; null entries when Esoil is blank. */
        val kr: List<Double?>,
        val krOk: Boolean?,
        val beta: Double?, val meanSpacingMm: Double?, val spacingLimitMm: Double?, val spacingOk: Boolean?,
        /** True when a spacing condition can exist at all: at least two column lines, so K is an input to the check. */
        val needsK: Boolean,
        val note: String
    )

    /**
     * @param flexibleWhat the lane's noun for the NOT_RIGID sentence ("strip", "raft", "combined footing").
     * @param noSpacingNote the lane's sentence for a plan with too few columns to measure a spacing.
     */
    fun evaluate(
        code: DesignCode,
        fcu: Double,
        esoilMpa: Double?,
        subgradeKnM3: Double?,
        directions: List<Direction>,
        spacingsMm: List<Double>,
        flexibleWhat: String,
        noSpacingNote: String
    ): Result {
        if (code != DesignCode.ECP) {
            // No rigidity criterion exists in the ACI/SBC text to cite, so nothing is written: empty note, no gate.
            return Result(Status.NOT_REQUIRED, emptyList(), null, null, null, null, null, false, "")
        }
        val ec = 4400.0 * sqrt(fcu)                                              // MPa
        val needK = spacingsMm.isNotEmpty()

        var kr: List<Double?> = directions.map { null }
        var krOk: Boolean? = null
        if (esoilMpa != null) {
            kr = directions.map { d ->
                val iB = d.inertiaMm4 / d.spanMm                                    // mm3 per unit length
                ec * iB / (esoilMpa * d.widthMm * d.widthMm * d.widthMm)
            }
            krOk = kr.all { it != null && it >= 0.5 }
        }

        var beta: Double? = null
        var mean: Double? = null
        var limit: Double? = null
        var spOk: Boolean? = null
        if (needK && subgradeKnM3 != null) {
            val kSoil = subgradeKnM3 * 1000.0                                      // N/m3
            beta = directions.maxOf { d ->
                val ecI = ec * 1e6 * (d.inertiaMm4 / 1e12)                         // N.m2
                (kSoil * (d.widthMm / 1000.0) / (4.0 * ecI)).pow(0.25)             // 1/m
            }
            mean = spacingsMm.average()
            limit = 1.75 / beta * 1000.0
            spOk = mean < limit
        }

        val rigid = krOk == true || spOk == true
        val notRigidProven = (krOk == false && spOk == false) || (krOk == false && !needK)
        val status = when {
            rigid -> Status.RIGID
            notRigidProven -> Status.NOT_RIGID
            else -> Status.NOT_ASSESSED   // what could be computed failed; the other condition needs its input
        }

        val krPart = when {
            kr.size == 1 && kr[0] != null ->
                String.format(java.util.Locale.US, "Kr = %.3f (Eq 6-60a, need >= 0.5; I_B = B h^3 / 12 per unit length, as read from the clause text)", kr[0])
            kr.size >= 2 && krOk != null ->
                String.format(java.util.Locale.US, "Kr = %.3f along x / %.3f along y (Eq 6-60a, need >= 0.5 in both)", kr[0], kr[1])
            else -> "Kr needs the soil modulus Esoil"
        }
        val spPart = if (needK && beta != null)
            String.format(java.util.Locale.US, "; beta = %.4f 1/m, mean column spacing %.0f mm vs 1.75/beta = %.0f mm (Eq 6-60b)", beta, mean, limit)
        else if (needK) "; the spacing check needs the subgrade modulus K"
        else noSpacingNote
        val concl = when (status) {
            Status.RIGID -> ": a 6-7-3-2 condition is met, the rigid method applies."
            Status.NOT_RIGID -> ": NEITHER 6-7-3-2 condition is met; the $flexibleWhat is flexible and 6-7-3-3 requires an elastic-foundation analysis; the verdict cannot be SAFE."
            else -> ": the met condition is not enough yet; enter the missing soil value to complete the check (the rigid method applies when EITHER 6-7-3-2 condition is met)."
        }
        val msg = String.format(java.util.Locale.US, "Rigidity (ECP 203-2025 6-7-3-2): %s%s%s", krPart, spPart, concl)
        return Result(status, kr, krOk, beta, mean, limit, spOk, needK, msg)
    }
}
